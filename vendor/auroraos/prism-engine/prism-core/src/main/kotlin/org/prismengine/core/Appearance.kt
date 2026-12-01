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
)

enum class PaletteMode { Dynamic, Seed, Oled, Exact }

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
