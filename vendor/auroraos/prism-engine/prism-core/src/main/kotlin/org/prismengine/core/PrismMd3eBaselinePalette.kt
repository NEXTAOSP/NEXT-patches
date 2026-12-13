// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * The untouched Google Material 3 Expressive baseline palette, transcribed byte-for-byte from the
 * official Compose Material3 token tables (`PaletteTokens` / `ColorLightTokens` / `ColorDarkTokens`
 * of `androidx.compose.material3:material3:1.5.0-alpha16`, Apache-2.0).
 *
 * Light follows [androidx.compose.material3.expressiveLightColorScheme] (the `on*Container` roles
 * use tone 30 instead of the legacy tone 10), dark follows the standard `darkColorScheme()`.
 * Prism uses this as its "Baseline" palette so that a fresh install is pixel-identical to a plain
 * Compose Material 3 Expressive app before any wallpaper Monet or user seed is applied.
 */
object PrismMd3eBaselinePalette {
    /** The literal Material 3 default seed (`#6750A4`), useful for tests and previews. */
    const val SEED: Int = 0xFF6750A4.toInt()

    val Light: ColorScheme by lazy {
        lightColorScheme(
            background = Color(0xFFFEF7FF),
            error = Color(0xFFB3261E),
            errorContainer = Color(0xFFF9DEDC),
            inverseOnSurface = Color(0xFFF5EFF7),
            inversePrimary = Color(0xFFD0BCFF),
            inverseSurface = Color(0xFF322F35),
            onBackground = Color(0xFF1D1B20),
            onError = Color(0xFFFFFFFF),
            onErrorContainer = Color(0xFF8C1D18),
            onPrimary = Color(0xFFFFFFFF),
            onPrimaryContainer = Color(0xFF4F378B),
            onPrimaryFixed = Color(0xFF21005D),
            onPrimaryFixedVariant = Color(0xFF4F378B),
            onSecondary = Color(0xFFFFFFFF),
            onSecondaryContainer = Color(0xFF4A4458),
            onSecondaryFixed = Color(0xFF1D192B),
            onSecondaryFixedVariant = Color(0xFF4A4458),
            onSurface = Color(0xFF1D1B20),
            onSurfaceVariant = Color(0xFF49454F),
            onTertiary = Color(0xFFFFFFFF),
            onTertiaryContainer = Color(0xFF633B48),
            onTertiaryFixed = Color(0xFF31111D),
            onTertiaryFixedVariant = Color(0xFF633B48),
            outline = Color(0xFF79747E),
            outlineVariant = Color(0xFFCAC4D0),
            primary = Color(0xFF6750A4),
            primaryContainer = Color(0xFFEADDFF),
            primaryFixed = Color(0xFFEADDFF),
            primaryFixedDim = Color(0xFFD0BCFF),
            scrim = Color(0xFF000000),
            secondary = Color(0xFF625B71),
            secondaryContainer = Color(0xFFE8DEF8),
            secondaryFixed = Color(0xFFE8DEF8),
            secondaryFixedDim = Color(0xFFCCC2DC),
            surface = Color(0xFFFEF7FF),
            surfaceBright = Color(0xFFFEF7FF),
            surfaceContainer = Color(0xFFF3EDF7),
            surfaceContainerHigh = Color(0xFFECE6F0),
            surfaceContainerHighest = Color(0xFFE6E0E9),
            surfaceContainerLow = Color(0xFFF7F2FA),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceDim = Color(0xFFDED8E1),
            surfaceTint = Color(0xFF6750A4),
            surfaceVariant = Color(0xFFE7E0EC),
            tertiary = Color(0xFF7D5260),
            tertiaryContainer = Color(0xFFFFD8E4),
            tertiaryFixed = Color(0xFFFFD8E4),
            tertiaryFixedDim = Color(0xFFEFB8C8),
        )
    }

    val Dark: ColorScheme by lazy {
        darkColorScheme(
            background = Color(0xFF141218),
            error = Color(0xFFF2B8B5),
            errorContainer = Color(0xFF8C1D18),
            inverseOnSurface = Color(0xFF322F35),
            inversePrimary = Color(0xFF6750A4),
            inverseSurface = Color(0xFFE6E0E9),
            onBackground = Color(0xFFE6E0E9),
            onError = Color(0xFF601410),
            onErrorContainer = Color(0xFFF9DEDC),
            onPrimary = Color(0xFF381E72),
            onPrimaryContainer = Color(0xFFEADDFF),
            onPrimaryFixed = Color(0xFF21005D),
            onPrimaryFixedVariant = Color(0xFF4F378B),
            onSecondary = Color(0xFF332D41),
            onSecondaryContainer = Color(0xFFE8DEF8),
            onSecondaryFixed = Color(0xFF1D192B),
            onSecondaryFixedVariant = Color(0xFF4A4458),
            onSurface = Color(0xFFE6E0E9),
            onSurfaceVariant = Color(0xFFCAC4D0),
            onTertiary = Color(0xFF492532),
            onTertiaryContainer = Color(0xFFFFD8E4),
            onTertiaryFixed = Color(0xFF31111D),
            onTertiaryFixedVariant = Color(0xFF633B48),
            outline = Color(0xFF938F99),
            outlineVariant = Color(0xFF49454F),
            primary = Color(0xFFD0BCFF),
            primaryContainer = Color(0xFF4F378B),
            primaryFixed = Color(0xFFEADDFF),
            primaryFixedDim = Color(0xFFD0BCFF),
            scrim = Color(0xFF000000),
            secondary = Color(0xFFCCC2DC),
            secondaryContainer = Color(0xFF4A4458),
            secondaryFixed = Color(0xFFE8DEF8),
            secondaryFixedDim = Color(0xFFCCC2DC),
            surface = Color(0xFF141218),
            surfaceBright = Color(0xFF3B383E),
            surfaceContainer = Color(0xFF211F26),
            surfaceContainerHigh = Color(0xFF2B2930),
            surfaceContainerHighest = Color(0xFF36343B),
            surfaceContainerLow = Color(0xFF1D1B20),
            surfaceContainerLowest = Color(0xFF0F0D13),
            surfaceDim = Color(0xFF141218),
            surfaceTint = Color(0xFFD0BCFF),
            surfaceVariant = Color(0xFF49454F),
            tertiary = Color(0xFFEFB8C8),
            tertiaryContainer = Color(0xFF633B48),
            tertiaryFixed = Color(0xFFFFD8E4),
            tertiaryFixedDim = Color(0xFFEFB8C8),
        )
    }
}
