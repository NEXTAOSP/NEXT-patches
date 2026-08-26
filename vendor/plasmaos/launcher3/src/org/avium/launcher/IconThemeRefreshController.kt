/*
 * SPDX-FileCopyrightText: 2026 PlasmaOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.avium.launcher

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.android.launcher3.Launcher
import com.android.launcher3.graphics.ThemeManager.WallpaperIconRefreshListener
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import java.lang.ref.WeakReference

/** Shows a blocking spinner while launcher rebuilds themed icons after wallpaper changes. */
object IconThemeRefreshController : WallpaperIconRefreshListener {

    private const val TAG = "PlasmaOS-IconTheme"

    private var launcherRef = WeakReference<Launcher?>(null)
    private var overlay: View? = null

    @Volatile
    private var refreshActive = false

    @Volatile
    var refreshCount: Int = 0
        private set

    @Volatile
    var lastRefreshStartedMs: Long = 0L
        private set

    @Volatile
    var lastRefreshFinishedMs: Long = 0L
        private set

    @Volatile
    var lastFinishReason: String = "none"
        private set

    fun attach(launcher: Launcher) {
        launcherRef = WeakReference(launcher)
        ThemeManagerBridge.addListener(launcher, this)
    }

    fun detach(launcher: Launcher) {
        ThemeManagerBridge.removeListener(launcher, this)
        MAIN_EXECUTOR.execute { hideOverlay() }
        if (launcherRef.get() === launcher) {
            launcherRef = WeakReference(null)
        }
    }

    override fun onWallpaperIconRefreshStarted() {
        refreshActive = true
        refreshCount++
        lastRefreshStartedMs = System.currentTimeMillis()
        android.util.Log.i(
            TAG,
            "refresh started #$refreshCount (overlay=${launcherRef.get() != null})",
        )
        MAIN_EXECUTOR.execute { showOverlay() }
    }

    fun onWorkspaceLoadFinished() {
        if (!refreshActive) return
        refreshActive = false
        lastRefreshFinishedMs = System.currentTimeMillis()
        lastFinishReason = "workspace-bound"
        val elapsed = lastRefreshFinishedMs - lastRefreshStartedMs
        android.util.Log.i(TAG, "refresh finished in ${elapsed}ms (count=$refreshCount)")
        MAIN_EXECUTOR.execute { hideOverlay() }
    }

    /** Debug: show the refresh overlay without triggering a model reload. */
    fun previewOverlay(durationMs: Long = 3000) {
        MAIN_EXECUTOR.execute {
            showOverlay()
            MAIN_EXECUTOR.handler.postDelayed(
                {
                    refreshActive = false
                    hideOverlay()
                    lastFinishReason = "preview-timeout"
                    lastRefreshFinishedMs = System.currentTimeMillis()
                },
                durationMs,
            )
        }
    }

    fun debugStatsLine(): String {
        val started = if (lastRefreshStartedMs == 0L) "never" else formatTime(lastRefreshStartedMs)
        val finished =
            if (lastRefreshFinishedMs == 0L) "never" else formatTime(lastRefreshFinishedMs)
        return "刷新次数 $refreshCount | 开始 $started | 结束 $finished | ${lastFinishReason}"
    }

    fun debugDump(): String =
        buildString {
            appendLine("refresh count: $refreshCount")
            appendLine("last started: ${formatTime(lastRefreshStartedMs)}")
            appendLine("last finished: ${formatTime(lastRefreshFinishedMs)}")
            appendLine("last finish reason: $lastFinishReason")
            appendLine("refresh active: $refreshActive")
            appendLine("overlay visible: ${overlay != null}")
            appendLine("launcher attached: ${launcherRef.get() != null}")
        }

    private fun formatTime(ms: Long): String =
        if (ms == 0L) {
            "-"
        } else {
            java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.getDefault()).format(
                java.util.Date(ms)
            )
        }

    private fun showOverlay() {
        val launcher = launcherRef.get() ?: return
        if (overlay != null) return
        val dragLayer = launcher.dragLayer ?: return
        val density = launcher.resources.displayMetrics.density

        val container =
            FrameLayout(launcher).apply {
                setBackgroundColor(0x99000000.toInt())
                isClickable = true
                isFocusable = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                contentDescription = "正在刷新图标取色中"
            }
        val content =
            LinearLayout(launcher).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
        content.addView(
            ProgressBar(launcher).apply { isIndeterminate = true },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        content.addView(
            TextView(launcher).apply {
                text = "正在刷新图标取色中"
                setTextColor(Color.WHITE)
                textSize = 16f
                setPadding(0, (16 * density).toInt(), 0, 0)
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        container.addView(
            content,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        overlay = container
        dragLayer.addView(
            container,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }

    private fun hideOverlay() {
        overlay?.let { view -> (view.parent as? ViewGroup)?.removeView(view) }
        overlay = null
    }

    private object ThemeManagerBridge {
        fun addListener(launcher: Launcher, listener: WallpaperIconRefreshListener) {
            com.android.launcher3.graphics.ThemeManager.INSTANCE
                .get(launcher)
                .addWallpaperRefreshListener(listener)
        }

        fun removeListener(launcher: Launcher, listener: WallpaperIconRefreshListener) {
            com.android.launcher3.graphics.ThemeManager.INSTANCE
                .get(launcher)
                .removeWallpaperRefreshListener(listener)
        }
    }
}
