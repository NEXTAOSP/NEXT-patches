/*
 * SPDX-FileCopyrightText: 2026 AuroraOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.avium.launcher

import android.app.WallpaperManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.graphics.theme.ThemePreference.Companion.MONO_THEME_VALUE
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.SimpleBroadcastReceiver
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Debug utilities for themed icon / Monet refresh (主屏幕设置 -> 杂项). */
object IconThemeDebugHelper {

    const val TAG = "AuroraOS-IconTheme"
    const val PREF_VERBOSE = "pref_icon_theme_debug_verbose"
    const val PREF_STATUS = "pref_icon_theme_debug_status"
    const val PREF_DUMP = "pref_icon_theme_debug_dump"
    const val PREF_FORCE_REFRESH = "pref_icon_theme_debug_force_refresh"
    const val PREF_FORCE_REFRESH_IGNORE = "pref_icon_theme_debug_force_refresh_ignore"
    const val PREF_CLEAR_CACHE = "pref_icon_theme_debug_clear_cache"
    const val PREF_RELOAD_MODEL = "pref_icon_theme_debug_reload_model"
    const val PREF_VERIFY_STATE = "pref_icon_theme_debug_verify_state"
    const val PREF_OVERLAY_PREVIEW = "pref_icon_theme_debug_overlay_preview"
    const val PREF_LOG_DUMP = "pref_icon_theme_debug_log_dump"
    const val CATEGORY_KEY = "pref_icon_theme_debug_category"

    const val ACTION_DUMP = "com.artistos.launcher.action.ICON_THEME_DEBUG_DUMP"
    const val ACTION_REFRESH = "com.artistos.launcher.action.ICON_THEME_DEBUG_REFRESH"
    const val ACTION_CLEAR_CACHE = "com.artistos.launcher.action.ICON_THEME_DEBUG_CLEAR_CACHE"

    @Volatile
    private var receiverRegistered = false

    fun ensureBroadcastReceiver(context: Context) {
        if (receiverRegistered) return
        synchronized(this) {
            if (receiverRegistered) return
            val appContext = context.applicationContext
            val receiver =
                SimpleBroadcastReceiver(appContext, MAIN_EXECUTOR) { intent ->
                    when (intent?.action) {
                        ACTION_DUMP -> logDump(appContext)
                        ACTION_REFRESH -> forceRefresh(appContext, ignoreMonoCheck = true)
                        ACTION_CLEAR_CACHE -> clearIconCaches(appContext)
                    }
                }
            receiver.register(
                SimpleBroadcastReceiver.actionsFilter(ACTION_DUMP, ACTION_REFRESH, ACTION_CLEAR_CACHE),
                Context.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
            Log.i(TAG, "debug broadcast receiver registered")
        }
    }

    fun bindSettings(fragment: PreferenceFragmentCompat) {
        val context = fragment.requireContext()
        ensureBroadcastReceiver(context)
        val screen = fragment.preferenceScreen ?: return
        val category = screen.findPreference<PreferenceCategory>(CATEGORY_KEY) ?: return

        screen.findPreference<SwitchPreferenceCompat>(PREF_VERBOSE)?.setOnPreferenceChangeListener { _, value ->
            ThemeManager.DEBUG_VERBOSE = value as Boolean
            Log.i(TAG, "verbose logging ${if (value) "enabled" else "disabled"}")
            true
        }
        ThemeManager.DEBUG_VERBOSE =
            LauncherPrefs.getPrefs(context).getBoolean(PREF_VERBOSE, true)

        bindClick(screen, PREF_DUMP) { showDumpDialog(context) }
        bindClick(screen, PREF_FORCE_REFRESH) {
            forceRefresh(context, ignoreMonoCheck = false)
            toast(context, R.string.icon_theme_debug_refresh_toast)
        }
        bindClick(screen, PREF_FORCE_REFRESH_IGNORE) {
            forceRefresh(context, ignoreMonoCheck = true)
            toast(context, R.string.icon_theme_debug_refresh_toast)
        }
        bindClick(screen, PREF_CLEAR_CACHE) {
            clearIconCaches(context)
            toast(context, R.string.icon_theme_debug_clear_cache_toast)
        }
        bindClick(screen, PREF_RELOAD_MODEL) {
            forceModelReload(context)
            toast(context, R.string.icon_theme_debug_reload_toast)
        }
        bindClick(screen, PREF_VERIFY_STATE) {
            ThemeManager.INSTANCE.get(context).debugVerifyIconState()
            toast(context, R.string.icon_theme_debug_verify_toast)
        }
        bindClick(screen, PREF_OVERLAY_PREVIEW) {
            IconThemeRefreshController.previewOverlay(3500)
            toast(context, R.string.icon_theme_debug_overlay_toast)
        }
        bindClick(screen, PREF_LOG_DUMP) {
            logDump(context)
            toast(context, R.string.icon_theme_debug_log_toast)
        }

        updateStatusSummary(context, screen.findPreference(PREF_STATUS))
        category.isVisible = true
    }

    fun updateStatusSummary(context: Context, preference: Preference?) {
        preference ?: return
        val stats = IconThemeRefreshController.debugStatsLine()
        preference.summary = stats
    }

    fun buildDump(context: Context): String {
        val tm = ThemeManager.INSTANCE.get(context)
        val app = LauncherAppState.getInstance(context)
        val idp = LauncherAppState.getIDP(context)
        val wm = context.getSystemService(WallpaperManager::class.java)
        val colors = wm?.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        val themePref = tm.themePreferenceValueForDebug()
        val launcher = runCatching { Launcher.getLauncher(context) }.getOrNull()

        return buildString {
            appendLine("=== AuroraOS icon theme debug ===")
            appendLine("time: ${timestamp()}")
            appendLine()
            appendLine("[theme]")
            appendLine("mono themed icons: ${themePref == MONO_THEME_VALUE}")
            appendLine("theme pref: $themePref")
            appendLine("theme code: ${tm.iconState.themeCode}")
            appendLine("theme unique id: ${tm.iconState.toUniqueId()}")
            appendLine("theme controller: ${tm.themeController?.javaClass?.simpleName ?: "null"}")
            appendLine("icon theme enabled: ${tm.isIconThemeEnabled}")
            appendLine("verbose log: ${ThemeManager.DEBUG_VERBOSE}")
            appendLine()
            appendLine("[wallpaper colors]")
            if (colors == null) {
                appendLine("wallpaper colors: null")
            } else {
                appendLine("primary: ${wallpaperColorLine(colors.primaryColor)}")
                appendLine("secondary: ${wallpaperColorLine(colors.secondaryColor)}")
                appendLine("tertiary: ${wallpaperColorLine(colors.tertiaryColor)}")
            }
            appendLine()
            appendLine("[launcher]")
            appendLine("workspace loading: ${launcher?.isWorkspaceLoading}")
            appendLine("launcher alive: ${launcher != null}")
            appendLine("icon dpi: ${idp.fillResIconDpi}")
            appendLine("icon bitmap size: ${idp.iconBitmapSize}")
            appendLine()
            appendLine("[refresh stats]")
            appendLine(IconThemeRefreshController.debugDump())
        }
    }

    fun logDump(context: Context) {
        val dump = buildDump(context)
        dump.lineSequence().forEach { Log.i(TAG, it) }
    }

    fun forceRefresh(context: Context, ignoreMonoCheck: Boolean) {
        Log.i(TAG, "manual force refresh (ignoreMono=$ignoreMonoCheck)")
        ThemeManager.INSTANCE.get(context).debugForceRefreshThemedIcons(ignoreMonoCheck)
    }

    fun clearIconCaches(context: Context) {
        Log.i(TAG, "manual clear icon caches")
        val app = LauncherAppState.getInstance(context)
        val idp = LauncherAppState.getIDP(context)
        MODEL_EXECUTOR.execute {
            app.iconCache.clearMemoryCache()
            app.iconCache.updateIconParams(idp.fillResIconDpi, idp.iconBitmapSize)
            Log.i(TAG, "icon memory cache cleared + icon DB reset scheduled")
        }
    }

    fun forceModelReload(context: Context) {
        Log.i(TAG, "manual model forceReload")
        LauncherAppState.getInstance(context).model.forceReload()
    }

    private fun showDumpDialog(context: Context) {
        val dump = buildDump(context)
        AlertDialog.Builder(context)
            .setTitle(R.string.icon_theme_debug_dump_title)
            .setMessage(dump)
            .setPositiveButton(R.string.icon_theme_debug_copy) { _, _ ->
                copyToClipboard(context, dump)
                toast(context, R.string.icon_theme_debug_copied_toast)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun copyToClipboard(context: Context, text: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("icon_theme_debug", text))
    }

    private fun bindClick(screen: PreferenceScreen, key: String, action: () -> Unit) {
        screen.findPreference<Preference>(key)?.setOnPreferenceClickListener {
            action()
            true
        }
    }

    private fun toast(context: Context, resId: Int) {
        Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
    }

    private fun wallpaperColorLine(color: android.graphics.Color?): String {
        if (color == null) return "null"
        return colorLine(color.toArgb())
    }

    private fun colorLine(color: Int?): String {
        if (color == null) return "null"
        return String.format(
            Locale.US,
            "#%08X (r=%d g=%d b=%d)",
            color,
            Color.red(color),
            Color.green(color),
            Color.blue(color),
        )
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
}
