/*
 * Copyright (C) 2026 AuroraAOSP / Prism Engine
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

package com.aurora.prism.guest.onestep

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.SurfaceControlViewHost
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.aurora.prism.windowing.IPrismWindowingGuestService
import com.aurora.prism.windowing.IPrismWindowingHost
import com.aurora.prism.windowing.IPrismWindowingHostCallback
import com.aurora.prism.windowing.PrismDropPayload

/**
 * Clean-room Apache-2.0 Smartisan OneStep 4.0 Guest Workspace Service.
 */
class OneStepGuestService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var viewHost: SurfaceControlViewHost? = null
    private var hostBridge: IPrismWindowingHost? = null
    private var layoutEngine: OneStepLayoutEngine? = null

    private var activeTopTab: Int = TAB_APPS
    private var isRecordingVoice: Boolean = false
    private var isSettingsPanelVisible: Boolean = false

    private var rootChrome: FrameLayout? = null
    private var topBarContent: LinearLayout? = null
    private var settingsOverlay: LinearLayout? = null

    private val binder = object : IPrismWindowingGuestService.Stub() {
        override fun attachWorkspaceChrome(
            hostToken: IBinder,
            displayId: Int,
            width: Int,
            height: Int,
            host: IPrismWindowingHost,
            callback: IPrismWindowingHostCallback
        ): SurfaceControlViewHost.SurfacePackage? {
            hostBridge = host
            val density = resources.displayMetrics.density
            val engine = OneStepLayoutEngine(width, height, density).also { layoutEngine = it }
            restorePreferences(host, engine)

            var surfacePkg: SurfaceControlViewHost.SurfacePackage? = null
            val latch = java.util.concurrent.CountDownLatch(1)
            mainHandler.post {
                val dm = getSystemService(DisplayManager::class.java)
                val display = dm.getDisplay(displayId) ?: dm.displays.first()
                val scvh = SurfaceControlViewHost(this@OneStepGuestService, display, hostToken)
                val chrome = buildWorkspaceChrome(engine, host)
                rootChrome = chrome
                scvh.setView(chrome, width, height)
                viewHost = scvh
                surfacePkg = scvh.surfacePackage
                latch.countDown()
            }
            latch.await()
            return surfacePkg
        }

        override fun resizeWorkspaceChrome(width: Int, height: Int) {
            mainHandler.post {
                viewHost?.relayout(width, height)
                layoutEngine?.let { engine ->
                    engine.updateScreenSize(width, height)
                    hostBridge?.let { engine.applyAllLayouts(it) }
                }
            }
        }

        override fun onWorkspaceEntered(fromRightCorner: Boolean) {
            mainHandler.post {
                val host = hostBridge ?: return@post
                val engine = layoutEngine ?: return@post
                engine.updateConfig(engine.config.copy(sidebarOnRight = fromRightCorner))
                engine.ensureSlotsAllocated(host)
                refreshTopBar(host, engine)
            }
        }

        override fun onWorkspaceExited() {
            mainHandler.post {
                isSettingsPanelVisible = false
                settingsOverlay?.visibility = View.GONE
            }
        }

        override fun detachWorkspaceChrome() {
            mainHandler.post {
                viewHost?.release()
                viewHost = null
                rootChrome = null
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun restorePreferences(host: IPrismWindowingHost, engine: OneStepLayoutEngine) {
        val sideCount = host.getThemeSetting("onestep.side_count", "4").toIntOrNull() ?: 4
        val topH = host.getThemeSetting("onestep.top_bar_height_dp", "72").toIntOrNull() ?: 72
        val mainFrac = host.getThemeSetting("onestep.main_fraction", "0.78").toFloatOrNull() ?: 0.78f
        val blurDp = host.getThemeSetting("onestep.bg_blur_dp", "24").toFloatOrNull() ?: 24f
        val syncWall = host.getThemeSetting("onestep.sync_wallpaper", "true").toBoolean()
        val bgHex = host.getThemeSetting("onestep.bg_color", "#B8121316")

        engine.updateConfig(
            engine.config.copy(
                sideSlotCount = sideCount,
                topBarHeightDp = topH,
                mainWidthFraction = mainFrac
            )
        )
        host.setWorkspaceBackground(bgHex, syncWall, blurDp)
    }

    private fun buildWorkspaceChrome(
        engine: OneStepLayoutEngine,
        host: IPrismWindowingHost
    ): FrameLayout {
        val root = FrameLayout(this)
        val geom = engine.computeGeometry()

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D91E2025"))
                cornerRadius = geom.cornerRadiusPx
            }
            setPadding(16, 8, 16, 8)
        }

        val tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listOf(
            TAB_APPS to "应用",
            TAB_MEDIA to "媒体",
            TAB_NAV to "导航",
            TAB_TOOLS to "录音/剪贴"
        ).forEach { (tabId, title) ->
            tabsRow.addView(makeChipButton(title) {
                activeTopTab = tabId
                refreshTopBar(host, engine)
            })
        }

        val contentScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val contentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBarContent = contentRow
        contentScroll.addView(contentRow)

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actionsRow.addView(makeChipButton("桌面") {
            engine.mainSlotId?.let { host.showEmbeddedHomeInSlot(it) }
        })
        actionsRow.addView(makeChipButton("设置") {
            isSettingsPanelVisible = !isSettingsPanelVisible
            settingsOverlay?.visibility = if (isSettingsPanelVisible) View.VISIBLE else View.GONE
        })
        actionsRow.addView(makeChipButton("退出") { host.exitWorkspaceMode() })

        topBar.addView(tabsRow)
        topBar.addView(contentScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        topBar.addView(actionsRow)

        root.addView(
            topBar,
            FrameLayout.LayoutParams(geom.topBarRect.width(), geom.topBarRect.height()).apply {
                leftMargin = geom.topBarRect.left
                topMargin = geom.topBarRect.top
            }
        )

        val settingsPanel = buildSettingsPanel(engine, host).apply { visibility = View.GONE }
        settingsOverlay = settingsPanel
        root.addView(
            settingsPanel,
            FrameLayout.LayoutParams(geom.mainRect.width(), geom.mainRect.height()).apply {
                leftMargin = geom.mainRect.left
                topMargin = geom.mainRect.top
            }
        )

        refreshTopBar(host, engine)
        return root
    }

    private fun refreshTopBar(host: IPrismWindowingHost, engine: OneStepLayoutEngine) {
        val row = topBarContent ?: return
        row.removeAllViews()
        when (activeTopTab) {
            TAB_APPS -> {
                DEFAULT_QUICK_APPS.forEach { (label, pkg) ->
                    row.addView(makeChipButton(label) { engine.openAppSmart(host, pkg) })
                }
            }
            TAB_MEDIA -> {
                val media = host.mediaState
                row.addView(TextView(this).apply {
                    text = if (media.hasActiveSession) "${media.title} · ${media.artist}" else "暂无正在播放的媒体"
                    setTextColor(Color.WHITE)
                    setPadding(12, 0, 16, 0)
                })
                row.addView(makeChipButton("上一首") { host.sendMediaAction("previous") })
                row.addView(makeChipButton(if (media.isPlaying) "暂停" else "播放") {
                    host.sendMediaAction("play_pause")
                    refreshTopBar(host, engine)
                })
                row.addView(makeChipButton("下一首") { host.sendMediaAction("next") })
            }
            TAB_NAV -> {
                val nav = host.navigationState
                row.addView(TextView(this).apply {
                    text = if (nav.isActive) "🧭 ${nav.instruction} (${nav.distanceText}) · ETA ${nav.etaText}"
                    else "🧭 未检测到高德/地图进行中导航"
                    setTextColor(Color.parseColor("#E0F2FE"))
                    setPadding(12, 0, 16, 0)
                })
            }
            TAB_TOOLS -> {
                row.addView(makeChipButton(if (isRecordingVoice) "⏹ 停止录音" else "🎙 快捷录音") {
                    isRecordingVoice = !isRecordingVoice
                    refreshTopBar(host, engine)
                })
                host.getRecentClipboardItems(4).forEach { clip ->
                    val preview = if (clip.length > 12) clip.take(12) + "…" else clip
                    row.addView(makeChipButton("📋 $preview") {
                        val targetSlot = engine.mainSlotId ?: return@makeChipButton
                        host.dispatchCrossAppShare(
                            targetSlot,
                            PrismDropPayload("text/plain", clip, "", "clipboard_bar")
                        )
                    })
                }
            }
        }
    }

    private fun buildSettingsPanel(engine: OneStepLayoutEngine, host: IPrismWindowingHost): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 36, 36, 36)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F21C1E24"))
                cornerRadius = 32f
            }
            addView(TextView(context).apply {
                text = "一步 OneStep 4.0 设置（Clean-Room）"
                textSize = 20f
                setTextColor(Color.WHITE)
            })
            val countRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            (3..6).forEach { count ->
                countRow.addView(makeChipButton("侧屏 ${count} 窗") {
                    engine.updateConfig(engine.config.copy(sideSlotCount = count))
                    host.putThemeSetting("onestep.side_count", count.toString())
                    engine.ensureSlotsAllocated(host)
                })
            }
            addView(countRow)
        }
    }

    private fun makeChipButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 12f
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#33FFFFFF"))
                cornerRadius = 24f
            }
            setPadding(20, 8, 20, 8)
            setOnClickListener { onClick() }
        }
    }

    companion object {
        private const val TAB_APPS = 0
        private const val TAB_MEDIA = 1
        private const val TAB_NAV = 2
        private const val TAB_TOOLS = 3

        private val DEFAULT_QUICK_APPS = listOf(
            "微信" to "com.tencent.mm",
            "浏览器" to "com.android.chrome",
            "便签" to "com.aurora.notes",
            "相册" to "com.google.android.apps.photos",
            "文件" to "com.android.documentsui",
            "设置" to "com.android.settings"
        )
    }
}
