// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.prism

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders a Prism-configured UDFPS icon or frame sequence directly onto [UdfpsIconDrawable]'s
 * canvas with support for custom images, sizing, offset, rotation, rounded masks, tint modes,
 * badge background, border stroke, and optional idle pulse animation.
 */
class PrismUdfpsRenderer(private val context: Context) {
    private var lastGeneration: Long = Long.MIN_VALUE
    private var spec: PrismSystemTheme.Udfps? = null
    private var bitmaps: List<Bitmap> = emptyList()
    private var startTimeMs: Long = 0L

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val clipPath = Path()
    private val drawRect = RectF()
    private val dstRect = RectF()
    private val srcRect = Rect()
    private val matrix = Matrix()

    fun reload(force: Boolean = false): Boolean {
        val gen = PrismSystemTheme.generation()
        if (!force && gen == lastGeneration) {
            return hasOverride()
        }
        lastGeneration = gen
        val next = PrismSystemTheme.udfps()
        if (next == null || !next.enabled) {
            clearBitmaps()
            spec = null
            return false
        }
        val density = context.resources.displayMetrics.density
        val targetPx = (next.sizeDp * density * 2f).toInt().coerceIn(96, 512)
        val decoded = buildList {
            if (next.frames.size >= 2) {
                next.frames.forEach { file -> decodeScaled(file, targetPx)?.let(this::add) }
            }
            if (isEmpty()) {
                (next.icon ?: next.frames.firstOrNull())?.let { file ->
                    decodeScaled(file, targetPx)?.let(this::add)
                }
            }
        }
        if (decoded.isEmpty()) {
            clearBitmaps()
            spec = null
            return false
        }
        clearBitmaps()
        bitmaps = decoded
        spec = next
        startTimeMs = SystemClock.uptimeMillis()
        return true
    }

    fun hasOverride(): Boolean = spec != null && bitmaps.isNotEmpty()

    fun usesRawColor(): Boolean = spec?.tintMode == "none" || spec?.tintMode == "custom"

    fun showOnAod(): Boolean = spec?.showOnAod ?: false

    fun needsAnimation(): Boolean {
        val current = spec ?: return false
        return bitmaps.size >= 2 || current.pulseEnabled
    }

    fun draw(
        canvas: Canvas,
        bounds: Rect,
        drawableAlpha: Int,
        colorFilter: ColorFilter?,
        isAod: Boolean = false,
    ): Boolean {
        val current = spec ?: return false
        if (bitmaps.isEmpty() || bounds.isEmpty) return false

        val density = context.resources.displayMetrics.density
        val now = SystemClock.uptimeMillis()
        val elapsed = (now - startTimeMs).coerceAtLeast(0L)

        val frameIndex = if (bitmaps.size >= 2) {
            val raw = (elapsed / current.frameDurationMs.toLong()).toInt()
            if (current.loopAnimation) raw % bitmaps.size else raw.coerceAtMost(bitmaps.size - 1)
        } else {
            0
        }
        val bitmap = bitmaps[frameIndex]

        val baseSizePx = (current.sizeDp * density).coerceAtLeast(1f)
        val fitScale = min(
            bounds.width().toFloat() / baseSizePx,
            bounds.height().toFloat() / baseSizePx,
        ).coerceAtMost(1.0f)
        val drawSize = baseSizePx * fitScale

        val cx = bounds.exactCenterX() + current.offsetXDp * density
        val cy = bounds.exactCenterY() + current.offsetYDp * density
        val half = drawSize / 2f
        drawRect.set(cx - half, cy - half, cx + half, cy + half)

        val specAlpha = if (isAod) current.aodAlpha else current.alpha
        val combinedAlpha = ((drawableAlpha / 255f) * specAlpha).coerceIn(0f, 1f)
        val alphaInt = (combinedAlpha * 255f).toInt().coerceIn(0, 255)
        if (alphaInt == 0) return true

        val pulseScale = if (current.pulseEnabled) {
            1f + 0.045f * sin((elapsed / 1000.0) * 2.2).toFloat()
        } else {
            1f
        }

        val radiusPx = (current.cornerRadiusDp * density).coerceAtMost(half)

        canvas.save()
        if (current.rotationDeg != 0f) {
            canvas.rotate(current.rotationDeg, cx, cy)
        }
        if (pulseScale != 1f) {
            canvas.scale(pulseScale, pulseScale, cx, cy)
        }

        // Optional badge background
        val bgColor = current.backgroundColor
        if (bgColor != null && current.backgroundAlpha > 0f) {
            bgPaint.color = bgColor
            bgPaint.alpha = (current.backgroundAlpha * combinedAlpha * 255f).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(drawRect, radiusPx, radiusPx, bgPaint)
        }

        // Optional rounded clip mask
        if (radiusPx > 0.5f) {
            clipPath.reset()
            clipPath.addRoundRect(drawRect, radiusPx, radiusPx, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clipPath)
        }

        bitmapPaint.alpha = alphaInt
        bitmapPaint.colorFilter = when (current.tintMode) {
            "none" -> null
            "custom" -> current.tintColor?.let {
                PorterDuffColorFilter(it, PorterDuff.Mode.SRC_IN)
            }
            else -> colorFilter
        }

        drawScaledBitmap(canvas, bitmap, drawRect, current.scaleType)

        if (radiusPx > 0.5f) {
            canvas.restore()
        }

        // Optional border ring
        val strokeColor = current.strokeColor
        if (strokeColor != null && current.strokeWidthDp > 0f) {
            val strokePx = current.strokeWidthDp * density
            strokePaint.color = strokeColor
            strokePaint.strokeWidth = strokePx
            strokePaint.alpha = alphaInt
            val inset = strokePx / 2f
            dstRect.set(
                drawRect.left + inset,
                drawRect.top + inset,
                drawRect.right - inset,
                drawRect.bottom - inset,
            )
            canvas.drawRoundRect(dstRect, (radiusPx - inset).coerceAtLeast(0f), (radiusPx - inset).coerceAtLeast(0f), strokePaint)
        }

        canvas.restore()
        return true
    }

    private fun drawScaledBitmap(canvas: Canvas, bitmap: Bitmap, target: RectF, scaleType: String) {
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        if (bw <= 0f || bh <= 0f) return
        when (scaleType) {
            "fill" -> {
                srcRect.set(0, 0, bitmap.width, bitmap.height)
                canvas.drawBitmap(bitmap, srcRect, target, bitmapPaint)
            }
            "centerCrop" -> {
                val scale = max(target.width() / bw, target.height() / bh)
                val dx = target.centerX() - (bw * scale) / 2f
                val dy = target.centerY() - (bh * scale) / 2f
                matrix.reset()
                matrix.setScale(scale, scale)
                matrix.postTranslate(dx, dy)
                canvas.drawBitmap(bitmap, matrix, bitmapPaint)
            }
            else -> {
                val scale = min(target.width() / bw, target.height() / bh)
                val dw = bw * scale
                val dh = bh * scale
                dstRect.set(
                    target.centerX() - dw / 2f,
                    target.centerY() - dh / 2f,
                    target.centerX() + dw / 2f,
                    target.centerY() + dh / 2f,
                )
                srcRect.set(0, 0, bitmap.width, bitmap.height)
                canvas.drawBitmap(bitmap, srcRect, dstRect, bitmapPaint)
            }
        }
    }

    private fun decodeScaled(file: File, maxDim: Int): Bitmap? {
        if (!file.isFile) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.getOrNull()
    }

    private fun clearBitmaps() {
        bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        bitmaps = emptyList()
    }

    fun destroy() {
        clearBitmaps()
        spec = null
    }
}
