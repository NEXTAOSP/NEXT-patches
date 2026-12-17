// SPDX-License-Identifier: Apache-2.0
package com.aurora.prism.guest.smartisan

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.MotionEvent
import android.view.SurfaceControlViewHost
import android.view.View
import com.aurora.prism.launcher.host.IPrismGuestSurfaceService
import com.aurora.prism.launcher.host.IPrismHostCallback
import com.aurora.prism.launcher.host.IPrismLauncherHost
import com.aurora.prism.launcher.host.PrismAppInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.math.abs

class SmartisanGuestSurfaceService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val bgExecutor = Executors.newSingleThreadExecutor()
    private var surfaceHost: SurfaceControlViewHost? = null
    private var desktopView: SmartisanGuestDesktopView? = null
    private var hostBridge: IPrismLauncherHost? = null

    private val hostCallback = object : IPrismHostCallback.Stub() {
        override fun onAppsChanged() = reloadAppsAsync()
        override fun onBadgeChanged(packageName: String?, userId: Int, count: Int) {
            if (packageName == null) return
            mainHandler.post { desktopView?.updateBadge(packageName, userId, count) }
        }
        override fun onThemeConfigChanged(isNightMode: Boolean, accentColor: Int) {
            mainHandler.post { desktopView?.invalidate() }
        }
    }

    private val binder = object : IPrismGuestSurfaceService.Stub() {
        override fun attachSurface(
            hostToken: IBinder,
            displayId: Int,
            width: Int,
            height: Int,
            bridge: IPrismLauncherHost,
        ): SurfaceControlViewHost.SurfacePackage {
            hostBridge = bridge
            bridge.registerCallback(hostCallback)
            bridge.setSystemBarsAppearance(false, false)

            val dm = getSystemService(DisplayManager::class.java)
            val display = dm.getDisplay(displayId) ?: dm.displays.first()
            var pkg: SurfaceControlViewHost.SurfacePackage? = null
            val latch = CountDownLatch(1)

            mainHandler.post {
                val scvh = SurfaceControlViewHost(this@SmartisanGuestSurfaceService, display, hostToken)
                val view = SmartisanGuestDesktopView(this@SmartisanGuestSurfaceService, bridge)
                scvh.setView(view, width, height)
                surfaceHost = scvh
                desktopView = view
                pkg = scvh.surfacePackage
                latch.countDown()
            }
            latch.await()
            reloadAppsAsync()
            return requireNotNull(pkg)
        }

        override fun resizeSurface(width: Int, height: Int) {
            mainHandler.post {
                surfaceHost?.relayout(width, height)
                desktopView?.onViewportResized(width, height)
            }
        }

        override fun onLifecycleEvent(event: Int) {
            if (event == LIFECYCLE_HOME_KEY) {
                mainHandler.post { desktopView?.jumpToHomePage() }
            }
        }

        override fun onSystemTransition(targetState: Int, progress: Float) {
            mainHandler.post { desktopView?.onQuickstepTransition(targetState, progress) }
        }

        override fun detachSurface() {
            try { hostBridge?.unregisterCallback(hostCallback) } catch (_: Throwable) {}
            hostBridge = null
            mainHandler.post {
                surfaceHost?.release()
                surfaceHost = null
                desktopView = null
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        bgExecutor.shutdownNow()
        surfaceHost?.release()
        super.onDestroy()
    }

    private fun reloadAppsAsync() {
        val bridge = hostBridge ?: return
        bgExecutor.execute {
            try {
                val apps = bridge.getInstalledApps() ?: emptyList()
                val icons = HashMap<String, Bitmap>()
                for (app in apps.take(40)) {
                    val pfd = bridge.openAppIcon(app.packageName, app.className, app.userId, 128) ?: continue
                    ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                        BitmapFactory.decodeStream(input)?.let { bmp ->
                            icons["${app.packageName}/${app.className}#${app.userId}"] = bmp
                        }
                    }
                }
                val savedGrid = bridge.readState("grid_preset") ?: "12_grid"
                val boundWidgetId = bridge.readState("minus_one_widget_id")?.toIntOrNull() ?: -1
                mainHandler.post {
                    desktopView?.setData(apps, icons, savedGrid == "20_grid", boundWidgetId)
                }
            } catch (_: Throwable) {}
        }
    }
}

private class SmartisanGuestDesktopView(
    context: Context,
    private val hostBridge: IPrismLauncherHost,
) : View(context) {
    private var apps: List<PrismAppInfo> = emptyList()
    private var icons: Map<String, Bitmap> = emptyMap()
    private var cols = 3
    private var rows = 4
    private var currentPage = 0
    private var scrollOffsetPx = 0f
    private var overviewMode = false
    private var minusOneWidgetId = -1
    private var downX = 0f
    private var lastDockTapMs = 0L

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x38FFFFFF }
    private val grooveDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x38000000; strokeWidth = 2f }
    private val grooveLight = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x26FFFFFF; strokeWidth = 2f }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = 34f
        setShadowLayer(4f, 0f, 2f, 0x59000000)
    }
    private val badgeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD93829.toInt() }
    private val badgeRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 4f }

    fun setData(list: List<PrismAppInfo>, iconMap: Map<String, Bitmap>, twentyGrid: Boolean, widgetId: Int) {
        apps = list; icons = iconMap; cols = if (twentyGrid) 4 else 3; rows = if (twentyGrid) 5 else 4
        minusOneWidgetId = widgetId; syncMinusOneWidgetPlacement(); invalidate()
    }
    fun updateBadge(pkg: String, userId: Int, count: Int) {
        apps = apps.map { if (it.packageName == pkg && it.userId == userId) it.copy(badgeCount = count) else it }; invalidate()
    }
    fun onViewportResized(w: Int, h: Int) {
        syncMinusOneWidgetPlacement(); hostBridge.updateWidgetViewport(currentPage, scrollOffsetPx, w.toFloat())
    }
    fun jumpToHomePage() {
        overviewMode = false; currentPage = 0; scrollOffsetPx = 0f
        hostBridge.setWallpaperBlur(0f); hostBridge.updateWidgetViewport(0, 0f, width.toFloat()); invalidate()
    }
    fun onQuickstepTransition(targetState: Int, progress: Float) {
        val scale = if (targetState == IPrismGuestSurfaceService.STATE_NORMAL) 1f else (1f - 0.08f * progress)
        scaleX = scale; scaleY = scale
    }
    private fun syncMinusOneWidgetPlacement() {
        if (minusOneWidgetId <= 0 || width <= 0 || height <= 0) return
        val margin = (width * 0.06f).toInt()
        hostBridge.placeWidgetOverlay(minusOneWidgetId, -1, Rect(margin, (height * 0.24f).toInt(), width - margin, (height * 0.56f).toInt()), 1f)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (currentPage == -1) {
            bgPaint.shader = null; bgPaint.color = 0x8814161A.toInt(); canvas.drawRect(0f, 0f, w, h, bgPaint)
            val searchRect = RectF(w * 0.06f, h * 0.14f, w * 0.94f, h * 0.195f)
            canvas.drawRoundRect(searchRect, 36f, 36f, cardPaint)
            canvas.drawText("搜索应用 / 快捷桌面（原生小部件代理区）", w * 0.5f, searchRect.centerY() + 12f, textPaint)
            return
        }
        bgPaint.shader = LinearGradient(0f, 0f, 0f, h, 0xFF4B91D6.toInt(), 0xFF3D82C9.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        if (overviewMode) {
            val pad = w * 0.06f; val pw = (w - pad * 3) / 2f; val ph = (h - pad * 4) / 2f
            for (p in 0 until 4) {
                val gx = pad + (p % 2) * (pw + pad); val gy = pad * 1.5f + (p / 2) * (ph + pad)
                canvas.drawRoundRect(RectF(gx, gy, gx + pw, gy + ph), 24f, 24f, cardPaint)
                canvas.drawText("板块 ${p + 1}", gx + pw * 0.5f, gy + ph * 0.5f, textPaint)
            }
            return
        }
        val dockH = h * 0.14f; val wsH = h - dockH; val cw = w / cols; val ch = wsH / rows
        for (c in 1 until cols) { val x = c * cw; canvas.drawLine(x, 0f, x, wsH, grooveDark); canvas.drawLine(x + 2f, 0f, x + 2f, wsH, grooveLight) }
        for (r in 1 until rows) { val y = r * ch; canvas.drawLine(0f, y, w, y, grooveDark); canvas.drawLine(0f, y + 2f, w, y + 2f, grooveLight) }
        canvas.drawLine(0f, wsH, w, wsH, grooveDark); canvas.drawLine(0f, wsH + 2f, w, wsH + 2f, grooveLight)
        val perPage = cols * rows; val startIdx = currentPage * perPage; val iconSz = minOf(cw, ch) * 0.42f
        for (i in 0 until perPage) {
            val appIdx = startIdx + i; if (appIdx !in apps.indices) break
            val app = apps[appIdx]; val cx = (i % cols + 0.5f) * cw; val cy = (i / cols + 0.43f) * ch
            icons["${app.packageName}/${app.className}#${app.userId}"]?.let { bmp ->
                canvas.drawBitmap(bmp, null, Rect((cx - iconSz / 2).toInt(), (cy - iconSz / 2).toInt(), (cx + iconSz / 2).toInt(), (cy + iconSz / 2).toInt()), null)
            }
            canvas.drawText(app.label.take(6), cx, cy + iconSz * 0.5f + 42f, textPaint)
            if (app.badgeCount > 0) {
                canvas.drawCircle(cx + iconSz * 0.42f, cy - iconSz * 0.40f, 22f, badgeFill)
                canvas.drawCircle(cx + iconSz * 0.42f, cy - iconSz * 0.40f, 22f, badgeRing)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> { downX = event.x; return true }
            MotionEvent.ACTION_MOVE -> {
                scrollOffsetPx = downX - event.x
                hostBridge.updateWidgetViewport(currentPage, scrollOffsetPx, width.toFloat())
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                if (abs(dx) > width * 0.22f && !overviewMode) {
                    val maxPage = maxOf(0, (apps.size - 1) / (cols * rows))
                    currentPage = if (dx > 0) (currentPage - 1).coerceAtLeast(-1) else (currentPage + 1).coerceAtMost(maxPage)
                    scrollOffsetPx = 0f
                    hostBridge.setWallpaperBlur(if (currentPage == -1) 32f else 0f)
                    hostBridge.setWallpaperOffset(((currentPage + 1).toFloat() / (maxPage + 2)).coerceIn(0f, 1f), 0.25f)
                    hostBridge.updateWidgetViewport(currentPage, 0f, width.toFloat())
                    invalidate()
                    return true
                }
                scrollOffsetPx = 0f; hostBridge.updateWidgetViewport(currentPage, 0f, width.toFloat())
                if (currentPage == -1 && event.y < height * 0.22f) { hostBridge.openSystemSearch(); return true }
                if (event.y >= height * 0.86f) {
                    val now = System.currentTimeMillis()
                    if (now - lastDockTapMs < 350L) { overviewMode = !overviewMode; invalidate() }
                    lastDockTapMs = now; return true
                }
                if (overviewMode) { overviewMode = false; currentPage = 0; invalidate(); return true }
                val wsH = height * 0.86f; val col = (event.x / (width.toFloat() / cols)).toInt().coerceIn(0, cols - 1)
                val row = (event.y / (wsH / rows)).toInt().coerceIn(0, rows - 1)
                val idx = currentPage * cols * rows + row * cols + col
                if (idx in apps.indices) {
                    val app = apps[idx]; val cw = width / cols; val ch = (wsH / rows).toInt()
                    hostBridge.launchApp(app.packageName, app.className, app.userId, Rect(col * cw, row * ch, (col + 1) * cw, (row + 1) * ch))
                }
                return true
            }
        }
        return true
    }
}
