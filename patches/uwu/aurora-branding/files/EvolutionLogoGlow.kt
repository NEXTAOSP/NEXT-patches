/*
 * SPDX-FileCopyrightText: The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.evolution.updater.ui

import android.animation.ValueAnimator
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.android.settingslib.spa.debug.UiModePreviews
import com.android.settingslib.spa.framework.theme.SettingsTheme

private const val VIEWPORT_W = 1080f
private const val VIEWPORT_H = 240f
private const val BRAND_TEXT = "AuroraAOSP"

private val AURORA_EMERALD = 0xFF47FF8C.toInt()
private val AURORA_CYAN = 0xFF3DFFBD.toInt()
private val AURORA_SKY = 0xFF6BE5FF.toInt()
private val AURORA_VIOLET = 0xFF8C4DF2.toInt()

private const val SWEEP_MS = 5200L
private const val SPARKLE_MS = 3200L
private val SPARKLES = arrayOf(
    floatArrayOf(148f, 64f, 9f, 0.00f, 0.20f, 0.40f),
    floatArrayOf(936f, 62f, 10f, 0.30f, 0.50f, 0.70f),
    floatArrayOf(820f, 184f, 7f, 0.60f, 0.75f, 0.90f),
)

/**
 * AuroraAOSP glowing wordmark rendered in the Updater header and main screen.
 */
@Composable
fun EvolutionLogoGlow(
    modifier: Modifier = Modifier,
    contentDescription: String? = BRAND_TEXT,
) {
    val renderer = remember { AuroraWordmarkRenderer() }
    val ink = MaterialTheme.colorScheme.onSurface.toArgb() or 0xFF000000.toInt()

    val animate = remember { ValueAnimator.areAnimatorsEnabled() }
    var time by remember { mutableLongStateOf(0L) }
    if (animate) {
        LaunchedEffect(Unit) {
            val start = withFrameMillis { it }
            while (true) {
                withFrameMillis { time = it - start }
            }
        }
    }

    Canvas(
        modifier = modifier
            .aspectRatio(VIEWPORT_W / VIEWPORT_H)
            .semantics { contentDescription?.let { this.contentDescription = it } },
    ) {
        val t = time
        drawIntoCanvas { canvas ->
            renderer.draw(canvas.nativeCanvas, size.width, size.height, t, ink)
        }
    }
}

private class AuroraWordmarkRenderer {
    private val textPath = Path()
    private val sparklePath = Path()
    private val gradMatrix = Matrix()

    private val sweepShader = LinearGradient(
        100f, 40f, 980f, 200f,
        intArrayOf(AURORA_EMERALD, AURORA_CYAN, AURORA_SKY, AURORA_VIOLET, AURORA_EMERALD),
        floatArrayOf(0f, 0.25f, 0.52f, 0.78f, 1f),
        Shader.TileMode.REPEAT,
    )

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        shader = sweepShader
        alpha = 135
        maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL)
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = sweepShader
        alpha = 240
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        shader = sweepShader
        alpha = 255
    }

    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    init {
        val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textSize = 142f
            letterSpacing = 0.03f
        }
        val textWidth = measurePaint.measureText(BRAND_TEXT)
        val fm = measurePaint.fontMetrics
        val baseline = (VIEWPORT_H - (fm.ascent + fm.descent)) * 0.5f
        val startX = (VIEWPORT_W - textWidth) * 0.5f
        measurePaint.getTextPath(BRAND_TEXT, 0, BRAND_TEXT.length, startX, baseline, textPath)
    }

    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, timeMs: Long, ink: Int) {
        if (width <= 0f || height <= 0f) return
        val scale = minOf(width / VIEWPORT_W, height / VIEWPORT_H)
        val dx = (width - VIEWPORT_W * scale) * 0.5f
        val dy = (height - VIEWPORT_H * scale) * 0.5f

        val phase = (timeMs % SWEEP_MS).toFloat() / SWEEP_MS.toFloat()
        gradMatrix.setTranslate(phase * 880f, 0f)
        sweepShader.setLocalMatrix(gradMatrix)

        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)

        canvas.drawPath(textPath, glowPaint)
        canvas.drawPath(textPath, fillPaint)
        canvas.drawPath(textPath, strokePaint)

        val spPhase = (timeMs % SPARKLE_MS).toFloat() / SPARKLE_MS.toFloat()
        for (sp in SPARKLES) {
            val a = twinkleAlpha(spPhase, sp[3], sp[4], sp[5])
            if (a > 0.01f) {
                drawSparkle(canvas, sp[0], sp[1], sp[2], ink, (a * 210f).toInt())
            }
        }
        canvas.restore()
    }

    private fun twinkleAlpha(t: Float, start: Float, peak: Float, end: Float): Float {
        if (t < start || t > end) return 0f
        return if (t <= peak) {
            (t - start) / (peak - start)
        } else {
            (end - t) / (end - peak)
        }.coerceIn(0f, 1f)
    }

    private fun drawSparkle(
        canvas: android.graphics.Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        ink: Int,
        alpha: Int,
    ) {
        val inner = r * 0.24f
        sparklePath.reset()
        sparklePath.moveTo(cx, cy - r)
        sparklePath.lineTo(cx + inner, cy - inner)
        sparklePath.lineTo(cx + r, cy)
        sparklePath.lineTo(cx + inner, cy + inner)
        sparklePath.lineTo(cx, cy + r)
        sparklePath.lineTo(cx - inner, cy + inner)
        sparklePath.lineTo(cx - r, cy)
        sparklePath.lineTo(cx - inner, cy - inner)
        sparklePath.close()
        sparklePaint.color = ink
        sparklePaint.alpha = alpha
        canvas.drawPath(sparklePath, sparklePaint)
    }
}

@UiModePreviews
@Composable
private fun EvolutionLogoGlowPreview() {
    SettingsTheme {
        EvolutionLogoGlow()
    }
}
