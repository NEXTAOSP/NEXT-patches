/*
 * PlasmaAOSP shims for AxPcMode on Voltage 17 (missing Axion FreeformLauncher /
 * WindowManager.bringViewToFront / IActivityTaskManager.getTaskSnapshot).
 */
package com.android.axion.axpcmode.utils

import android.app.ActivityOptions
import android.app.WindowConfiguration
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.view.Display
import android.view.View
import android.view.WindowManager
import android.window.TaskSnapshotManager

object VoltageCompat {
    private const val TAG = "AxPcModeCompat"

    fun getTaskSnapshotBitmap(taskId: Int, lowResolution: Boolean): Bitmap? {
        return try {
            val resolution = TaskSnapshotManager.convertRetrieveFlag(lowResolution)
            val snapshot = TaskSnapshotManager.getInstance().getTaskSnapshot(taskId, resolution)
                ?: return null
            val bitmap = snapshot.wrapToBitmap()?.copy(Bitmap.Config.ARGB_8888, false)
            snapshot.closeBuffer()
            bitmap
        } catch (e: Exception) {
            Log.w(TAG, "getTaskSnapshotBitmap failed for $taskId", e)
            null
        }
    }

    fun bringViewToFront(wm: WindowManager?, view: View?) {
        if (wm == null || view == null) return
        try {
            val lp = view.layoutParams as? WindowManager.LayoutParams ?: return
            // Re-add with same params to raise z-order when bringViewToFront is unavailable.
            wm.updateViewLayout(view, lp)
        } catch (_: Exception) {
        }
    }

    fun launchDesktopApp(
        context: Context,
        packageName: String,
        className: String,
        displayId: Int = Display.DEFAULT_DISPLAY,
    ) {
        try {
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName(packageName, className))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val options = ActivityOptions.makeBasic()
            options.launchDisplayId = displayId
            options.setLaunchWindowingMode(WindowConfiguration.WINDOWING_MODE_FREEFORM)
            context.startActivity(intent, options.toBundle())
        } catch (e: Exception) {
            Log.e(TAG, "launchDesktopApp failed $packageName/$className", e)
            try {
                val launch = context.packageManager.getLaunchIntentForPackage(packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                }
            } catch (e2: Exception) {
                Log.e(TAG, "fallback launch failed", e2)
            }
        }
    }
}
