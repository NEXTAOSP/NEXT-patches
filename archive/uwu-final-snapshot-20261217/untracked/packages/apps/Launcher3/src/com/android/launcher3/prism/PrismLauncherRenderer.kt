/*
 * SPDX-FileCopyrightText: 2026 AuroraAOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.prism

import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.android.launcher3.BubbleTextView
import com.android.launcher3.icons.DotRenderer

/**
 * Declarative Prism renderer hooks for Launcher3 (`CellLayout`, `BubbleTextView`, `Hotseat`, `PreviewBackground`).
 * All methods are strict no-ops (returning false where applicable) when no `system/launcher.json` is active.
 */
object PrismLauncherRenderer {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val rectF = RectF()

    @JvmStatic
    fun applyBubbleTextStyle(view: BubbleTextView) {
        val spec = PrismLauncherTheme.spec()?.takeIf { it.enabled } ?: return
        val label = spec.iconLabel
        if (!label.visible) {
            view.setTextColor(android.graphics.Color.TRANSPARENT)
            return
        }
        val isNight = (view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val color = if (isNight) label.colorDark else label.colorLight
        if (color != null && view.currentTextColor != color) {
            view.setTextColor(color)
        }
        if (label.shadowRadiusDp > 0f && label.shadowColor != null) {
            val density = view.resources.displayMetrics.density
            view.setShadowLayer(
                label.shadowRadiusDp * density,
                0f,
                label.shadowDyDp * density,
                label.shadowColor,
            )
        }
    }

    @JvmStatic
    fun drawNotificationBadge(
        canvas: Canvas,
        params: DotRenderer.DrawParams?,
        notifCount: Int,
        density: Float,
    ): Boolean {
        if (params == null || params.scale <= 0f) return false
        val spec = PrismLauncherTheme.spec()?.takeIf { it.enabled } ?: return false
        val badge = spec.badge
        if (badge.style != "numbered_circle") return false

        val radius = (badge.sizeDp * density * 0.5f) * params.scale
        val cx = params.iconBounds.right.toFloat() - radius * 0.25f
        val cy = params.iconBounds.top.toFloat() + radius * 0.25f

        fillPaint.color = badge.backgroundColor
        canvas.drawCircle(cx, cy, radius, fillPaint)

        if (badge.borderWidthDp > 0f) {
            strokePaint.color = badge.borderColor
            strokePaint.strokeWidth = badge.borderWidthDp * density
            canvas.drawCircle(cx, cy, radius, strokePaint)
        }

        if (notifCount > 0) {
            val label = if (notifCount > 99) "99+" else notifCount.toString()
            textPaint.color = badge.textColor
            textPaint.textSize = badge.textSizeSp * density * params.scale
            val fm = textPaint.fontMetrics
            val baseline = cy - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(label, cx, baseline, textPaint)
        }
        return true
    }

    @JvmStatic
    fun drawCellGrid(
        canvas: Canvas,
        view: View,
        countX: Int,
        countY: Int,
        cellWidth: Int,
        cellHeight: Int,
        gapX: Int,
        gapY: Int,
    ) {
        if (countX <= 0 || countY <= 0 || cellWidth <= 0 || cellHeight <= 0) return
        val spec = PrismLauncherTheme.spec()?.takeIf { it.enabled } ?: return
        val frame = spec.cellFrame
        if (!frame.enabled || frame.dividerWidthDp <= 0f) return

        val density = view.resources.displayMetrics.density
        val strokePx = frame.dividerWidthDp * density
        strokePaint.strokeWidth = strokePx
        strokePaint.color = frame.dividerDarkColor

        val padLeft = view.paddingLeft.toFloat()
        val padTop = view.paddingTop.toFloat()
        val totalW = countX * cellWidth + (countX - 1) * gapX
        val totalH = countY * cellHeight + (countY - 1) * gapY

        for (x in 1 until countX) {
            val lx = padLeft + x * cellWidth + (x - 0.5f) * gapX
            canvas.drawLine(lx, padTop, lx, padTop + totalH, strokePaint)
        }
        for (y in 1 until countY) {
            val ly = padTop + y * cellHeight + (y - 0.5f) * gapY
            canvas.drawLine(padLeft, ly, padLeft + totalW, ly, strokePaint)
        }
    }

    @JvmStatic
    fun drawDockSurface(canvas: Canvas, view: View) {
        val dock = PrismLauncherTheme.dock() ?: return
        if (dock.style == "stock") return
        val isNight = (view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val bg = if (isNight) dock.backgroundDark else dock.backgroundLight
        if (bg != 0) {
            fillPaint.color = bg
            canvas.drawRect(0f, 0f, view.width.toFloat(), view.height.toFloat(), fillPaint)
        }
        if (dock.topDividerWidthDp > 0f) {
            val density = view.resources.displayMetrics.density
            strokePaint.strokeWidth = dock.topDividerWidthDp * density
            strokePaint.color = dock.topDividerDarkColor
            canvas.drawLine(0f, strokePaint.strokeWidth * 0.5f, view.width.toFloat(), strokePaint.strokeWidth * 0.5f, strokePaint)
        }
    }

    @JvmStatic
    fun drawFolderPlaque(
        canvas: Canvas,
        offsetX: Int,
        offsetY: Int,
        sizePx: Int,
        density: Float,
    ): Boolean {
        if (sizePx <= 0) return false
        val spec = PrismLauncherTheme.spec()?.takeIf { it.enabled } ?: return false
        val folder = spec.folder
        if (folder.iconStyle != "shelf_plaque") return false

        val radius = folder.plaqueCornerRadiusDp * density
        rectF.set(
            offsetX.toFloat(),
            offsetY.toFloat(),
            (offsetX + sizePx).toFloat(),
            (offsetY + sizePx).toFloat(),
        )
        fillPaint.color = folder.plaqueBackgroundColor
        canvas.drawRoundRect(rectF, radius, radius, fillPaint)

        strokePaint.color = folder.plaqueBorderColor
        strokePaint.strokeWidth = density
        canvas.drawRoundRect(rectF, radius, radius, strokePaint)

        if (folder.shelfDividerWidthDp > 0f) {
            strokePaint.color = folder.shelfDividerColor
            strokePaint.strokeWidth = folder.shelfDividerWidthDp * density
            val midY = rectF.centerY()
            canvas.drawLine(rectF.left + density * 4f, midY, rectF.right - density * 4f, midY, strokePaint)
        }
        return true
    }
}
