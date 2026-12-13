// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import org.auroraaosp.proxy.model.AppPolicyConfig
import org.auroraaosp.proxy.model.InstalledAppInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * Resolves installed packages for the current user, enforces shared-UID consistency,
 * and builds the v1 UID policy JSON consumed by aurora_proxy_daemon.
 */
class PackageUidResolver(private val context: Context) {

    companion object {
        // Packages that must always bypass the transparent proxy to prevent loops or interconnect breakage.
        private val EXEMPT_PACKAGES = setOf(
            "org.auroraaosp.proxy",
            "org.auroraaosp.interconnect",
            "org.kde.kdeconnect_tp",
        )
    }

    data class ResolvedPolicyPayload(
        val policyJson: JSONObject,
        val applicationUids: List<Int>,
        val exemptUids: List<Int>,
        val warnings: List<String>,
    )

    fun listInstalledApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        val byUid = apps.groupBy { it.uid }
        return apps
            .filter { isAppUid(it.uid) }
            .map { info ->
                val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val label = runCatching { pm.getApplicationLabel(info).toString() }
                    .getOrDefault(info.packageName)
                val siblings = byUid[info.uid].orEmpty().map { it.packageName }.filter { it != info.packageName }
                val exempt = info.packageName in EXEMPT_PACKAGES || siblings.any { it in EXEMPT_PACKAGES }
                InstalledAppInfo(
                    packageName = info.packageName,
                    label = label,
                    uid = info.uid,
                    isSystem = isSystem,
                    isExempt = exempt,
                    sharedPackages = siblings,
                )
            }
            .sortedWith(compareBy<InstalledAppInfo> { it.isSystem }.thenBy { it.label.lowercase() })
    }

    fun resolveForDaemon(config: AppPolicyConfig): ResolvedPolicyPayload {
        val installed = listInstalledApps()
        val byPackage = installed.associateBy { it.packageName }
        val appUids = installed.map { it.uid }.distinct().sorted()
        val exemptUids = installed.filter { it.isExempt }.map { it.uid }.distinct().sorted()
        val exemptSet = exemptUids.toSet()

        val uidActions = linkedMapOf<Int, Pair<String, String>>() // uid -> (action, label)
        val warnings = mutableListOf<String>()

        config.packageActions.forEach { (pkg, action) ->
            val app = byPackage[pkg]
            if (app == null) {
                warnings += "已忽略未安装应用：$pkg"
                return@forEach
            }
            if (app.uid in exemptSet && action != "direct") {
                warnings += "系统豁免应用保持直连：${app.label}"
                return@forEach
            }
            val existing = uidActions[app.uid]
            if (existing != null && existing.first != action) {
                warnings += "共享 UID(${app.uid}) 策略冲突，已保留 ${existing.second} 的策略"
                return@forEach
            }
            uidActions[app.uid] = action to app.packageName
        }

        val rulesArr = JSONArray()
        uidActions.toSortedMap().forEach { (uid, pair) ->
            rulesArr.put(
                JSONObject()
                    .put("uid", uid)
                    .put("action", pair.first)
                    .put("label", pair.second)
            )
        }
        val policyJson = JSONObject()
            .put("version", 1)
            .put("mode", config.mode)
            .put("rules", rulesArr)

        return ResolvedPolicyPayload(
            policyJson = policyJson,
            applicationUids = appUids,
            exemptUids = exemptUids,
            warnings = warnings,
        )
    }

    private fun isAppUid(uid: Int): Boolean {
        val appId = uid % 100_000
        return appId in 10_000..19_999
    }
}
