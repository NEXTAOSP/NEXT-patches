// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.runtime.Immutable

@Immutable
data class PrismAppearance(
    val seed: Int = 0xff4059a9.toInt(),
    val palette: PaletteMode = PaletteMode.Dynamic,
    val roles: PrismColorRoles = PrismColorRoles(),
    val darkRoles: PrismColorRoles = PrismColorRoles(),
    val corner: Float = 24f,
    val gap: Float = 8f,
    val outerPadding: Float = 16f,
    val pivotTitleSize: Float = 48f,
    val headingWeight: Int = 600,
    val tileTrackHeight: Float = 64f,
    val tilePressedCorner: Float = corner,
    val label: String = "",
    val showSectionHeading: Boolean = true,
    val text: PrismTextPipeline = PrismTextPipeline(),
    val font: String = "",
    val displayFont: String = "",
    /**
     * Optional icon font (same spec as [font]: `""`, a generic family, or
     * `resources/<sha256>.ttf`). When set, icon tokens listed in [iconMap] are rendered as
     * codepoints from this font instead of raw text glyphs, so a theme can ship a complete
     * Material Symbols / custom icon library inside the `.prism` archive.
     */
    val iconFont: String = "",
    /**
     * Theme icon vocabulary: maps the host's icon token (glyph or semantic name) to a Unicode
     * codepoint in [iconFont]. Unmapped tokens keep the historical text-glyph rendering.
     */
    val iconMap: Map<String, Int> = emptyMap(),
)

/**
 * How Prism picks its colour palette.
 *
 * - [Baseline]  – the untouched Compose Material 3 Expressive token palette (official default).
 * - [Dynamic]   – the system Monet palette extracted from the current wallpaper (Android 12+),
 *                 falling back to a wallpaper-derived tonal-spot seed.
 * - [Seed]      – official Material Color Utilities tonal-spot scheme from the pack's seed colour.
 * - [Oled]      – [Seed] with true-black neutral surfaces.
 * - [Exact]     – [Seed] with the seed used byte-for-byte as `primary` (saturated accents).
 */
enum class PaletteMode { Baseline, Dynamic, Seed, Oled, Exact }

@Immutable
data class PrismColorRoles(
    val primary: Int? = null, val onPrimary: Int? = null,
    val background: Int? = null, val onBackground: Int? = null,
    val surface: Int? = null, val onSurface: Int? = null,
    val surfaceVariant: Int? = null, val onSurfaceVariant: Int? = null,
)

@Immutable
data class TransitionRecipe(
    val durationMs: Int = 400,
    val livePeriodMs: Int = 0,
    val liveDurationMs: Int = 0,
)
