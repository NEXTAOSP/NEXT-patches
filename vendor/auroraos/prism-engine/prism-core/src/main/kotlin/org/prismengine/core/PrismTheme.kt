// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * The official Material 3 Expressive shape scale (`Shapes()` from Compose Material3).
 *
 * Kept as a single shared instance so Prism never accidentally inherits a host app's custom
 * shape overrides: a Prism surface must look identical whether it is hosted by Settings, Launcher
 * or Prism Studio.
 */
val PrismMd3eShapes: Shapes = Shapes()

/**
 * The official Material 3 Expressive type scale, including the 15 `*Emphasized` styles that M3E
 * adds on top of the classic 15 styles. `Typography()` is the Compose default table, so this is a
 * byte-for-byte match with a plain `MaterialExpressiveTheme {}` app.
 */
val PrismMd3eTypography: Typography = Typography()

/**
 * The official Material 3 Expressive motion scheme (spatial + effects springs).
 *
 * Material 3 Expressive's whole feel comes from its spring tokens, not from per-screen `tween`
 * durations, so Prism exposes the real [MotionScheme.expressive] instead of a hand-written curve.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val PrismMd3eMotion: MotionScheme = MotionScheme.expressive()

/**
 * The single entry point every Prism host must wrap its content in.
 *
 * It is intentionally a thin wrapper over [MaterialExpressiveTheme]: Prism does not replace
 * Material, it *is* Material 3 Expressive with a data-driven layout on top. Passing an explicit
 * [colorScheme], [typography], [shapes] and [motionScheme] guarantees the exact official values
 * even when the caller is nested inside another (possibly customised) Material theme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrismTheme(
    colorScheme: ColorScheme,
    typography: Typography = PrismMd3eTypography,
    shapes: Shapes = PrismMd3eShapes,
    motionScheme: MotionScheme = PrismMd3eMotion,
    content: @Composable () -> Unit,
) {
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = motionScheme,
        shapes = shapes,
        typography = typography,
        content = content,
    )
}

/**
 * A tiny, dependency-free description of the active theme used by hosts that need to paint native
 * window chrome (status bar scrim, navigation bar, splash background) before Compose draws.
 */
@Immutable
data class PrismWindowAppearance(
    val background: Color,
    val statusBarIconsDark: Boolean,
    val navigationBarIconsDark: Boolean,
) {
    companion object {
        fun of(scheme: ColorScheme): PrismWindowAppearance {
            // Android's own rule: light icons on dark scrims. Derived from the scheme surface so a
            // custom `.prism` palette (e.g. AMOLED black in light mode) still flips correctly.
            val surfaceIsDark = scheme.surface.luminance() < 0.5f
            return PrismWindowAppearance(
                background = scheme.surface,
                statusBarIconsDark = !surfaceIsDark,
                navigationBarIconsDark = !surfaceIsDark,
            )
        }
    }
}
