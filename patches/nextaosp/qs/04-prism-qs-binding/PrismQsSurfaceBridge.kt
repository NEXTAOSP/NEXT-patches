// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.qs.panels.ui.compose

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.android.systemui.prism.LocalPrismInsideGlassCard
import com.android.systemui.prism.prismGlassForegroundColor
import com.android.systemui.prism.prismQsElementGlass
import com.android.systemui.prism.prismSoftGlassTileFill
import com.android.systemui.prism.rememberPrismQsGlassParams
import org.prismengine.qs.AuroraQsContract

/**
 * Resolved Prism QS visual & motion state shared across:
 * - MistOS 17 `AxTile`, `AxQsControls`, `AxQsSliderControl`, `AxExtendedBrightness`
 * - RisingOS Compose Widgets (`RisingQsWidgetsMixedGrid`)
 */
data class PrismQsResolvedStyle(
    val config: AuroraQsContract.Config,
) {
    fun <T> recoilSpring(): SpringSpec<T> = spring(
        dampingRatio = config.recoilDampingRatio,
        stiffness = config.recoilStiffness.toFloat(),
    )

    val useLiquidGlassMaterial: Boolean
        get() = config.surfaceMaterial == "liquid_glass"

    val inactiveSurfaceAlpha: Float
        get() = when (config.surfaceMaterial) {
            "liquid_glass" -> 0.22f
            "mist_frosted" -> 0.30f
            "frosted_outline" -> 0.16f
            else -> 0.85f
        }

    val rimAlpha: Float
        get() = (config.rimGlowIntensity * 0.42f).coerceIn(0f, 0.55f)
}

/**
 * Observes [AuroraQsContract] keys live in SystemUI Compose trees without restarting SystemUI.
 */
@Composable
fun rememberPrismQsStyle(context: Context): PrismQsResolvedStyle {
    val appContext = context.applicationContext
    var config by remember(appContext) {
        mutableStateOf(AuroraQsContract.read(appContext.contentResolver))
    }

    DisposableEffect(appContext) {
        val cr = appContext.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                config = AuroraQsContract.read(cr)
            }
        }
        AuroraQsContract.ALL_SECURE_KEYS.forEach { key ->
            cr.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
        }
        AuroraQsContract.ALL_SYSTEM_KEYS.forEach { key ->
            cr.registerContentObserver(Settings.System.getUriFor(key), false, observer)
        }
        onDispose { cr.unregisterContentObserver(observer) }
    }

    return remember(config) { PrismQsResolvedStyle(config) }
}

/**
 * Resolves a crisp, readable foreground color for text & icons on a Prism QS tile or widget chip.
 */
@Composable
fun prismQsContentColor(
    isActive: Boolean,
    hasImageFill: Boolean = false,
): Color {
    if (isActive && hasImageFill) {
        return axQsActiveContentColor()
    }
    val glassParams = rememberPrismQsGlassParams()
    val isDark = isSystemInDarkTheme()
    if (glassParams != null) {
        val base = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
        val fill = prismSoftGlassTileFill(base = base, isActive = isActive, isDark = isDark, hasImageFill = false)
        return prismGlassForegroundColor(fill = fill, isActive = isActive, isDark = isDark)
    }
    return if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
}

/**
 * Unified Prism surface modifier for QS tiles, sliders, extended brightness cards, and RisingOS
 * Compose widgets.
 *
 * - Uses single-pass optical [prismQsElementGlass] when Prism liquid glass is active (and skips
 *   nested blur automatically inside mixed cards via [LocalPrismInsideGlassCard]).
 * - Applies softened neutral/desaturated fills via [prismSoftGlassTileFill] so mixed cards never
 *   look muddy or neon over glass.
 * - Honors MistOS `AxQsImageFill` when active.
 */
fun Modifier.prismQsSurface(
    style: PrismQsResolvedStyle,
    cornerRadiusDp: Int,
    isActive: Boolean,
    activeImageBrush: Brush? = null,
    allowGlassBackdrop: Boolean = true,
): Modifier = composed {
    val shape = RoundedCornerShape(cornerRadiusDp.dp)
    val glassParams = rememberPrismQsGlassParams()
    val insideGlassCard = LocalPrismInsideGlassCard.current
    val isDark = isSystemInDarkTheme()
    val hasActiveImg = isActive && style.config.imageFillEnabled && activeImageBrush != null
    val attachGlass = allowGlassBackdrop && !insideGlassCard && glassParams != null &&
        (style.useLiquidGlassMaterial || style.config.surfaceMaterial == "mist_frosted" ||
            style.config.surfaceMaterial == "frosted_outline")

    val baseColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val bgModifier = when {
        hasActiveImg -> Modifier.background(activeImageBrush!!, shape)
        attachGlass -> Modifier.background(
            prismSoftGlassTileFill(base = baseColor, isActive = isActive, isDark = isDark, hasImageFill = false),
            shape,
        )
        insideGlassCard && glassParams != null -> {
            val nestedFill = if (isActive) {
                prismSoftGlassTileFill(base = baseColor, isActive = true, isDark = isDark, hasImageFill = false)
            } else {
                if (isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.07f)
            }
            Modifier.background(nestedFill, shape)
        }
        isActive -> Modifier.background(baseColor, shape)
        else -> Modifier.background(baseColor.copy(alpha = style.inactiveSurfaceAlpha), shape)
    }

    // When SkiaRenderEngine single-pass Region Glass is active on outer cards, avoid drawing a
    // heavy duplicate Compose stroke; only add subtle outline for frosted_outline or non-glass.
    val needStroke = (!attachGlass && style.rimAlpha > 0.01f) ||
        style.config.surfaceMaterial == "frosted_outline"
    val borderWidth = if (style.config.surfaceMaterial == "frosted_outline") 1.dp else 0.75.dp
    val rimBrush = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (isActive) 0.28f + style.rimAlpha * 0.5f else 0.14f + style.rimAlpha * 0.4f),
            Color.White.copy(alpha = 0.04f),
        ),
    )

    this
        .clip(shape)
        .then(if (attachGlass) Modifier.prismQsElementGlass(shape) else Modifier)
        .then(bgModifier)
        .then(if (needStroke) Modifier.border(borderWidth, rimBrush, shape) else Modifier)
}
