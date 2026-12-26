/*
 * Copyright (C) 2026 NEXTAOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.auroraaosp.proxy

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkPolicyManager
import android.os.Process
import android.os.UserHandle
import android.provider.Settings

import org.json.JSONArray
import org.json.JSONObject

enum class ProxyRouteMode {
    FOLLOW_VPN,
    FORCE_PROXY,
    FORCE_DIRECT,
}

data class ActiveVpnInfo(
    val active: Boolean,
    val ownerUid: Int = Process.INVALID_UID,
    val packageName: String? = null,
    val appLabel: String? = null,
    val interfaceName: String? = null,
)

data class AppFirewallState(
    val rejectAll: Boolean = false,
    val rejectWifi: Boolean = false,
    val rejectCellular: Boolean = false,
    val rejectVpn: Boolean = false,
    val rejectMeteredBackground: Boolean = false,
) {
    val isRestricted: Boolean
        get() = rejectAll || rejectWifi || rejectCellular || rejectVpn || rejectMeteredBackground

    val isVpnOnly: Boolean
        get() = !rejectAll && rejectWifi && rejectCellular && !rejectVpn
}

data class AppEntry(
    val packageName: String,
    val uid: Int,
    val label: String,
    val isSystem: Boolean,
    val isProtectedDirect: Boolean,
    val routeMode: ProxyRouteMode,
    val vpnHidden: Boolean,
    val firewall: AppFirewallState,
)

data class InstallSourceRule(
    val sourcePackage: String,
    val hideVpn: Boolean,
    val routeMode: ProxyRouteMode,
)

data class InstallerApp(
    val packageName: String,
    val label: String,
)

object ProxyPolicyStore {
    const val KEY_OVERRIDE_ENABLED = "nextaosp_vpn_proxy_override_enabled"
    const val KEY_FORCE_PROXY_PKGS = "nextaosp_vpn_proxy_force_proxy_pkgs"
    const val KEY_FORCE_DIRECT_PKGS = "nextaosp_vpn_proxy_force_direct_pkgs"
    const val KEY_VPN_HIDE_PKGS = "nextaosp_vpn_hide_pkgs"
    const val KEY_INSTALL_AUTO_ENABLED = "nextaosp_proxy_install_auto_enabled"
    const val KEY_INSTALL_RULES = "nextaosp_proxy_install_rules"

    private const val ROUTE_FOLLOW_VPN = "follow_vpn"
    private const val ROUTE_FORCE_PROXY = "force_proxy"
    private const val ROUTE_FORCE_DIRECT = "force_direct"

    private const val KEY_DEFAULT_RESTRICT_DATA = "default_restrict_network_data"
    private const val KEY_CLEARTEXT_POLICY = "cleartext_network_policy"

    // VoltageOS / CalyxOS NetworkPolicyManager bitmasks
    const val POLICY_REJECT_METERED_BACKGROUND = 0x1
    const val POLICY_REJECT_WIFI = 0x8000
    const val POLICY_REJECT_CELLULAR = 0x10000
    const val POLICY_REJECT_VPN = 0x20000
    const val POLICY_REJECT_ALL = 0x40000

    private val ZEROTIER_PROTECTED_PKGS = setOf(
        "org.auroraaosp.interconnect",
        "org.auroraaosp.zerotier",
        "org.auroraaosp.proxy",
        "org.auroraaosp.autobackup",
    )

    fun isOverrideEnabled(context: Context): Boolean =
        Settings.Secure.getInt(context.contentResolver, KEY_OVERRIDE_ENABLED, 0) != 0

    fun setOverrideEnabled(context: Context, enabled: Boolean) {
        Settings.Secure.putInt(context.contentResolver, KEY_OVERRIDE_ENABLED, if (enabled) 1 else 0)
    }

    fun getDefaultRestrictNewApps(context: Context): Boolean =
        Settings.Secure.getInt(context.contentResolver, KEY_DEFAULT_RESTRICT_DATA, 0) != 0

    fun setDefaultRestrictNewApps(context: Context, restrict: Boolean) {
        Settings.Secure.putInt(
            context.contentResolver,
            KEY_DEFAULT_RESTRICT_DATA,
            if (restrict) 1 else 0,
        )
    }

    fun getCleartextPolicy(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, KEY_CLEARTEXT_POLICY, -1)

    fun setCleartextPolicy(context: Context, policy: Int) {
        Settings.Global.putInt(context.contentResolver, KEY_CLEARTEXT_POLICY, policy)
    }

    fun readPkgSet(context: Context, key: String): MutableSet<String> {
        val raw = Settings.Secure.getString(context.contentResolver, key).orEmpty()
        if (raw.isBlank()) return linkedSetOf()
        return raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toCollection(linkedSetOf())
    }

    private fun writePkgSet(context: Context, key: String, pkgs: Set<String>) {
        val serialized = pkgs.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        Settings.Secure.putString(context.contentResolver, key, serialized)
    }

    fun setAppRouteMode(context: Context, packageName: String, mode: ProxyRouteMode) {
        val forceProxy = readPkgSet(context, KEY_FORCE_PROXY_PKGS)
        val forceDirect = readPkgSet(context, KEY_FORCE_DIRECT_PKGS)
        when (mode) {
            ProxyRouteMode.FOLLOW_VPN -> {
                forceProxy.remove(packageName)
                forceDirect.remove(packageName)
            }
            ProxyRouteMode.FORCE_PROXY -> {
                forceDirect.remove(packageName)
                forceProxy.add(packageName)
            }
            ProxyRouteMode.FORCE_DIRECT -> {
                forceProxy.remove(packageName)
                forceDirect.add(packageName)
            }
        }
        writePkgSet(context, KEY_FORCE_PROXY_PKGS, forceProxy)
        writePkgSet(context, KEY_FORCE_DIRECT_PKGS, forceDirect)
    }

    fun setAppVpnHidden(context: Context, packageName: String, hidden: Boolean) {
        val hideSet = readPkgSet(context, KEY_VPN_HIDE_PKGS)
        if (hidden) hideSet.add(packageName) else hideSet.remove(packageName)
        writePkgSet(context, KEY_VPN_HIDE_PKGS, hideSet)
    }

    fun isInstallAutoEnabled(context: Context): Boolean =
        Settings.Secure.getInt(context.contentResolver, KEY_INSTALL_AUTO_ENABLED, 0) != 0

    fun setInstallAutoEnabled(context: Context, enabled: Boolean) {
        Settings.Secure.putInt(
            context.contentResolver,
            KEY_INSTALL_AUTO_ENABLED,
            if (enabled) 1 else 0,
        )
    }

    fun loadInstallRules(context: Context): List<InstallSourceRule> {
        val raw = Settings.Secure.getString(context.contentResolver, KEY_INSTALL_RULES)
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            val rules = ArrayList<InstallSourceRule>(array.length())
            val seen = HashSet<String>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val source = obj.optString("source").trim()
                if (source.isEmpty() || !seen.add(source)) continue
                val route = when (obj.optString("route", ROUTE_FOLLOW_VPN)) {
                    ROUTE_FORCE_PROXY -> ProxyRouteMode.FORCE_PROXY
                    ROUTE_FORCE_DIRECT -> ProxyRouteMode.FORCE_DIRECT
                    else -> ProxyRouteMode.FOLLOW_VPN
                }
                rules.add(
                    InstallSourceRule(
                        sourcePackage = source,
                        hideVpn = obj.optBoolean("hide_vpn", false),
                        routeMode = route,
                    )
                )
            }
            rules
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveInstallRules(context: Context, rules: List<InstallSourceRule>) {
        val array = JSONArray()
        rules.asSequence()
            .filter { it.sourcePackage.isNotBlank() }
            .distinctBy { it.sourcePackage }
            .sortedBy { it.sourcePackage }
            .forEach { rule ->
                array.put(
                    JSONObject()
                        .put("source", rule.sourcePackage)
                        .put("hide_vpn", rule.hideVpn)
                        .put(
                            "route",
                            when (rule.routeMode) {
                                ProxyRouteMode.FOLLOW_VPN -> ROUTE_FOLLOW_VPN
                                ProxyRouteMode.FORCE_PROXY -> ROUTE_FORCE_PROXY
                                ProxyRouteMode.FORCE_DIRECT -> ROUTE_FORCE_DIRECT
                            },
                        )
                )
            }
        Settings.Secure.putString(context.contentResolver, KEY_INSTALL_RULES, array.toString())
    }

    fun loadInstallerApps(context: Context): List<InstallerApp> {
        val pm = context.packageManager
        return pm.getInstalledApplications(PackageManager.MATCH_ALL)
            .mapNotNull { info ->
                val label = try {
                    pm.getApplicationLabel(info).toString().ifBlank { info.packageName }
                } catch (_: Exception) {
                    info.packageName
                }
                InstallerApp(info.packageName, label)
            }
            .sortedBy { it.label.lowercase() }
    }

    fun forceStopApp(context: Context, packageName: String): Boolean {
        return try {
            val am = context.getSystemService(ActivityManager::class.java) ?: return false
            am.forceStopPackage(packageName)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getActiveVpnInfo(context: Context): ActiveVpnInfo {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: return ActiveVpnInfo(active = false)
        val pm = context.packageManager
        for (net in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(net) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            val ownerUid = caps.ownerUid
            val lp = cm.getLinkProperties(net)
            val pkgs = if (ownerUid != Process.INVALID_UID) pm.getPackagesForUid(ownerUid) else null
            val pkg = pkgs?.firstOrNull()
            val label = pkg?.let {
                try {
                    pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString()
                } catch (_: Exception) {
                    it
                }
            }
            return ActiveVpnInfo(
                active = true,
                ownerUid = ownerUid,
                packageName = pkg,
                appLabel = label,
                interfaceName = lp?.interfaceName,
            )
        }
        return ActiveVpnInfo(active = false)
    }

    fun updateFirewallBit(context: Context, uid: Int, bit: Int, enabled: Boolean) {
        val npm = NetworkPolicyManager.from(context)
        val current = npm.getUidPolicy(uid)
        val updated = if (enabled) (current or bit) else (current and bit.inv())
        if (updated != current) {
            npm.setUidPolicy(uid, updated)
        }
    }

    fun loadApps(context: Context, activeVpn: ActiveVpnInfo): List<AppEntry> {
        val pm = context.packageManager
        val npm = NetworkPolicyManager.from(context)

        val rejectAllUids = npm.getUidsWithPolicy(POLICY_REJECT_ALL).toHashSet()
        val rejectWifiUids = npm.getUidsWithPolicy(POLICY_REJECT_WIFI).toHashSet()
        val rejectCellUids = npm.getUidsWithPolicy(POLICY_REJECT_CELLULAR).toHashSet()
        val rejectVpnUids = npm.getUidsWithPolicy(POLICY_REJECT_VPN).toHashSet()
        val rejectBgUids = npm.getUidsWithPolicy(POLICY_REJECT_METERED_BACKGROUND).toHashSet()

        val forceProxy = readPkgSet(context, KEY_FORCE_PROXY_PKGS)
        val forceDirect = readPkgSet(context, KEY_FORCE_DIRECT_PKGS)
        val vpnHidden = readPkgSet(context, KEY_VPN_HIDE_PKGS)

        val installed = pm.getInstalledApplications(PackageManager.MATCH_ALL)
        return installed.asSequence()
            .filter { UserHandle.getAppId(it.uid) >= Process.FIRST_APPLICATION_UID }
            .map { info ->
                val pkg = info.packageName
                val uid = info.uid
                val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isProtected = pkg == activeVpn.packageName ||
                    (activeVpn.ownerUid != Process.INVALID_UID && uid == activeVpn.ownerUid) ||
                    pkg in ZEROTIER_PROTECTED_PKGS
                val routeMode = when {
                    pkg in forceDirect -> ProxyRouteMode.FORCE_DIRECT
                    pkg in forceProxy -> ProxyRouteMode.FORCE_PROXY
                    else -> ProxyRouteMode.FOLLOW_VPN
                }
                val fw = AppFirewallState(
                    rejectAll = uid in rejectAllUids,
                    rejectWifi = uid in rejectWifiUids,
                    rejectCellular = uid in rejectCellUids,
                    rejectVpn = uid in rejectVpnUids,
                    rejectMeteredBackground = uid in rejectBgUids,
                )
                val label = try {
                    pm.getApplicationLabel(info).toString()
                } catch (_: Exception) {
                    pkg
                }
                AppEntry(
                    packageName = pkg,
                    uid = uid,
                    label = label,
                    isSystem = isSystem,
                    isProtectedDirect = isProtected,
                    routeMode = routeMode,
                    vpnHidden = pkg in vpnHidden,
                    firewall = fw,
                )
            }
            .sortedWith(
                compareByDescending<AppEntry> {
                    it.routeMode != ProxyRouteMode.FOLLOW_VPN || it.vpnHidden || it.firewall.isRestricted
                }.thenBy { it.label.lowercase() }
            )
            .toList()
    }
}
