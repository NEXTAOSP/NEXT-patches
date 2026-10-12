/*
 * Copyright (C) 2026 AuroraAOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import android.database.ContentObserver
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Settings.System keys written by Plus! → 快速设置. String literals so this compiles without snippet. */
const val AURORA_QS_FRAMEWORK = "aurora_qs_framework"
const val AURORA_QS_PANEL_STYLE = "qs_panel_style"
const val AURORA_QS_TILE_LABEL_HIDE = "qs_tile_label_hide"
const val AURORA_QS_TILE_SHAPE = "qs_tile_shape"
const val AURORA_QS_TILE_ICON_SHAPE = "qs_tile_icon_shape"

/** 0=AOSP / Voltage, 1=InfinityX (Plus), 2=Rising/Alpha, 3=EvolutionX. */
@Composable
fun rememberPlasmaQsFramework(): Int = rememberSystemIntSetting(AURORA_QS_FRAMEWORK, 0)

private fun isInfinityOrEvolutionQsFramework(framework: Int): Boolean =
    framework == 1 || framework == 3

/** Card vs classic. Nonzero = classic (icon-only tiles). InfinityX or EvolutionX. */
@Composable
fun rememberQsClassicStyle(): Boolean {
    if (!isInfinityOrEvolutionQsFramework(rememberPlasmaQsFramework())) return false
    return rememberSystemIntSetting(AURORA_QS_PANEL_STYLE, 0) != 0
}

@Composable
fun rememberQsTileLabelHide(): Boolean {
    if (!isInfinityOrEvolutionQsFramework(rememberPlasmaQsFramework())) return false
    return rememberSystemIntSetting(AURORA_QS_TILE_LABEL_HIDE, 0) != 0
}

/**
 * Card tile outline. Infinity values are not 0–3 sequential:
 * 0 dynamic, 4 complete circular, 2 rounded square, 1 squarish circle.
 */
@Composable
fun rememberQsTileShape(): Int {
    if (!isInfinityOrEvolutionQsFramework(rememberPlasmaQsFramework())) return 0
    return rememberSystemIntSetting(AURORA_QS_TILE_SHAPE, 0)
}

@Composable
fun rememberQsTileIconShape(): String {
    if (!isInfinityOrEvolutionQsFramework(rememberPlasmaQsFramework())) return QSTileIconShapes.DEFAULT_KEY
    return rememberSystemStringSetting(AURORA_QS_TILE_ICON_SHAPE, QSTileIconShapes.DEFAULT_KEY)
}

/** Active QS tile / Infinity connectivity gradient when Settings.System.QS_TILE_GRADIENT != 0. */
@Composable
fun rememberQsTileBackgroundBrush(): Brush? {
    val enabled = rememberSystemIntSetting("qs_tile_gradient", 0) != 0
    if (!enabled) return null

    val mode = rememberSystemIntSetting("custom_gradient_color_mode", 0)
    val startInt = rememberSystemIntSetting("custom_gradient_start_color", 0)
    val endInt = rememberSystemIntSetting("custom_gradient_end_color", 0)
    val colors =
        if (mode == 1) {
            listOf(
                if (startInt != 0) Color(startInt) else MaterialTheme.colorScheme.primary,
                if (endInt != 0) Color(endInt) else MaterialTheme.colorScheme.secondary,
            )
        } else {
            listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
        }
    return Brush.linearGradient(colors = colors, start = Offset(0f, 0f), end = Offset.Infinite)
}

/**
 * Full-tile single tone for Wi‑Fi / BT dual targets.
 * InfinityX: `dual_target_tile_style`; EvolutionX: `single_qs_tone_enabled`.
 */
@Composable
fun rememberDualTargetSingleTone(): Boolean {
    return when (rememberPlasmaQsFramework()) {
        1 -> rememberSystemIntSetting("dual_target_tile_style", 0) != 0
        3 -> rememberSystemIntSetting("single_qs_tone_enabled", 0) != 0
        else -> false
    }
}

@Composable
private fun rememberSystemIntSetting(key: String, default: Int): Int {
    val context = LocalContext.current
    val contentResolver = context.contentResolver

    fun read(): Int {
        return try {
            Settings.System.getIntForUser(contentResolver, key, default, UserHandle.USER_CURRENT)
        } catch (_: Throwable) {
            default
        }
    }

    var value by remember(key) { mutableIntStateOf(read()) }
    DisposableEffect(contentResolver, key) {
        val observer =
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    context.mainExecutor.execute { value = read() }
                }
            }
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(key),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { contentResolver.unregisterContentObserver(observer) }
    }
    return value
}

@Composable
private fun rememberSystemStringSetting(key: String, default: String): String {
    val context = LocalContext.current
    val contentResolver = context.contentResolver

    fun read(): String {
        return try {
            Settings.System.getStringForUser(contentResolver, key, UserHandle.USER_CURRENT)
                ?.takeIf { it.isNotBlank() } ?: default
        } catch (_: Throwable) {
            default
        }
    }

    var value by remember(key) { mutableStateOf(read()) }
    DisposableEffect(contentResolver, key) {
        val observer =
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    context.mainExecutor.execute { value = read() }
                }
            }
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(key),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { contentResolver.unregisterContentObserver(observer) }
    }
    return value
}
