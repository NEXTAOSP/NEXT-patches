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
import androidx.compose.foundation.shape.RoundedCornerShape
import org.prismengine.qs.AuroraQsContract

/**
 * Resolved Prism QS visual & motion state shared across:
 * - MistOS 17 `AxTile`, `AxQsSliderControl`, `AxExtendedBrightness`
 * - RisingOS Compose Widgets (`RisingQsWidgetsMixedGrid`)
 */
data class PrismQsResolvedStyle(
    val config: AuroraQsContract.Config,
) {
    fun <T> recoilSpring(): SpringSpec<T> = spring(
        dampingRatio = config.recoilDampingRatio,
        stiffness = config.recoilStiffness.toFloat(),
    )

    val inactiveSurfaceAlpha: Float
        get() = when (config.surfaceMaterial) {
            "liquid_glass" -> 0.24f
            "mist_frosted" -> 0.34f
            "frosted_outline" -> 0.16f
            else -> 0.85f
        }

    val rimAlpha: Float
        get() = (config.rimGlowIntensity * 0.55f).coerceIn(0f, 0.75f)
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
 * Unified Prism surface modifier for QS tiles, sliders, extended brightness cards, and RisingOS
 * Compose widgets. Honors MistOS `AxQsImageFill` when active, directional rim glow, and Prism
 * surface material alpha.
 */
fun Modifier.prismQsSurface(
    style: PrismQsResolvedStyle,
    cornerRadiusDp: Int,
    isActive: Boolean,
    activeImageBrush: Brush? = null,
): Modifier = composed {
    val shape = RoundedCornerShape(cornerRadiusDp.dp)
    val rimAlpha = style.rimAlpha
    val activeBg = MaterialTheme.colorScheme.primary
    val inactiveBg = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = style.inactiveSurfaceAlpha)
    val rimBrush = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (isActive) 0.38f + rimAlpha else 0.16f + rimAlpha * 0.6f),
            Color.White.copy(alpha = 0.05f),
        ),
    )

    val bgModifier = when {
        isActive && style.config.imageFillEnabled && activeImageBrush != null ->
            Modifier.background(activeImageBrush, shape)
        isActive ->
            Modifier.background(activeBg, shape)
        else ->
            Modifier.background(inactiveBg, shape)
    }

    val borderWidth = if (style.config.surfaceMaterial == "frosted_outline") 1.25.dp else 1.dp
    this
        .clip(shape)
        .then(bgModifier)
        .then(
            if (rimAlpha > 0.01f || style.config.surfaceMaterial == "frosted_outline") {
                Modifier.border(borderWidth, rimBrush, shape)
            } else {
                Modifier
            },
        )
}
