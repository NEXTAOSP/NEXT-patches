// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import org.prismengine.core.colorutil.Cam
import org.prismengine.core.colorutil.CamUtils
import org.prismengine.core.colorutil.HctSolver
import kotlin.math.max

/**
 * Official Material 3 Expressive colour schemes for Prism.
 *
 * Prism no longer invents its own palette maths. Every colour it renders comes from one of three
 * *official* Google sources:
 *
 * 1. **Baseline** – the literal Compose Material3 Expressive token palette
 *    ([PrismMd3eBaselinePalette]); identical to `MaterialExpressiveTheme` defaults.
 * 2. **Dynamic (Monet)** – `dynamicLightColorScheme()` / `dynamicDarkColorScheme()`, i.e. the
 *    wallpaper-derived system palette Android's Monet engine publishes through
 *    `android.R.color.system_*`. This is "莫奈取色" on Android 12+.
 * 3. **Seed** – Material Color Utilities' official *tonal spot* scheme (the Material You default
 *    variant). The HCT pipeline is the same CAM16/HCT solver Compose Material3 ships, so results
 *    match Google's own tonal palettes instead of a hand-rolled HSL approximation.
 *
 * Every scheme contains all 48 `ColorScheme` roles for light and dark, including the `*Fixed` roles
 * that Material 3 Expressive added.
 */
object PrismMd3eTheme {

    /** The Compose Material 3 default seed. */
    const val BASELINE_SEED: Int = PrismMd3eBaselinePalette.SEED

    /** Returns the untouched Compose Material 3 Expressive baseline for the requested mode. */
    fun baseline(dark: Boolean): ColorScheme =
        if (dark) PrismMd3eBaselinePalette.Dark else PrismMd3eBaselinePalette.Light

    /**
     * Builds the official Material You *tonal spot* scheme for [seed].
     *
     * @param dark whether the dark role mapping should be used.
     * @param amoled replaces neutral surfaces with true black while keeping the official tonal
     *   mapping for every accent role.
     * @param exact keeps the seed byte-for-byte as `primary` (Win10-Metro style saturated accents)
     *   instead of mapping it onto tone 40 / tone 80.
     */
    fun seed(
        seed: Int,
        dark: Boolean,
        amoled: Boolean = false,
        exact: Boolean = false,
    ): ColorScheme = buildTonal(seed, dark, amoled, exact)

    /**
     * The system Monet scheme for the current wallpaper, or `null` when the platform does not
     * expose one (Android < 12). Callers should fall back to [wallpaperSeed] + [seed].
     */
    fun dynamic(context: Context, dark: Boolean): ColorScheme? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return runCatching {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }.getOrNull()
    }

    /**
     * Extracts a raw Monet source colour from the current system wallpaper.
     *
     * On Android 12+ the platform has already run the full Monet quantiser; [monetSeed] prefers that
     * palette. This method stays available for previews and for platforms without the system palette.
     */
    fun wallpaperSeed(context: Context): Int? {
        return runCatching {
            val manager = context.getSystemService(WallpaperManager::class.java) ?: return null
            manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                ?.primaryColor
                ?.toArgb()
        }.getOrNull()
    }

    /**
     * Official Monet accent source: the wallpaper accent tone the platform generated
     * (`system_accent1_500`), falling back to [wallpaperSeed] and finally to the Material baseline
     * seed. Exposed so Prism Studio can show a live Monet preview.
     */
    fun monetSeed(context: Context): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                return context.resources.getColor(android.R.color.system_accent1_500, context.theme)
            }
        }
        return wallpaperSeed(context) ?: BASELINE_SEED
    }

    /** Accent colour of the active system palette (Monet) or the raw wallpaper seed. */
    fun dynamicSeed(context: Context, dark: Boolean): Int =
        dynamic(context, dark)?.primary?.toArgb() ?: monetSeed(context)

    private fun buildTonal(
        seed: Int,
        dark: Boolean,
        amoled: Boolean,
        exact: Boolean,
    ): ColorScheme {
        val cam = Cam.fromInt(seed)
        val hue = cam.hue.toDouble()
        val seedChroma = cam.chroma.toDouble()
        // Material You default: tonal spot (primary 36, secondary 16, tertiary hue+60 @ 24,
        // neutral 6, neutral variant 8). `Exact` keeps the seed's own saturation for accents.
        val accentChroma = if (exact) max(48.0, seedChroma) else 36.0
        fun accent(tone: Double): Color = toneOf(hue, accentChroma, tone)
        fun primary(tone: Double): Color = if (exact) Color(seed) else accent(tone)
        fun secondary(tone: Double): Color = toneOf(hue, 16.0, tone)
        fun tertiary(tone: Double): Color = toneOf((hue + 60.0) % 360.0, 24.0, tone)
        fun neutral(tone: Double): Color = toneOf(hue, 6.0, tone)
        fun neutralVariant(tone: Double): Color = toneOf(hue, 8.0, tone)
        fun error(tone: Double): Color = toneOf(25.0, 84.0, tone)

        // Material pairs tone 100 with dark accents and tone 20 with light ones. For an arbitrary
        // `Exact` seed we pick the same pairing from the seed's L* tone.
        val onAccent = accent(
            if (CamUtils.lstarFromInt(seed) >= 55f) 20.0 else 100.0,
        )

        return if (dark) {
            val background = if (amoled) Color.Black else neutral(6.0)
            val surfaceDim = if (amoled) Color.Black else neutral(6.0)
            val lowest = if (amoled) Color.Black else neutral(4.0)
            val low = if (amoled) neutral(4.0) else neutral(10.0)
            val container = if (amoled) neutral(6.0) else neutral(12.0)
            val containerHigh = if (amoled) neutral(10.0) else neutral(17.0)
            val containerHighest = if (amoled) neutral(14.0) else neutral(22.0)
            val surfaceBright = if (amoled) neutral(20.0) else neutral(24.0)
            darkColorScheme(
                primary = primary(80.0),
                onPrimary = if (exact) onAccent else accent(20.0),
                primaryContainer = accent(30.0),
                onPrimaryContainer = accent(90.0),
                inversePrimary = accent(40.0),
                secondary = secondary(80.0),
                onSecondary = secondary(20.0),
                secondaryContainer = secondary(30.0),
                onSecondaryContainer = secondary(90.0),
                tertiary = tertiary(80.0),
                onTertiary = tertiary(20.0),
                tertiaryContainer = tertiary(30.0),
                onTertiaryContainer = tertiary(90.0),
                background = background,
                onBackground = neutral(90.0),
                surface = background,
                onSurface = neutral(90.0),
                surfaceVariant = neutralVariant(30.0),
                onSurfaceVariant = neutralVariant(80.0),
                surfaceTint = accent(80.0),
                inverseSurface = neutral(90.0),
                inverseOnSurface = neutral(20.0),
                error = error(80.0),
                onError = error(20.0),
                errorContainer = error(30.0),
                onErrorContainer = error(90.0),
                outline = neutralVariant(60.0),
                outlineVariant = neutralVariant(30.0),
                scrim = Color.Black,
                surfaceBright = surfaceBright,
                surfaceDim = surfaceDim,
                surfaceContainer = container,
                surfaceContainerHigh = containerHigh,
                surfaceContainerHighest = containerHighest,
                surfaceContainerLow = low,
                surfaceContainerLowest = lowest,
                primaryFixed = accent(90.0),
                primaryFixedDim = accent(80.0),
                onPrimaryFixed = accent(10.0),
                onPrimaryFixedVariant = accent(30.0),
                secondaryFixed = secondary(90.0),
                secondaryFixedDim = secondary(80.0),
                onSecondaryFixed = secondary(10.0),
                onSecondaryFixedVariant = secondary(30.0),
                tertiaryFixed = tertiary(90.0),
                tertiaryFixedDim = tertiary(80.0),
                onTertiaryFixed = tertiary(10.0),
                onTertiaryFixedVariant = tertiary(30.0),
            )
        } else {
            val background = neutral(98.0)
            lightColorScheme(
                primary = primary(40.0),
                onPrimary = if (exact) onAccent else accent(100.0),
                primaryContainer = accent(90.0),
                onPrimaryContainer = accent(30.0),
                inversePrimary = accent(80.0),
                secondary = secondary(40.0),
                onSecondary = secondary(100.0),
                secondaryContainer = secondary(90.0),
                onSecondaryContainer = secondary(30.0),
                tertiary = tertiary(40.0),
                onTertiary = tertiary(100.0),
                tertiaryContainer = tertiary(90.0),
                onTertiaryContainer = tertiary(30.0),
                background = background,
                onBackground = neutral(10.0),
                surface = background,
                onSurface = neutral(10.0),
                surfaceVariant = neutralVariant(90.0),
                onSurfaceVariant = neutralVariant(30.0),
                surfaceTint = primary(40.0),
                inverseSurface = neutral(20.0),
                inverseOnSurface = neutral(95.0),
                error = error(40.0),
                onError = error(100.0),
                errorContainer = error(90.0),
                onErrorContainer = error(30.0),
                outline = neutralVariant(50.0),
                outlineVariant = neutralVariant(80.0),
                scrim = Color.Black,
                surfaceBright = neutral(98.0),
                surfaceDim = neutral(87.0),
                surfaceContainer = neutral(94.0),
                surfaceContainerHigh = neutral(92.0),
                surfaceContainerHighest = neutral(90.0),
                surfaceContainerLow = neutral(96.0),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                primaryFixed = accent(90.0),
                primaryFixedDim = accent(80.0),
                onPrimaryFixed = accent(10.0),
                onPrimaryFixedVariant = accent(30.0),
                secondaryFixed = secondary(90.0),
                secondaryFixedDim = secondary(80.0),
                onSecondaryFixed = secondary(10.0),
                onSecondaryFixedVariant = secondary(30.0),
                tertiaryFixed = tertiary(90.0),
                tertiaryFixedDim = tertiary(80.0),
                onTertiaryFixed = tertiary(10.0),
                onTertiaryFixedVariant = tertiary(30.0),
            )
        }
    }

    private fun toneOf(hue: Double, chroma: Double, tone: Double): Color =
        Color(HctSolver.solveToInt(hue, chroma, tone))
}

/** True when the scheme's surface actually matches the requested dark/light mode. */
fun ColorScheme.matchesMode(dark: Boolean): Boolean =
    (surface.luminance() < 0.5f) == dark
