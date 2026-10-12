/*
 * PlasmaAOSP: when PC Mode is on, match Axion chrome behavior —
 * force landscape, hide stock status/nav via StatusBarManager + immersive policy.
 * Stock Launcher taskbar/pill is destroyed by TaskbarManager AX_PC_MODE observer
 * (do NOT flip ENABLE_TASKBAR / NAVIGATION_BAR_HINT — Voltage onTaskbarChanged System.exit).
 */
package com.android.axion.axpcmode.utils

import android.app.StatusBarManager
import android.content.Context
import android.provider.Settings
import android.view.Display
import android.util.Log
import android.view.Surface
import android.view.WindowManagerGlobal

object PcModeSystemChrome {
    private const val TAG = "PcModeSystemChrome"
    private const val KEY_SAVED_ACCEL = "ax_pc_mode_saved_accel_rotation"
    private const val KEY_SAVED_USER_ROT = "ax_pc_mode_saved_user_rotation"
    private const val KEY_SAVED_POLICY = "ax_pc_mode_saved_policy_control"
    private const val KEY_CHROME_APPLIED = "ax_pc_mode_chrome_applied"

    // Hide stock home/back/recents + status chrome; shade/QS also suppressed —
    // AxPcMode Taskbar hosts its own panels.
    private const val DISABLE_FLAGS =
        StatusBarManager.DISABLE_EXPAND or
            StatusBarManager.DISABLE_NOTIFICATION_ICONS or
            StatusBarManager.DISABLE_NOTIFICATION_ALERTS or
            StatusBarManager.DISABLE_SYSTEM_INFO or
            StatusBarManager.DISABLE_HOME or
            StatusBarManager.DISABLE_RECENT or
            StatusBarManager.DISABLE_BACK or
            StatusBarManager.DISABLE_CLOCK or
            StatusBarManager.DISABLE_SEARCH

    private const val DISABLE2_FLAGS =
        StatusBarManager.DISABLE2_QUICK_SETTINGS or
            StatusBarManager.DISABLE2_SYSTEM_ICONS or
            StatusBarManager.DISABLE2_NOTIFICATION_SHADE or
            StatusBarManager.DISABLE2_ROTATE_SUGGESTIONS

    fun apply(context: Context, enabled: Boolean, secondaryOnly: Boolean) {
        if (enabled && !secondaryOnly) {
            applyChrome(context)
        } else {
            restoreChrome(context)
        }
    }

    private fun applyChrome(context: Context) {
        val cr = context.contentResolver
        val already = Settings.Secure.getInt(cr, KEY_CHROME_APPLIED, 0) == 1
        if (!already) {
            Settings.Secure.putInt(
                cr,
                KEY_SAVED_ACCEL,
                Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 1),
            )
            Settings.Secure.putInt(
                cr,
                KEY_SAVED_USER_ROT,
                Settings.System.getInt(cr, Settings.System.USER_ROTATION, Surface.ROTATION_0),
            )
            Settings.Secure.putString(
                cr,
                KEY_SAVED_POLICY,
                Settings.Global.getString(cr, Settings.Global.POLICY_CONTROL) ?: "",
            )
            Settings.Secure.putInt(cr, KEY_CHROME_APPLIED, 1)
        }

        try {
            Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0)
            Settings.System.putInt(cr, Settings.System.USER_ROTATION, Surface.ROTATION_90)
            Settings.Global.putString(cr, Settings.Global.POLICY_CONTROL, "immersive.full=*")
        } catch (e: Exception) {
            Log.w(TAG, "settings chrome write failed", e)
        }

        try {
            val wms = WindowManagerGlobal.getWindowManagerService()
            wms?.freezeRotation(Surface.ROTATION_90, "AxPcMode")
            wms?.freezeDisplayRotation(Display.DEFAULT_DISPLAY, Surface.ROTATION_90, "AxPcMode")
        } catch (e: Exception) {
            Log.w(TAG, "freezeRotation failed", e)
        }

        // Re-apply every enable — SystemUI may re-enable status/nav after boot or policy churn.
        try {
            val sb = context.getSystemService(StatusBarManager::class.java)
            sb?.disable(DISABLE_FLAGS)
            sb?.disable2(DISABLE2_FLAGS)
            sb?.collapsePanels()
        } catch (e: Exception) {
            Log.w(TAG, "StatusBarManager disable failed", e)
        }
        Log.i(TAG, "chrome applied (landscape + hide stock nav/status)")
    }

    private fun restoreChrome(context: Context) {
        val cr = context.contentResolver
        try {
            context.getSystemService(StatusBarManager::class.java)?.disable(
                StatusBarManager.DISABLE_NONE)
            context.getSystemService(StatusBarManager::class.java)?.disable2(
                StatusBarManager.DISABLE2_NONE)
        } catch (_: Exception) {
        }
        try {
            val wms = WindowManagerGlobal.getWindowManagerService()
            wms?.thawDisplayRotation(Display.DEFAULT_DISPLAY, "AxPcMode")
            wms?.thawRotation("AxPcMode")
        } catch (_: Exception) {
        }

        if (Settings.Secure.getInt(cr, KEY_CHROME_APPLIED, 0) != 1) {
            return
        }

        val accel = Settings.Secure.getInt(cr, KEY_SAVED_ACCEL, 1)
        val userRot = Settings.Secure.getInt(cr, KEY_SAVED_USER_ROT, Surface.ROTATION_0)
        val policy = Settings.Secure.getString(cr, KEY_SAVED_POLICY)

        try {
            Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, accel)
            Settings.System.putInt(cr, Settings.System.USER_ROTATION, userRot)
            Settings.Global.putString(cr, Settings.Global.POLICY_CONTROL, policy ?: "")
        } catch (e: Exception) {
            Log.w(TAG, "restore settings failed", e)
        }

        Settings.Secure.putInt(cr, KEY_CHROME_APPLIED, 0)
        Log.i(TAG, "chrome restored")
    }
}
