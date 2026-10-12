/*
 * PlasmaAOSP: watch ax_pc_mode + display settings; launch desktop; apply DPI/size/chrome.
 * Replaces missing Axion system_server observer for usable PC Mode on Voltage.
 */
package com.android.axion.axpcmode.services

import android.app.Service
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.WindowManagerGlobal
import com.android.axion.axpcmode.utils.PcModeController
import com.android.axion.axpcmode.utils.PcModeSystemChrome

class PcModeBootstrapService : Service() {

    companion object {
        private const val TAG = "PcModeBootstrap"
        private const val KEY_DISPLAY_OFF = "ax_pc_mode_display_off"
        private const val KEY_DENSITY = "ax_pc_mode_density"
        private const val KEY_SECONDARY_DENSITY = "ax_pc_mode_secondary_density"
        private const val KEY_RESOLUTION = "ax_pc_mode_resolution_override"
        private const val KEY_TARGET_DISPLAY = "ax_pc_mode_target_display_id"
        private const val KEY_SECONDARY_ONLY = "ax_pc_mode_secondary_only"

        fun ensureStarted(context: Context) {
            try {
                context.startService(Intent(context, PcModeBootstrapService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "ensureStarted failed", e)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastEnabled: Boolean? = null
    private var savedBrightness: Int = -1

    private val settingsObserver =
        object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                onSettingsChanged()
            }
        }

    private val displayListener =
        object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                if (PcModeController.isEnabled(this@PcModeBootstrapService)) {
                    pickExternalDisplay(displayId)
                    applyDisplayPolicy()
                }
            }

            override fun onDisplayRemoved(displayId: Int) {
                if (PcModeController.isEnabled(this@PcModeBootstrapService)) {
                    applyDisplayPolicy()
                }
            }

            override fun onDisplayChanged(displayId: Int) {}
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val cr = contentResolver
        listOf(
                PcModeController.SETTING_KEY,
                KEY_DISPLAY_OFF,
                KEY_DENSITY,
                KEY_SECONDARY_DENSITY,
                KEY_RESOLUTION,
                KEY_SECONDARY_ONLY,
            )
            .forEach { key ->
                cr.registerContentObserver(Settings.Secure.getUriFor(key), false, settingsObserver)
            }
        getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, handler)
        lastEnabled = PcModeController.isEnabled(this)
        if (lastEnabled == true) {
            applyDisplayPolicy()
            maybeLaunchPhoneDesktop()
        }
        Log.i(TAG, "started enabled=$lastEnabled")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        onSettingsChanged()
        return START_STICKY
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(settingsObserver)
        getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
        super.onDestroy()
    }

    private fun isSecondaryOnly(): Boolean =
        Settings.Secure.getInt(contentResolver, KEY_SECONDARY_ONLY, 0) == 1

    private fun maybeLaunchPhoneDesktop() {
        if (!isSecondaryOnly()) {
            PcModeController.launchDesktop(this)
        }
    }

    private fun onSettingsChanged() {
        val enabled = PcModeController.isEnabled(this)
        val prev = lastEnabled
        lastEnabled = enabled
        // Enable → launch desktop. Disable → always tear down taskbar overlays
        // (settings put / tile / animation paths must not leave AxTaskbar residue).
        if (prev != null && prev != enabled) {
            if (enabled) {
                maybeLaunchPhoneDesktop()
            } else {
                PcModeController.stopTaskbars(this)
            }
        } else if (!enabled) {
            // Sticky service / boot with ax_pc_mode=0: clear any leftover overlays.
            PcModeController.stopTaskbars(this)
        }
        applyDisplayPolicy()
    }

    private fun applyDisplayPolicy() {
        val enabled = PcModeController.isEnabled(this)
        val secondaryOnly = isSecondaryOnly()
        PcModeSystemChrome.apply(this, enabled, secondaryOnly)

        val wms =
            try {
                WindowManagerGlobal.getWindowManagerService()
            } catch (e: Exception) {
                Log.w(TAG, "no WindowManagerService", e)
                null
            }
        val userId = UserHandle.myUserId()
        if (!enabled) {
            try {
                wms?.clearForcedDisplayDensityForUser(Display.DEFAULT_DISPLAY, userId)
                wms?.clearForcedDisplaySize(Display.DEFAULT_DISPLAY)
                val ext = findExternalDisplayId()
                if (ext != Display.INVALID_DISPLAY) {
                    wms?.clearForcedDisplayDensityForUser(ext, userId)
                    wms?.clearForcedDisplaySize(ext)
                }
            } catch (e: Exception) {
                Log.w(TAG, "clear forced display failed", e)
            }
            Settings.Secure.putInt(contentResolver, KEY_TARGET_DISPLAY, Display.INVALID_DISPLAY)
            restoreInternalBrightness()
            return
        }

        val density =
            Settings.Secure.getInt(contentResolver, KEY_DENSITY, 284).coerceIn(120, 420)
        val secondaryDensity =
            Settings.Secure.getInt(contentResolver, KEY_SECONDARY_DENSITY, 160).coerceIn(100, 320)
        val resolution = Settings.Secure.getString(contentResolver, KEY_RESOLUTION).orEmpty()

        if (!secondaryOnly) {
            try {
                wms?.setForcedDisplayDensityForUser(Display.DEFAULT_DISPLAY, density, userId)
            } catch (e: Exception) {
                Log.w(TAG, "set primary density failed", e)
            }
        }

        val extId = findExternalDisplayId()
        if (extId != Display.INVALID_DISPLAY) {
            Settings.Secure.putInt(contentResolver, KEY_TARGET_DISPLAY, extId)
            try {
                wms?.setForcedDisplayDensityForUser(extId, secondaryDensity, userId)
                parseResolution(resolution)?.let { (w, h) ->
                    wms?.setForcedDisplaySize(extId, w, h)
                }
            } catch (e: Exception) {
                Log.w(TAG, "set secondary display policy failed", e)
            }
            if (Settings.Secure.getInt(contentResolver, KEY_DISPLAY_OFF, 0) == 1) {
                dimInternalDisplay()
            } else {
                restoreInternalBrightness()
            }
        } else {
            Settings.Secure.putInt(
                contentResolver,
                KEY_TARGET_DISPLAY,
                if (secondaryOnly) Display.INVALID_DISPLAY else Display.DEFAULT_DISPLAY,
            )
            if (!secondaryOnly) {
                parseResolution(resolution)?.let { (w, h) ->
                    try {
                        wms?.setForcedDisplaySize(Display.DEFAULT_DISPLAY, w, h)
                    } catch (e: Exception) {
                        Log.w(TAG, "set primary size failed", e)
                    }
                }
            }
        }
    }

    private fun pickExternalDisplay(displayId: Int) {
        if (isRealExternal(displayId)) {
            Settings.Secure.putInt(contentResolver, KEY_TARGET_DISPLAY, displayId)
        }
    }

    private fun findExternalDisplayId(): Int {
        val dm = getSystemService(DisplayManager::class.java) ?: return Display.INVALID_DISPLAY
        for (d in dm.displays) {
            if (isRealExternal(d.displayId)) return d.displayId
        }
        return Display.INVALID_DISPLAY
    }

    private fun isRealExternal(displayId: Int): Boolean {
        if (displayId == Display.DEFAULT_DISPLAY || displayId == Display.INVALID_DISPLAY) {
            return false
        }
        val dm = getSystemService(DisplayManager::class.java) ?: return false
        val d = dm.getDisplay(displayId) ?: return false
        val name = d.name?.lowercase().orEmpty()
        if (name.contains("virtual") || name.contains("overlay") || name.contains("freeform")) {
            return false
        }
        val flags = d.flags
        if ((flags and Display.FLAG_PRESENTATION) != 0) return true
        return d.displayId != Display.DEFAULT_DISPLAY
    }

    private fun parseResolution(value: String): Pair<Int, Int>? {
        val parts = value.lowercase().split('x', '×')
        if (parts.size != 2) return null
        val w = parts[0].trim().toIntOrNull() ?: return null
        val h = parts[1].trim().toIntOrNull() ?: return null
        if (w < 640 || h < 480 || w > 4096 || h > 4096) return null
        if (w % 2 != 0 || h % 2 != 0) return null
        return w to h
    }

    private fun dimInternalDisplay() {
        try {
            if (savedBrightness < 0) {
                savedBrightness =
                    Settings.System.getInt(
                        contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            }
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 1)
            val pm = getSystemService(PowerManager::class.java)
            try {
                pm?.goToSleep(SystemClock.uptimeMillis())
            } catch (e: SecurityException) {
                Log.w(TAG, "goToSleep not permitted", e)
            }
        } catch (e: Exception) {
            Log.w(TAG, "dimInternalDisplay failed", e)
        }
    }

    private fun restoreInternalBrightness() {
        if (savedBrightness >= 0) {
            try {
                Settings.System.putInt(
                    contentResolver, Settings.System.SCREEN_BRIGHTNESS, savedBrightness)
            } catch (_: Exception) {
            }
            savedBrightness = -1
        }
    }
}
