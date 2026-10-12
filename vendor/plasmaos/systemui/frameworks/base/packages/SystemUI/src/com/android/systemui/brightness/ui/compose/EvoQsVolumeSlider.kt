/*
 * PlasmaAOSP: EvolutionX QS volume slider + ringer (ported from EvoX BrightnessSlider).
 * MARKER: AuroraOS: EvoX QS volume slider
 */
package com.android.systemui.brightness.ui.compose

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.Vibrator
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.android.compose.modifiers.sliderPercentage
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.haptics.slider.SeekableSliderTrackerConfig
import com.android.systemui.haptics.slider.SliderHapticFeedbackConfig
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.qs.ui.compose.borderOnFocus
import com.android.systemui.res.R
import kotlin.math.roundToInt

/** 0 = brightness only, 1 = both, 2 = volume only */
@Composable
fun rememberEvoVolumeSliderMode(): Int {
    val context = LocalContext.current
    val cr = context.contentResolver

    fun read(): Int =
        try {
            Settings.System.getIntForUser(
                cr,
                Settings.System.QS_SHOW_VOLUME_SLIDER,
                1,
                UserHandle.USER_CURRENT,
            )
        } catch (_: Throwable) {
            try {
                Settings.Secure.getIntForUser(
                    cr,
                    Settings.Secure.QS_SHOW_VOLUME_SLIDER,
                    1,
                    UserHandle.USER_CURRENT,
                )
            } catch (_: Throwable) {
                1
            }
        }

    var mode by remember { mutableIntStateOf(read()) }
    DisposableEffect(cr) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    mode = read()
                }
            }
        cr.registerContentObserver(
            Settings.System.getUriFor(Settings.System.QS_SHOW_VOLUME_SLIDER),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.QS_SHOW_VOLUME_SLIDER),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { cr.unregisterContentObserver(observer) }
    }
    return mode
}

@Composable
fun rememberEvoSliderShapeMode(): Int {
    val context = LocalContext.current
    val cr = context.contentResolver

    fun read(): Int =
        try {
            Settings.System.getIntForUser(
                cr,
                Settings.System.QS_BRIGHTNESS_SLIDER_SHAPE,
                0,
                UserHandle.USER_CURRENT,
            )
        } catch (_: Throwable) {
            0
        }

    var mode by remember { mutableIntStateOf(read()) }
    DisposableEffect(cr) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    mode = read()
                }
            }
        cr.registerContentObserver(
            Settings.System.getUriFor(Settings.System.QS_BRIGHTNESS_SLIDER_SHAPE),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { cr.unregisterContentObserver(observer) }
    }
    return mode
}

@Composable
fun rememberEvoShowRingerMode(): Boolean {
    val context = LocalContext.current
    val cr = context.contentResolver

    fun read(): Boolean =
        try {
            Settings.System.getIntForUser(
                cr,
                Settings.System.QS_SHOW_RINGER_MODE,
                1,
                UserHandle.USER_CURRENT,
            ) != 0
        } catch (_: Throwable) {
            try {
                Settings.System.getIntForUser(
                    cr,
                    "qs_show_ringer_mode",
                    1,
                    UserHandle.USER_CURRENT,
                ) != 0
            } catch (_: Throwable) {
                true
            }
        }

    var enabled by remember { mutableStateOf(read()) }
    DisposableEffect(cr) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    enabled = read()
                }
            }
        cr.registerContentObserver(
            Settings.System.getUriFor(Settings.System.QS_SHOW_RINGER_MODE),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { cr.unregisterContentObserver(observer) }
    }
    return enabled
}

fun evoSliderTrackCorner(shapeMode: Int, default: Dp = 12.dp): Dp =
    when (shapeMode) {
        1 -> 50.dp
        2 -> 12.dp
        3 -> 0.dp
        else -> default
    }

fun evoSliderBgCorner(shapeMode: Int, default: Dp = 24.dp): Dp =
    when (shapeMode) {
        1 -> 50.dp
        2 -> 24.dp
        3 -> 0.dp
        else -> default
    }

private fun nextRingerMode(current: Int, hasVibrator: Boolean): Int =
    if (hasVibrator) {
        when (current) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
    } else {
        when (current) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
    }

@Composable
private fun EvoQsVolumeRingerButton(hapticsEnabled: Boolean) {
    val context = LocalContext.current
    val view = LocalView.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    val hasVibrator =
        remember { context.getSystemService(Vibrator::class.java)?.hasVibrator() == true }

    var ringerMode by remember {
        mutableIntStateOf(audioManager?.ringerModeInternal ?: AudioManager.RINGER_MODE_NORMAL)
    }

    DisposableEffect(Unit) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    when (intent?.action) {
                        AudioManager.RINGER_MODE_CHANGED_ACTION,
                        AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION ->
                            ringerMode = audioManager?.ringerModeInternal ?: ringerMode
                    }
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION)
            }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    val isOn = ringerMode != AudioManager.RINGER_MODE_SILENT
    val animatedCornerRadius by
        animateDpAsState(targetValue = if (isOn) 12.dp else 22.5.dp, label = "ringerCorner")
    val shapeMode = rememberEvoSliderShapeMode()
    val ringerShape =
        when (shapeMode) {
            1 -> CircleShape
            2 -> RoundedCornerShape(12.dp)
            3 -> RoundedCornerShape(0.dp)
            else -> RoundedCornerShape(animatedCornerRadius)
        }
    val backgroundColor by
        animateColorAsState(
            targetValue =
                if (isOn) MaterialTheme.colorScheme.primary
                else LocalAndroidColorScheme.current.surfaceEffect1,
            label = "ringerBg",
        )
    val iconTint by
        animateColorAsState(
            targetValue =
                if (isOn) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
            label = "ringerTint",
        )
    val painterRes =
        when (ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> R.drawable.ic_volume_ringer_vibrate
            AudioManager.RINGER_MODE_SILENT -> R.drawable.ic_speaker_mute
            else -> R.drawable.ic_speaker_on
        }
    val contentDescription =
        when (ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE ->
                stringResource(R.string.accessibility_ringer_vibrate)
            AudioManager.RINGER_MODE_SILENT ->
                stringResource(R.string.accessibility_ringer_silent)
            else -> stringResource(R.string.stream_ring)
        }

    Box(
        modifier =
            Modifier.size(45.dp)
                .clip(ringerShape)
                .background(backgroundColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        if (hapticsEnabled) {
                            view.performHapticFeedback(
                                if (isOn) HapticFeedbackConstants.TOGGLE_ON
                                else HapticFeedbackConstants.TOGGLE_OFF
                            )
                        }
                        val next = nextRingerMode(ringerMode, hasVibrator)
                        ringerMode = next
                        runCatching { audioManager?.ringerModeInternal = next }
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(painterRes),
            contentDescription = contentDescription,
            tint = iconTint,
        )
    }
}

private fun Modifier.evoVolumeSliderBackground(color: Color, corner: Dp, frame: DpSize) =
    drawWithCache {
        val offsetAround = Size(frame.width.toPx(), frame.height.toPx())
        val newSize =
            Size(size.width + 2 * offsetAround.width, size.height + 2 * offsetAround.height)
        val offset = Offset(-offsetAround.width, -offsetAround.height)
        val cornerRadius = CornerRadius(corner.toPx())
        onDrawBehind {
            drawRoundRect(
                color = color,
                topLeft = offset,
                size = newSize,
                cornerRadius = cornerRadius,
            )
        }
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EvoQsVolumeSlider(
    hapticsViewModelFactory: SliderHapticsViewModel.Factory,
    containerColor: Color,
    dimensions: BrightnessSliderDimensions = BrightnessSliderDimensions.Default,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    val streamType = AudioManager.STREAM_MUSIC
    val maxVolume = remember(audioManager) { audioManager?.getStreamMaxVolume(streamType) ?: 15 }
    val minVolume =
        remember(audioManager) {
            try {
                audioManager?.getStreamMinVolume(streamType) ?: 0
            } catch (_: Throwable) {
                0
            }
        }

    var value by remember {
        mutableIntStateOf(
            (audioManager?.getStreamVolume(streamType) ?: minVolume).coerceIn(minVolume, maxVolume)
        )
    }
    var dragging by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    if (intent?.action == "android.media.VOLUME_CHANGED_ACTION" && !dragging) {
                        value =
                            (audioManager?.getStreamVolume(streamType) ?: value).coerceIn(
                                minVolume,
                                maxVolume,
                            )
                    }
                }
            }
        context.registerReceiver(
            receiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            Context.RECEIVER_NOT_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    val floatValue = value.toFloat()
    val animatedValue by
        animateFloatAsState(
            targetValue = floatValue,
            label = "evoVol",
        )
    val displayed = if (dragging) floatValue else animatedValue
    val floatValueRange = minVolume.toFloat()..maxVolume.toFloat()
    val interactionSource = remember { MutableInteractionSource() }
    val shapeMode = rememberEvoSliderShapeMode()
    val trackCornerDp = evoSliderTrackCorner(shapeMode)
    val bgCornerDp = evoSliderBgCorner(shapeMode, dimensions.backgroundRoundedCorner)
    val showRinger = rememberEvoShowRingerMode()
    val hapticsEnabled =
        try {
            Settings.System.getIntForUser(
                context.contentResolver,
                Settings.System.QS_BRIGHTNESS_SLIDER_HAPTIC,
                1,
                UserHandle.USER_CURRENT,
            ) != 0
        } catch (_: Throwable) {
            true
        }

    val hapticsViewModel =
        if (hapticsEnabled) {
            rememberViewModel(traceName = "EvoQsVolumeSliderHapticsViewModel") {
                hapticsViewModelFactory.create(
                    interactionSource,
                    floatValueRange,
                    Orientation.Horizontal,
                    SliderHapticFeedbackConfig(
                        maxVelocityToScale = 1f,
                    ),
                    SeekableSliderTrackerConfig(),
                )
            }
        } else {
            null
        }

    val colors = SliderDefaults.colors()
    val volumeContentDescription = stringResource(R.string.stream_music)
    val iconRes =
        if (value <= minVolume) R.drawable.ic_volume_media_mute else R.drawable.ic_volume_media
    val painter = painterResource(iconRes)
    val currentPainter by rememberUpdatedState(painter)
    val iconSize = dimensions.iconSize
    val iconPadding = 6.dp
    val trackIcon: DrawScope.(Offset, Color, Float) -> Unit = remember {
        { offset, color, alpha ->
            val rtl = layoutDirection == LayoutDirection.Rtl
            scale(if (rtl) -1f else 1f, 1f) {
                translate(offset.x - iconPadding.toPx() - iconSize.toSize().width, offset.y) {
                    with(currentPainter) {
                        draw(
                            iconSize.toSize(),
                            colorFilter = ColorFilter.tint(color),
                            alpha = alpha,
                        )
                    }
                }
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .borderOnFocus(
                    color = MaterialTheme.colorScheme.secondary,
                    cornerSize = CornerSize(trackCornerDp),
                )
                .evoVolumeSliderBackground(
                    containerColor,
                    bgCornerDp,
                    DpSize(dimensions.backgroundFrameWidth, dimensions.backgroundFrameHeight),
                )
                .fillMaxWidth(),
    ) {
        Slider(
            value = displayed,
            valueRange = floatValueRange,
            enabled = true,
            colors = colors,
            onValueChange = {
                dragging = true
                hapticsViewModel?.onValueChange(it)
                val newValue = it.roundToInt().coerceIn(minVolume, maxVolume)
                if (newValue != value) {
                    value = newValue
                    audioManager?.setStreamVolume(streamType, newValue, 0)
                }
            },
            onValueChangeFinished = {
                hapticsViewModel?.onValueChangeEnded()
                audioManager?.setStreamVolume(streamType, value, 0)
                dragging = false
            },
            modifier =
                Modifier.weight(1f)
                    .sysuiResTag("volume_slider")
                    .semantics(mergeDescendants = true) {
                        this.text = AnnotatedString(volumeContentDescription)
                    }
                    .sliderPercentage {
                        (value - minVolume).toFloat() /
                            (maxVolume - minVolume).coerceAtLeast(1).toFloat()
                    },
            interactionSource = interactionSource,
            thumb = {
                SliderDefaults.Thumb(
                    interactionSource = interactionSource,
                    enabled = true,
                    thumbSize = DpSize(dimensions.thumbWidth, dimensions.thumbHeight),
                    colors = colors,
                )
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier =
                        Modifier.height(dimensions.trackHeight).drawWithCache {
                            onDrawWithContent {
                                drawContent()
                                val yOffset = size.height / 2 - iconSize.toSize().height / 2
                                val activeTrackEnd =
                                    size.width * sliderState.coercedValueAsFraction
                                trackIcon(
                                    Offset(activeTrackEnd, yOffset),
                                    colors.activeTickColor,
                                    1f,
                                )
                            }
                        },
                    trackCornerSize = trackCornerDp,
                    trackInsideCornerSize = 2.dp,
                    drawStopIndicator = null,
                    thumbTrackGapSize = 6.dp,
                    colors = colors,
                )
            },
        )

        if (showRinger) {
            Spacer(modifier = Modifier.width(10.dp))
            EvoQsVolumeRingerButton(hapticsEnabled = hapticsEnabled)
        }
    }
}
