// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup

import android.Manifest
import android.app.appbackup.AppBackupInfo
import android.app.appbackup.AppDataBackupRestoreManager
import android.app.appbackup.BackupResult
import android.app.appbackup.IBackupProgressCallback
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.ContactsContract
import android.provider.Settings
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.json.JSONObject

data class LocalArchiveOutcome(
    val hasVbakArchives: Boolean,
    val hasSystemSnapshot: Boolean,
    val warnings: List<String>,
)

/**
 * Integrates NEXTAOSP/VoltageOS built-in Shinkai AppDataBackupService (.vbak archives
 * for APK + CE/DE + external data, call logs, SMS, and Wi-Fi) plus contacts VCF and
 * system/ROM settings snapshot export so SyncEngine can push them over aurorazt0.
 */
object SystemAndAppBackupEngine {
    private const val TAG = "AuroraSystemBackup"
    const val VBAK_DIR_PATH = "/sdcard/AppDataBackup"
    const val LOCAL_VBAK_URI = "local://AppDataBackup"
    const val LOCAL_SYSTEM_SNAPSHOT_URI = "local://system-snapshot"

    private val SELF_PROTECTED_PACKAGES = setOf(
        "org.auroraaosp.autobackup",
        "org.auroraaosp.proxy",
    )

    fun vbakDirectory(): File = File(Environment.getExternalStorageDirectory(), "AppDataBackup")

    fun systemSnapshotDirectory(context: Context): File = File(context.filesDir, "system-snapshot")

    fun listEligibleApps(context: Context): List<AppBackupInfo> {
        val mgr = manager(context) ?: return emptyList()
        return runCatching {
            mgr.installedApps
                .filterNot { it.packageName == context.packageName || it.packageName in SELF_PROTECTED_PACKAGES }
                .sortedBy { (it.label ?: it.packageName).lowercase() }
        }.getOrDefault(emptyList())
    }

    fun runLocalArchives(
        context: Context,
        config: BackupConfig,
        onStatus: (String) -> Unit,
        cancelled: () -> Boolean,
    ): LocalArchiveOutcome {
        val warnings = mutableListOf<String>()
        var requestedVbak = false
        var hasSysSnap = false

        val pass = config.archivePassphrase.ifBlank { null }
        val mgr = if (config.backupApps || config.backupSystemData) manager(context) else null
        if ((config.backupApps || config.backupSystemData) && mgr == null) {
            warnings += "系统 app_data_backup 服务不可用"
        }

        if (config.backupApps && mgr != null && !cancelled()) {
            val allApps = runCatching { mgr.installedApps }.getOrDefault(emptyList())
                .filterNot { it.packageName == context.packageName || it.packageName in SELF_PROTECTED_PACKAGES }
            val targets = if (config.selectedPackages.isEmpty()) {
                allApps.map { it.packageName }
            } else {
                val installedSet = allApps.map { it.packageName }.toHashSet()
                config.selectedPackages.filter { it in installedSet }
            }
            if (targets.isNotEmpty()) {
                onStatus("正在归档 ${targets.size} 个应用（APK + CE/DE + 外部数据）…")
                val err = runAppBackupBlocking(
                    mgr = mgr,
                    packages = targets,
                    excludeCache = config.excludeAppCache,
                    passphrase = pass,
                    keepVersions = config.keepArchiveVersions,
                    onProgress = { pkg, idx, total ->
                        onStatus("正在归档应用 ($idx/$total)：$pkg")
                    },
                    cancelled = cancelled,
                )
                if (err != null) warnings += "应用归档：$err"
                requestedVbak = true
            }
        }

        if (config.backupSystemData && mgr != null && !cancelled()) {
            val types = listOf(
                AppDataBackupRestoreManager.DATA_TYPE_CALL_LOGS to "通话记录",
                AppDataBackupRestoreManager.DATA_TYPE_MESSAGES to "短信",
                AppDataBackupRestoreManager.DATA_TYPE_WIFI to "Wi-Fi 配置",
            )
            for ((dataType, label) in types) {
                if (cancelled()) break
                onStatus("正在归档系统数据：$label…")
                val err = runSystemDataBackupBlocking(
                    mgr = mgr,
                    dataType = dataType,
                    passphrase = pass,
                    keepVersions = config.keepArchiveVersions,
                    cancelled = cancelled,
                )
                if (err != null) warnings += "$label：$err"
                requestedVbak = true
            }
        }

        if (config.backupContactsAndSettings && !cancelled()) {
            onStatus("正在导出联系人与系统设置…")
            val dir = systemSnapshotDirectory(context)
            dir.mkdirs()
            runCatching { exportSettingsSnapshot(context, File(dir, "settings-snapshot.json")) }
                .onFailure { warnings += "系统设置导出失败：${it.message}" }
            runCatching { exportInstalledPackages(context, File(dir, "installed-packages.json")) }
                .onFailure { warnings += "应用清单导出失败：${it.message}" }
            if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                runCatching { exportContactsVcf(context, File(dir, "contacts.vcf")) }
                    .onFailure { warnings += "联系人导出失败：${it.message}" }
            } else {
                warnings += "未授予通讯录读取权限，已跳过联系人导出"
            }
            hasSysSnap = dir.listFiles()?.any { it.isFile && !it.name.endsWith(".tmp") } == true
        }

        var hasVbak = false
        if (requestedVbak) {
            val vbakDir = vbakDirectory()
            if (!vbakDir.exists()) {
                warnings += "归档目录 $VBAK_DIR_PATH 尚不存在"
            } else if (!vbakDir.canRead()) {
                warnings += "缺少所有文件访问权限，无法读取 $VBAK_DIR_PATH"
            } else {
                hasVbak = vbakDir.listFiles()?.any { it.isFile && !it.name.endsWith(".tmp") } == true
                if (!hasVbak) {
                    warnings += "归档目录 $VBAK_DIR_PATH 中没有可上传的 .vbak 文件"
                }
            }
        }
        return LocalArchiveOutcome(hasVbak, hasSysSnap, warnings)
    }

    private fun manager(context: Context): AppDataBackupRestoreManager? =
        context.getSystemService(Context.APP_DATA_BACKUP_SERVICE) as? AppDataBackupRestoreManager

    private fun runAppBackupBlocking(
        mgr: AppDataBackupRestoreManager,
        packages: List<String>,
        excludeCache: Boolean,
        passphrase: String?,
        keepVersions: Int,
        onProgress: (String, Int, Int) -> Unit,
        cancelled: () -> Boolean,
    ): String? {
        val latch = CountDownLatch(1)
        val finalResult = AtomicReference<BackupResult?>()
        val cb = object : IBackupProgressCallback.Stub() {
            override fun onBackupStarted(operationToken: String?, totalPackages: Int) = Unit
            override fun onPackageBackupStarted(
                operationToken: String?,
                packageName: String?,
                currentIndex: Int,
                totalPackages: Int,
            ) {
                onProgress(packageName.orEmpty(), currentIndex, totalPackages)
            }

            override fun onPackageBackupFinished(
                operationToken: String?,
                packageName: String?,
                result: BackupResult?,
            ) = Unit

            override fun onBackupFinished(operationToken: String?, result: BackupResult?) {
                finalResult.set(result)
                latch.countDown()
            }

            override fun onBackupCancelled(operationToken: String?) {
                finalResult.set(BackupResult.cancelled())
                latch.countDown()
            }
        }
        val token = mgr.backupPackages(
            packages,
            VBAK_DIR_PATH,
            excludeCache,
            cb,
            passphrase,
            AppDataBackupRestoreManager.COMPONENT_ALL,
            keepVersions,
        )
        if (token.isBlank()) return "启动应用归档失败"
        return awaitBackup(mgr, token, latch, finalResult, cancelled)
    }

    private fun runSystemDataBackupBlocking(
        mgr: AppDataBackupRestoreManager,
        dataType: Int,
        passphrase: String?,
        keepVersions: Int,
        cancelled: () -> Boolean,
    ): String? {
        val latch = CountDownLatch(1)
        val finalResult = AtomicReference<BackupResult?>()
        val cb = object : IBackupProgressCallback.Stub() {
            override fun onBackupStarted(operationToken: String?, totalPackages: Int) = Unit
            override fun onPackageBackupStarted(
                operationToken: String?,
                packageName: String?,
                currentIndex: Int,
                totalPackages: Int,
            ) = Unit

            override fun onPackageBackupFinished(
                operationToken: String?,
                packageName: String?,
                result: BackupResult?,
            ) = Unit

            override fun onBackupFinished(operationToken: String?, result: BackupResult?) {
                finalResult.set(result)
                latch.countDown()
            }

            override fun onBackupCancelled(operationToken: String?) {
                finalResult.set(BackupResult.cancelled())
                latch.countDown()
            }
        }
        val token = runCatching {
            mgr.backupSystemData(dataType, passphrase, keepVersions, cb)
        }.getOrElse {
            return it.message ?: "启动系统数据归档失败"
        }
        if (token.isBlank()) return "启动系统数据归档失败"
        return awaitBackup(mgr, token, latch, finalResult, cancelled)
    }

    private fun awaitBackup(
        mgr: AppDataBackupRestoreManager,
        token: String,
        latch: CountDownLatch,
        finalResult: AtomicReference<BackupResult?>,
        cancelled: () -> Boolean,
    ): String? {
        var cancelRequested = false
        val deadline = System.currentTimeMillis() + 30 * 60 * 1000L
        while (!latch.await(1, TimeUnit.SECONDS)) {
            if (cancelled() && !cancelRequested) {
                cancelRequested = true
                runCatching { mgr.cancelOperation(token) }
            }
            if (System.currentTimeMillis() > deadline) {
                runCatching { mgr.cancelOperation(token) }
                return "归档超时"
            }
        }
        val res = finalResult.get() ?: return null
        if (res.isSuccess) return null
        if (res.errorCode == BackupResult.ERROR_CANCELLED) throw SyncCancelledException()
        return res.message ?: "error ${res.errorCode}"
    }

    private fun exportSettingsSnapshot(context: Context, outFile: File) {
        val sensitiveKeys = setOf("android_id", "bluetooth_address", "bluetooth_name")
        val sensitiveSubstrings = listOf(
            "password", "secret", "token", "keybox", "private_key", "credential", "passphrase",
        )
        fun dumpTable(uri: Uri): JSONObject {
            val obj = JSONObject()
            context.contentResolver.query(uri, arrayOf("name", "value"), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val key = c.getString(0) ?: continue
                    val lower = key.lowercase()
                    if (lower in sensitiveKeys || sensitiveSubstrings.any { lower.contains(it) }) {
                        continue
                    }
                    val value = if (c.isNull(1)) JSONObject.NULL else c.getString(1)
                    obj.put(key, value)
                }
            }
            return obj
        }
        val root = JSONObject()
            .put("device", Build.DEVICE)
            .put("model", Build.MODEL)
            .put("build_id", Build.ID)
            .put("exported_at", System.currentTimeMillis())
            .put("system", dumpTable(Settings.System.CONTENT_URI))
            .put("secure", dumpTable(Settings.Secure.CONTENT_URI))
            .put("global", dumpTable(Settings.Global.CONTENT_URI))
        writeAtomic(outFile, root.toString(2).toByteArray(Charsets.UTF_8))
    }

    private fun exportInstalledPackages(context: Context, outFile: File) {
        val pm = context.packageManager
        val arr = JSONArray()
        for (pkg in pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))) {
            val appInfo = pkg.applicationInfo ?: continue
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem) continue
            arr.put(
                JSONObject()
                    .put("package", pkg.packageName)
                    .put("label", runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg.packageName))
                    .put("version_name", pkg.versionName.orEmpty())
                    .put("version_code", pkg.longVersionCode),
            )
        }
        val root = JSONObject()
            .put("device", Build.DEVICE)
            .put("count", arr.length())
            .put("packages", arr)
        writeAtomic(outFile, root.toString(2).toByteArray(Charsets.UTF_8))
    }

    private fun exportContactsVcf(context: Context, outFile: File) {
        val lookupKeys = mutableListOf<String>()
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts.LOOKUP_KEY),
            null,
            null,
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                c.getString(0)?.takeIf { it.isNotBlank() }?.let { lookupKeys += it }
            }
        }
        val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
        FileOutputStream(tmp).use { out ->
            for (key in lookupKeys) {
                val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, key)
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.copyTo(out) }
                }.onFailure { Log.w(TAG, "skip contact $key: ${it.message}") }
            }
            out.fd.sync()
        }
        if (!tmp.renameTo(outFile)) {
            tmp.copyTo(outFile, overwrite = true)
            tmp.delete()
        }
    }

    private fun writeAtomic(target: File, data: ByteArray) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use {
            it.write(data)
            it.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }
}
