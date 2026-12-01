// SPDX-License-Identifier: Apache-2.0
package org.prismengine.bridge

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.fonts.FontManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.util.Log
import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prismengine.runtime.PrismPack
import org.prismengine.runtime.PrismSystemConfig
import org.prismengine.runtime.SystemAudioSpec
import org.prismengine.runtime.SystemWallpaperSpec

data class BridgeApplyReport(
    val generation: Long,
    val stagedDir: File?,
    val fontApplied: Boolean = false,
    val audioApplied: Boolean = false,
    val wallpaperApplied: Boolean = false,
    val warnings: List<String> = emptyList(),
)

/**
 * Privileged AOSP bridge that stages a `.prism` pack's system assets into a controlled read-only
 * directory (`/data/system/prism/active/` when writable, falling back to app files dir) and
 * dispatches font, audio, and wallpaper declarations to native Android system services.
 */
class PrismSystemBridge(private val context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun apply(
        pack: PrismPack,
        applyWallpaper: Boolean = true,
    ): BridgeApplyReport {
        val warnings = mutableListOf<String>()
        val generation = nextGeneration()
        val stagedDir = stageSystemAssets(pack, generation, warnings)

        val fontApplied = applyFont(pack, warnings)
        val audioApplied = applyAudio(pack.systemTheme.audio, stagedDir, warnings)
        val wallpaperApplied = if (applyWallpaper) {
            applyWallpaper(pack, pack.systemTheme.wallpaper, warnings)
        } else {
            false
        }

        broadcastThemeChanged(generation)
        return BridgeApplyReport(
            generation = generation,
            stagedDir = stagedDir,
            fontApplied = fontApplied,
            audioApplied = audioApplied,
            wallpaperApplied = wallpaperApplied,
            warnings = warnings,
        )
    }

    fun restoreDefaults(): BridgeApplyReport {
        val warnings = mutableListOf<String>()
        val generation = nextGeneration()

        val root = resolveWritableRoot()
        if (root != null) {
            val activeDir = File(root, ACTIVE_SUBDIR)
            if (activeDir.exists()) activeDir.deleteRecursively()
            writeWorldReadable(File(root, GENERATION_FILE), generation.toString().toByteArray())
        }

        restoreFont(warnings)
        restoreAudio(warnings)
        broadcastThemeChanged(generation)

        return BridgeApplyReport(
            generation = generation,
            stagedDir = null,
            warnings = warnings,
        )
    }

    private fun resolveWritableRoot(): File? {
        val systemRoot = File(PrismSystemConfig.SYSTEM_ACTIVE_DIR)
        if ((systemRoot.isDirectory || systemRoot.mkdirs()) && systemRoot.canWrite()) {
            systemRoot.setReadable(true, false)
            systemRoot.setExecutable(true, false)
            return systemRoot
        }
        val fallback = File(appContext.filesDir, "prism-system")
        return if (fallback.isDirectory || fallback.mkdirs()) fallback else null
    }

    private fun stageSystemAssets(
        pack: PrismPack,
        generation: Long,
        warnings: MutableList<String>,
    ): File? {
        val root = resolveWritableRoot() ?: run {
            warnings += "Unable to access writable Prism staging directory"
            return null
        }
        val tmpDir = File(root, ".active-$generation")
        val targetDir = File(root, ACTIVE_SUBDIR)
        val oldDir = File(root, ".active-old-$generation")
        return runCatching {
            if (tmpDir.exists()) tmpDir.deleteRecursively()
            tmpDir.mkdirs()
            tmpDir.setReadable(true, false)
            tmpDir.setExecutable(true, false)

            val sys = pack.systemTheme

            // 1. Icons
            sys.icons?.let { icons ->
                val iconsDir = mkdirWorldReadable(File(tmpDir, "icons"))
                val sysMap = linkedMapOf<String, String>()
                icons.system.forEach { (key, resPath) ->
                    val name = copyResource(pack, resPath, iconsDir)
                    if (name != null) sysMap[key] = name
                }
                val launcherMap = linkedMapOf<String, String>()
                icons.launcher.forEach { (pkg, resPath) ->
                    val name = copyResource(pack, resPath, iconsDir)
                    if (name != null) launcherMap[pkg] = name
                }
                writeWorldReadable(File(iconsDir, "system_map.json"), json.encodeToString(sysMap).toByteArray())
                writeWorldReadable(File(iconsDir, "launcher_map.json"), json.encodeToString(launcherMap).toByteArray())
            }

            // 2. Audio
            sys.audio?.let { audio ->
                val audioDir = mkdirWorldReadable(File(tmpDir, "audio"))
                val allPaths = linkedSetOf<String>()
                listOfNotNull(
                    audio.ringtone, audio.notification, audio.alarm,
                    audio.lock, audio.unlock, audio.trusted,
                    audio.charging, audio.wirelessCharging,
                ).forEach { allPaths += it }
                allPaths += audio.effects.values
                allPaths.forEach { copyResource(pack, it, audioDir) }

                val effectsMap = linkedMapOf<String, String>()
                audio.effects.forEach { (effectKey, resPath) ->
                    val fileName = resPath.substringAfterLast('/')
                    effectsMap[effectKey] = File(File(targetDir, "audio"), fileName).absolutePath
                }
                writeWorldReadable(File(audioDir, "effects.json"), json.encodeToString(effectsMap).toByteArray())
            }

            // 3. Haptics
            sys.haptics?.let { haptics ->
                writeWorldReadable(File(tmpDir, "haptics.json"), json.encodeToString(haptics).toByteArray())
            }

            // 4. QS Header
            sys.qsHeader?.let { qs ->
                val qsDir = mkdirWorldReadable(File(tmpDir, "qs_header"))
                qs.image?.let { copyResource(pack, it, qsDir) }
                qs.daylight.values.forEach { copyResource(pack, it, qsDir) }
                writeWorldReadable(File(qsDir, "config.json"), json.encodeToString(qs).toByteArray())
            }

            // 5. UDFPS
            sys.udfps?.let { udfps ->
                val udfpsDir = mkdirWorldReadable(File(tmpDir, "udfps"))
                udfps.icon?.let { copyResource(pack, it, udfpsDir) }
                udfps.animationFrames.forEach { copyResource(pack, it, udfpsDir) }
                writeWorldReadable(File(udfpsDir, "config.json"), json.encodeToString(udfps).toByteArray())
            }

            // 6. Wallpaper
            sys.wallpaper?.let { wp ->
                val wpDir = mkdirWorldReadable(File(tmpDir, "wallpaper"))
                wp.home?.let { copyResource(pack, it, wpDir) }
                wp.lock?.let { copyResource(pack, it, wpDir) }
            }

            writeWorldReadable(File(tmpDir, GENERATION_FILE), generation.toString().toByteArray())

            if (oldDir.exists()) oldDir.deleteRecursively()
            if (targetDir.exists()) {
                check(targetDir.renameTo(oldDir)) { "Failed to rotate previous active directory" }
            }
            check(tmpDir.renameTo(targetDir)) { "Failed to commit staged active directory" }
            oldDir.deleteRecursively()
            writeWorldReadable(File(root, GENERATION_FILE), generation.toString().toByteArray())
            targetDir
        }.getOrElse { failure ->
            Log.w(TAG, "Failed to stage system theme assets", failure)
            tmpDir.deleteRecursively()
            warnings += "Staging failed: ${failure.message ?: failure.javaClass.simpleName}"
            null
        }
    }

    private fun applyFont(pack: PrismPack, warnings: MutableList<String>): Boolean {
        val fontSpec = pack.appearance.font.trim()
        if (fontSpec.isEmpty() || !fontSpec.startsWith("resources/")) {
            restoreFont(warnings)
            return false
        }
        val bytes = pack.resource(fontSpec) ?: return false
        val fontManager = appContext.getSystemService(FontManager::class.java) ?: return false
        val tempFile = File(appContext.cacheDir, "prism_system_font.ttf")
        return runCatching {
            tempFile.writeBytes(bytes)
            ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                val result = fontManager.installCustomFont(pfd)
                if (result != FontManager.RESULT_SUCCESS) {
                    warnings += "FontManager.installCustomFont returned $result"
                    false
                } else {
                    prefs.edit().putBoolean(KEY_FONT_OVERRIDDEN, true).apply()
                    true
                }
            }
        }.getOrElse { failure ->
            Log.w(TAG, "Failed to apply system font", failure)
            warnings += "Font apply failed: ${failure.message ?: failure.javaClass.simpleName}"
            false
        }.also {
            tempFile.delete()
        }
    }

    private fun restoreFont(warnings: MutableList<String>) {
        if (!prefs.getBoolean(KEY_FONT_OVERRIDDEN, false)) return
        val fontManager = appContext.getSystemService(FontManager::class.java) ?: return
        runCatching {
            val result = fontManager.clearCustomFont()
            if (result == FontManager.RESULT_SUCCESS) {
                prefs.edit().putBoolean(KEY_FONT_OVERRIDDEN, false).apply()
            } else {
                warnings += "FontManager.clearCustomFont returned $result"
            }
        }.onFailure { failure ->
            Log.w(TAG, "Failed to restore default font", failure)
            warnings += "Font restore failed: ${failure.message ?: failure.javaClass.simpleName}"
        }
    }

    private fun applyAudio(
        audio: SystemAudioSpec?,
        stagedDir: File?,
        warnings: MutableList<String>,
    ): Boolean {
        if (audio == null || stagedDir == null) {
            restoreAudio(warnings)
            return false
        }
        val audioDir = File(stagedDir, "audio")
        var anyApplied = false

        fun stagedPath(resPath: String?): File? {
            if (resPath == null) return null
            val f = File(audioDir, resPath.substringAfterLast('/'))
            return if (f.isFile) f else null
        }

        // Global UI sound keys (lock, unlock, trusted, charging)
        val globalPairs = listOf(
            Settings.Global.LOCK_SOUND to stagedPath(audio.lock),
            Settings.Global.UNLOCK_SOUND to stagedPath(audio.unlock),
            Settings.Global.TRUSTED_SOUND to stagedPath(audio.trusted),
            Settings.Global.WIRELESS_CHARGING_STARTED_SOUND to stagedPath(audio.wirelessCharging),
            KEY_CHARGING_STARTED_SOUND to stagedPath(audio.charging),
        )
        globalPairs.forEach { (key, file) ->
            if (file != null) {
                backupGlobalSettingIfNeeded(key)
                runCatching {
                    Settings.Global.putString(appContext.contentResolver, key, file.absolutePath)
                    anyApplied = true
                }.onFailure {
                    warnings += "Global audio key $key failed: ${it.message}"
                }
            }
        }

        // Ringtone / notification / alarm
        val ringtonePairs = listOf(
            RingtoneManager.TYPE_RINGTONE to stagedPath(audio.ringtone),
            RingtoneManager.TYPE_NOTIFICATION to stagedPath(audio.notification),
            RingtoneManager.TYPE_ALARM to stagedPath(audio.alarm),
        )
        ringtonePairs.forEach { (type, file) ->
            if (file != null) {
                backupRingtoneIfNeeded(type)
                runCatching {
                    RingtoneManager.setActualDefaultRingtoneUri(appContext, type, Uri.fromFile(file))
                    anyApplied = true
                }.onFailure {
                    warnings += "Ringtone type $type failed: ${it.message}"
                }
            }
        }

        return anyApplied || audio.effects.isNotEmpty()
    }

    private fun restoreAudio(warnings: MutableList<String>) {
        val globalKeys = listOf(
            Settings.Global.LOCK_SOUND,
            Settings.Global.UNLOCK_SOUND,
            Settings.Global.TRUSTED_SOUND,
            Settings.Global.WIRELESS_CHARGING_STARTED_SOUND,
            KEY_CHARGING_STARTED_SOUND,
        )
        globalKeys.forEach { key ->
            val backupKey = "backup_global_$key"
            if (prefs.contains(backupKey)) {
                val original = prefs.getString(backupKey, null)
                runCatching {
                    Settings.Global.putString(appContext.contentResolver, key, original)
                    prefs.edit().remove(backupKey).apply()
                }.onFailure {
                    warnings += "Restore $key failed: ${it.message}"
                }
            }
        }
        val ringtoneTypes = listOf(
            RingtoneManager.TYPE_RINGTONE,
            RingtoneManager.TYPE_NOTIFICATION,
            RingtoneManager.TYPE_ALARM,
        )
        ringtoneTypes.forEach { type ->
            val backupKey = "backup_ringtone_$type"
            if (prefs.contains(backupKey)) {
                val original = prefs.getString(backupKey, null)?.let(Uri::parse)
                runCatching {
                    RingtoneManager.setActualDefaultRingtoneUri(appContext, type, original)
                    prefs.edit().remove(backupKey).apply()
                }.onFailure {
                    warnings += "Restore ringtone $type failed: ${it.message}"
                }
            }
        }
    }

    private fun applyWallpaper(
        pack: PrismPack,
        wallpaper: SystemWallpaperSpec?,
        warnings: MutableList<String>,
    ): Boolean {
        if (wallpaper == null) return false
        val wm = WallpaperManager.getInstance(appContext)
        var applied = false
        wallpaper.home?.let { resPath ->
            val bytes = pack.resource(resPath)
            if (bytes != null) {
                runCatching {
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: error("Failed to decode home wallpaper")
                    try {
                        wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM)
                        applied = true
                    } finally {
                        bmp.recycle()
                    }
                }.onFailure { warnings += "Home wallpaper failed: ${it.message}" }
            }
        }
        wallpaper.lock?.let { resPath ->
            val bytes = pack.resource(resPath)
            if (bytes != null) {
                runCatching {
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: error("Failed to decode lock wallpaper")
                    try {
                        wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK)
                        applied = true
                    } finally {
                        bmp.recycle()
                    }
                }.onFailure { warnings += "Lock wallpaper failed: ${it.message}" }
            }
        }
        return applied
    }

    private fun backupGlobalSettingIfNeeded(key: String) {
        val backupKey = "backup_global_$key"
        if (!prefs.contains(backupKey)) {
            val current = Settings.Global.getString(appContext.contentResolver, key)
            prefs.edit().putString(backupKey, current).apply()
        }
    }

    private fun backupRingtoneIfNeeded(type: Int) {
        val backupKey = "backup_ringtone_$type"
        if (!prefs.contains(backupKey)) {
            val current = RingtoneManager.getActualDefaultRingtoneUri(appContext, type)?.toString()
            prefs.edit().putString(backupKey, current).apply()
        }
    }

    private fun copyResource(pack: PrismPack, resPath: String, destDir: File): String? {
        val bytes = pack.resource(resPath) ?: return null
        val fileName = resPath.substringAfterLast('/')
        writeWorldReadable(File(destDir, fileName), bytes)
        return fileName
    }

    private fun mkdirWorldReadable(dir: File): File {
        dir.mkdirs()
        dir.setReadable(true, false)
        dir.setExecutable(true, false)
        return dir
    }

    private fun writeWorldReadable(file: File, bytes: ByteArray) {
        file.writeBytes(bytes)
        file.setReadable(true, false)
    }

    private fun nextGeneration(): Long {
        val next = prefs.getLong(KEY_GENERATION, 0L) + 1L
        prefs.edit().putLong(KEY_GENERATION, next).apply()
        return next
    }

    private fun broadcastThemeChanged(generation: Long) {
        runCatching {
            val intent = Intent(PrismSystemConfig.ACTION_THEME_CHANGED).apply {
                putExtra(EXTRA_GENERATION, generation)
            }
            appContext.sendBroadcast(intent)
        }.onFailure {
            Log.w(TAG, "Failed to broadcast THEME_CHANGED", it)
        }
    }

    companion object {
        private const val TAG = "PrismSystemBridge"
        private const val PREFS_NAME = "prism_system_bridge"
        private const val ACTIVE_SUBDIR = "active"
        private const val GENERATION_FILE = "generation.txt"
        private const val SYSTEM_FONT_FAMILY = "sans-serif"
        private const val KEY_GENERATION = "generation"
        private const val KEY_FONT_OVERRIDDEN = "font_overridden"
        private const val KEY_CHARGING_STARTED_SOUND = "charging_started_sound"
        const val EXTRA_GENERATION = "generation"
    }
}
