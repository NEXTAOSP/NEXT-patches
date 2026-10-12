/*
 * PlasmaAOSP: enable/disable Axion PC Mode.
 * Display policy + desktop launch are handled by PcModeBootstrapService.
 */
package com.android.axion.axpcmode.utils

import android.content.Context
import android.content.Intent
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import com.android.axion.axpcmode.activities.PcModeAnimationActivity
import com.android.axion.axpcmode.activities.PcModeLauncherActivity
import com.android.axion.axpcmode.services.PcModeBootstrapService
import com.android.axion.axpcmode.services.SecondaryTaskbarService
import com.android.axion.axpcmode.services.TaskbarService

object PcModeController {
    private const val TAG = "PcModeController"
    const val SETTING_KEY = "ax_pc_mode"

    fun isEnabled(context: Context): Boolean {
        return Settings.Secure.getIntForUser(
            context.contentResolver, SETTING_KEY, 0, UserHandle.USER_CURRENT) == 1
    }

    /** Tear down Ax taskbar overlays so exit leaves no gesture/nav residue. */
    fun stopTaskbars(context: Context) {
        val app = context.applicationContext
        try {
            TaskbarService.stop(app)
        } catch (e: Exception) {
            Log.w(TAG, "TaskbarService.stop failed", e)
        }
        try {
            SecondaryTaskbarService.stop(app)
        } catch (e: Exception) {
            Log.w(TAG, "SecondaryTaskbarService.stop failed", e)
        }
    }

    /** Write setting; bootstrap observer launches/exits desktop and applies display policy. */
    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        PcModeBootstrapService.ensureStarted(app)
        val currently = isEnabled(app)
        if (enabled == currently) {
            if (enabled) {
                launchDesktop(app)
            } else {
                // Already off but overlays may linger from a prior buggy exit.
                stopTaskbars(app)
            }
            return
        }
        Settings.Secure.putIntForUser(
            app.contentResolver, SETTING_KEY, if (enabled) 1 else 0, UserHandle.USER_CURRENT)
        if (enabled) {
            launchDesktop(app)
        } else {
            stopTaskbars(app)
            exitDesktop(app)
        }
    }

    fun launchDesktop(context: Context) {
        // secondary-only: keep phone UI; HDMI path starts SecondaryPcModeLauncherActivity.
        if (Settings.Secure.getInt(
                context.contentResolver, "ax_pc_mode_secondary_only", 0) == 1) {
            return
        }
        try {
            val intent = Intent(context, PcModeLauncherActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch PcModeLauncherActivity", e)
        }
    }

    fun exitDesktop(context: Context) {
        try {
            val intent = Intent(context, PcModeAnimationActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(PcModeAnimationActivity.EXTRA_EXIT_PC_MODE, true)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to exit PC mode", e)
            Settings.Secure.putIntForUser(
                context.contentResolver, SETTING_KEY, 0, UserHandle.USER_CURRENT)
        }
    }
}
