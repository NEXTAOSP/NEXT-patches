package com.android.systemui.inputdevice.ui

import android.content.ContentResolver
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal const val VOLUME_RESTORE_PERCENTAGE_WHEN_MUTED = 0.1f
internal const val SLIDER_HAPTIC_STEPS = 24
internal const val EDGE_TOUCH_FRACTION = 0.005f
internal val SLIDER_CORNER_RADIUS = 20.dp
internal val SLIDER_CAPSULE_RADIUS = 100.dp
internal val EDGE_BOUNCE_DISTANCE = 6.dp
internal val ICON_TOUCH_HEIGHT = 44.dp
internal val ICON_TOUCH_HALF_WIDTH = 20.dp
internal const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
internal const val CD_VOLUME = "Volume"

internal fun sliderHapticStep(fraction: Float): Int {
    return (fraction.coerceIn(0f, 1f) * SLIDER_HAPTIC_STEPS)
        .toInt()
        .coerceIn(0, SLIDER_HAPTIC_STEPS)
}

internal fun readVolumeHapticsEnabled(cr: ContentResolver): Boolean =
    try {
        Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.VOLUME_DIALOG_HAPTIC_FEEDBACK,
            1,
            UserHandle.USER_CURRENT,
        ) != 0
    } catch (_: Exception) {
        false
    }

@Composable
internal fun rememberVolumeSliderGradientEnabled(): Boolean {
    val contentResolver = LocalContext.current.contentResolver

    fun readEnabled(): Boolean =
        try {
            Settings.System.getIntForUser(
                contentResolver,
                Settings.System.VOLUME_SLIDER_GRADIENT,
                0,
                UserHandle.USER_CURRENT,
            ) != 0
        } catch (_: Throwable) {
            false
        }

    var enabled by remember { mutableStateOf(readEnabled()) }

    DisposableEffect(contentResolver) {
        val observer =
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    enabled = readEnabled()
                }
            }
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.VOLUME_SLIDER_GRADIENT),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { contentResolver.unregisterContentObserver(observer) }
    }

    return enabled
}

@Composable
internal fun rememberGradientColorMode(): Int {
    val contentResolver = LocalContext.current.contentResolver

    fun readMode(): Int =
        try {
            Settings.System.getIntForUser(
                contentResolver,
                Settings.System.CUSTOM_GRADIENT_COLOR_MODE,
                0,
                UserHandle.USER_CURRENT,
            )
        } catch (_: Throwable) {
            0
        }

    var mode by remember { mutableIntStateOf(readMode()) }

    DisposableEffect(contentResolver) {
        val observer =
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    mode = readMode()
                }
            }
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.CUSTOM_GRADIENT_COLOR_MODE),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { contentResolver.unregisterContentObserver(observer) }
    }

    return mode
}

@Composable
internal fun rememberGradientCustomColors(): Pair<Color, Color> {
    val contentResolver = LocalContext.current.contentResolver

    fun readStart(): Int =
        try {
            Settings.System.getIntForUser(
                contentResolver,
                Settings.System.CUSTOM_GRADIENT_START_COLOR,
                0,
                UserHandle.USER_CURRENT,
            )
        } catch (_: Throwable) {
            0
        }

    fun readEnd(): Int =
        try {
            Settings.System.getIntForUser(
                contentResolver,
                Settings.System.CUSTOM_GRADIENT_END_COLOR,
                0,
                UserHandle.USER_CURRENT,
            )
        } catch (_: Throwable) {
            0
        }

    var startInt by remember { mutableIntStateOf(readStart()) }
    var endInt by remember { mutableIntStateOf(readEnd()) }

    DisposableEffect(contentResolver) {
        val observer =
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    startInt = readStart()
                    endInt = readEnd()
                }
            }
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.CUSTOM_GRADIENT_START_COLOR),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.CUSTOM_GRADIENT_END_COLOR),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { contentResolver.unregisterContentObserver(observer) }
    }

    val start = if (startInt != 0) Color(startInt) else MaterialTheme.colorScheme.primary
    val end = if (endInt != 0) Color(endInt) else MaterialTheme.colorScheme.secondary
    return start to end
}

@Composable
internal fun rememberVolumeSliderGradientBrush(): Brush? {
    if (!rememberVolumeSliderGradientEnabled()) return null

    val mode = rememberGradientColorMode()
    val colors =
        if (mode == 1) {
            val (start, end) = rememberGradientCustomColors()
            listOf(end, start)
        } else {
            listOf(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primary)
        }

    return Brush.verticalGradient(colors = colors)
}
