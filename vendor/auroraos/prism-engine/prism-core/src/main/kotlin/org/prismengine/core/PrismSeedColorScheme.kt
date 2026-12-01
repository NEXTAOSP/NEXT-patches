// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin Material 3 tonal [ColorScheme] generator from a seed [Color], with zero external
 * binary AAR dependencies so AOSP Soong builds never break on Kotlin metadata version skew.
 */
@Composable
internal fun rememberPrismSeedColorScheme(
    seedColor: Color,
    isDark: Boolean,
    isAmoled: Boolean = false,
): ColorScheme = remember(seedColor, isDark, isAmoled) {
    buildPrismSeedColorScheme(seedColor, isDark, isAmoled)
}

internal fun buildPrismSeedColorScheme(
    seedColor: Color,
    isDark: Boolean,
    isAmoled: Boolean,
): ColorScheme {
    val hsl = rgbToHsl(seedColor.toArgb())
    val hue = hsl[0]
    val sat = hsl[1].coerceIn(0.25f, 0.90f)
    val neutralSat = (sat * 0.14f).coerceIn(0.03f, 0.12f)
    val secondarySat = (sat * 0.42f).coerceIn(0.12f, 0.45f)
    val tertiaryHue = (hue + 60f) % 360f

    fun tone(h: Float, s: Float, l: Float): Color = hslToColor(h, s, l)
    fun onColor(bg: Color): Color = if (bg.luminance() > 0.42f) Color(0xFF111318) else Color.White

    return if (isDark) {
        val primary = tone(hue, sat, 0.78f)
        val primaryContainer = tone(hue, (sat * 0.85f).coerceAtMost(0.85f), 0.28f)
        val secondary = tone(hue, secondarySat, 0.76f)
        val secondaryContainer = tone(hue, secondarySat, 0.28f)
        val tertiary = tone(tertiaryHue, secondarySat, 0.78f)
        val tertiaryContainer = tone(tertiaryHue, secondarySat, 0.30f)
        val background = if (isAmoled) Color.Black else tone(hue, neutralSat, 0.08f)
        val surface = if (isAmoled) Color.Black else tone(hue, neutralSat, 0.08f)
        val surfaceVariant = tone(hue, (neutralSat * 1.4f).coerceAtMost(0.18f), 0.22f)
        val surfaceContainerLowest = if (isAmoled) Color.Black else tone(hue, neutralSat, 0.05f)
        val surfaceContainerLow = if (isAmoled) tone(hue, neutralSat, 0.06f) else tone(hue, neutralSat, 0.10f)
        val surfaceContainer = tone(hue, neutralSat, 0.12f)
        val surfaceContainerHigh = tone(hue, neutralSat, 0.16f)
        val surfaceContainerHighest = tone(hue, neutralSat, 0.20f)
        val surfaceBright = tone(hue, neutralSat, 0.24f)
        val onSurface = tone(hue, neutralSat, 0.91f)
        val onSurfaceVariant = tone(hue, neutralSat, 0.76f)
        val outline = tone(hue, neutralSat, 0.56f)
        val outlineVariant = tone(hue, neutralSat, 0.28f)

        darkColorScheme(
            primary = primary,
            onPrimary = onColor(primary),
            primaryContainer = primaryContainer,
            onPrimaryContainer = tone(hue, sat, 0.92f),
            secondary = secondary,
            onSecondary = onColor(secondary),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = tone(hue, secondarySat, 0.90f),
            tertiary = tertiary,
            onTertiary = onColor(tertiary),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = tone(tertiaryHue, secondarySat, 0.90f),
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceBright = surfaceBright,
            surfaceDim = surfaceContainerLowest,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            outline = outline,
            outlineVariant = outlineVariant,
            inverseSurface = onSurface,
            inverseOnSurface = tone(hue, neutralSat, 0.18f),
            inversePrimary = tone(hue, sat, 0.42f),
        )
    } else {
        val primary = tone(hue, sat, 0.40f)
        val primaryContainer = tone(hue, (sat * 0.85f).coerceAtMost(0.85f), 0.88f)
        val secondary = tone(hue, secondarySat, 0.42f)
        val secondaryContainer = tone(hue, secondarySat, 0.88f)
        val tertiary = tone(tertiaryHue, secondarySat, 0.42f)
        val tertiaryContainer = tone(tertiaryHue, secondarySat, 0.88f)
        val background = tone(hue, neutralSat, 0.98f)
        val surface = tone(hue, neutralSat, 0.98f)
        val surfaceVariant = tone(hue, (neutralSat * 1.4f).coerceAtMost(0.18f), 0.90f)
        val surfaceContainerLowest = Color.White
        val surfaceContainerLow = tone(hue, neutralSat, 0.96f)
        val surfaceContainer = tone(hue, neutralSat, 0.94f)
        val surfaceContainerHigh = tone(hue, neutralSat, 0.91f)
        val surfaceContainerHighest = tone(hue, neutralSat, 0.88f)
        val surfaceBright = lerp(surface, Color.White, 0.5f)
        val onSurface = tone(hue, neutralSat, 0.11f)
        val onSurfaceVariant = tone(hue, neutralSat, 0.30f)
        val outline = tone(hue, neutralSat, 0.46f)
        val outlineVariant = tone(hue, neutralSat, 0.78f)

        lightColorScheme(
            primary = primary,
            onPrimary = onColor(primary),
            primaryContainer = primaryContainer,
            onPrimaryContainer = tone(hue, sat, 0.16f),
            secondary = secondary,
            onSecondary = onColor(secondary),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = tone(hue, secondarySat, 0.18f),
            tertiary = tertiary,
            onTertiary = onColor(tertiary),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = tone(tertiaryHue, secondarySat, 0.18f),
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceBright = surfaceBright,
            surfaceDim = surfaceContainerHighest,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            outline = outline,
            outlineVariant = outlineVariant,
            inverseSurface = tone(hue, neutralSat, 0.19f),
            inverseOnSurface = tone(hue, neutralSat, 0.94f),
            inversePrimary = tone(hue, sat, 0.78f),
        )
    }
}

private fun rgbToHsl(argb: Int): FloatArray {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val cMax = max(r, max(g, b))
    val cMin = min(r, min(g, b))
    val delta = cMax - cMin
    val l = (cMax + cMin) / 2f
    val s = if (delta == 0f) 0f else delta / (1f - kotlin.math.abs(2f * l - 1f))
    val h = when {
        delta == 0f -> 0f
        cMax == r -> 60f * (((g - b) / delta) % 6f)
        cMax == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return floatArrayOf(h, s, l)
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f,
    )
}
