/*
 * Copyright (C) 2024-2026 Lunaris AOSP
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

package com.android.systemui.qs.panels.ui.compose

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun MaterialControlPanel(
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 8.dp,
) {
    val context = LocalContext.current
    val cr = context.contentResolver
    val scope = rememberCoroutineScope()

    fun readEnabled(): Boolean = try {
        Settings.System.getIntForUser(
            cr, Settings.System.QS_WIDGET_PANEL, 0, UserHandle.USER_CURRENT
        ) == 1
    } catch (_: Exception) { false }

    fun readIosMusicStyle(): Boolean = try {
        Settings.System.getIntForUser(
            cr, Settings.System.QS_WIDGET_IOS_MUSIC, 0, UserHandle.USER_CURRENT
        ) == 1
    } catch (_: Exception) { false }

    fun readWidgetSliderCorner(): Boolean = try {
        Settings.System.getIntForUser(
            cr, Settings.System.QS_WIDGET_SLIDER_CORNER, 0, UserHandle.USER_CURRENT
        ) == 1
    } catch (_: Exception) { false }

    // AuroraOS: EvoX qs_brightness_slider_shape (1=circle/rounded) OR widget corner toggle
    fun readSliderRounded(): Boolean = try {
        val shape = Settings.System.getIntForUser(
            cr, Settings.System.QS_BRIGHTNESS_SLIDER_SHAPE, 0, UserHandle.USER_CURRENT
        )
        shape == 1 || readWidgetSliderCorner()
    } catch (_: Exception) { readWidgetSliderCorner() }

    // AuroraOS: EvoX slider mode — 0 brightness-only, 1 both, 2 volume-only
    fun readVolumeMode(): Int = try {
        Settings.System.getIntForUser(
            cr, Settings.System.QS_SHOW_VOLUME_SLIDER, 1, UserHandle.USER_CURRENT
        )
    } catch (_: Exception) {
        try {
            Settings.Secure.getIntForUser(
                cr, Settings.Secure.QS_SHOW_VOLUME_SLIDER, 1, UserHandle.USER_CURRENT
            )
        } catch (_: Exception) { 1 }
    }

    fun readShowRinger(): Boolean = try {
        Settings.System.getIntForUser(
            cr, Settings.System.QS_SHOW_RINGER_MODE, 1, UserHandle.USER_CURRENT
        ) != 0
    } catch (_: Exception) { true }

    fun readMediaPlayerSetting(): Int = try {
        Settings.Secure.getIntForUser(
            cr, Settings.Secure.QS_SHOW_MEDIA_PLAYER, 2, UserHandle.USER_CURRENT
        )
    } catch (_: Exception) { 2 }

    var enabled by remember {
        mutableStateOf(readEnabled())
    }
    var iosMusicStyle by remember {
        mutableStateOf(readIosMusicStyle())
    }
    var sliderRounded by remember {
        mutableStateOf(readSliderRounded())
    }
    var volumeMode by remember {
        mutableIntStateOf(readVolumeMode())
    }
    var showRinger by remember {
        mutableStateOf(readShowRinger())
    }
    var savedMediaPlayerValue by remember {
        mutableIntStateOf(
            if (readEnabled()) 0 else readMediaPlayerSetting()
        )
    }

    fun syncMediaPlayerSetting(widgetEnabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            try {
                if (widgetEnabled) {
                    savedMediaPlayerValue = readMediaPlayerSetting()
                    Settings.Secure.putIntForUser(
                        cr,
                        Settings.Secure.QS_SHOW_MEDIA_PLAYER,
                        0,
                        UserHandle.USER_CURRENT,
                    )
                } else {
                    Settings.Secure.putIntForUser(
                        cr,
                        Settings.Secure.QS_SHOW_MEDIA_PLAYER,
                        savedMediaPlayerValue,
                        UserHandle.USER_CURRENT,
                    )
                }
            } catch (_: Exception) {}
        }
    }

    DisposableEffect(Unit) {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                val nowEnabled = readEnabled()
                val wasEnabled = enabled
                enabled = nowEnabled
                iosMusicStyle = readIosMusicStyle()
                sliderRounded = readSliderRounded()
                volumeMode = readVolumeMode()
                showRinger = readShowRinger()
                if (nowEnabled != wasEnabled) {
                    syncMediaPlayerSetting(nowEnabled)
                }
            }
        }
        try {
            cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.QS_WIDGET_PANEL),
                false, observer, UserHandle.USER_ALL,
            )
            cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.QS_WIDGET_IOS_MUSIC),
                false, observer, UserHandle.USER_ALL,
            )
            cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.QS_WIDGET_SLIDER_CORNER),
                false, observer, UserHandle.USER_ALL,
            )
            cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.QS_BRIGHTNESS_SLIDER_SHAPE),
                false, observer, UserHandle.USER_ALL,
            )
            cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.QS_SHOW_VOLUME_SLIDER),
                false, observer, UserHandle.USER_ALL,
            )
            cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.QS_SHOW_RINGER_MODE),
                false, observer, UserHandle.USER_ALL,
            )
        } catch (_: Exception) {}

        onDispose { cr.unregisterContentObserver(observer) }
    }

    // Hard gate: never compose panel content while disabled (crash/heat safety).
    if (!enabled) return

    // Fade only — do NOT scale measured height with fraction.
    // Height animation made QQS `qqsHeight` race NPVC padding/clipping, so notification
    // scrolls sometimes drew over the panel instead of collapsing the shade (stock Voltage OK).
    val alpha by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "MaterialControlPanelAlpha",
    )

    Box(
        modifier = modifier.graphicsLayer { this.alpha = alpha },
        contentAlignment = Alignment.TopCenter,
    ) {
        MaterialControlPanelContent(
            verticalPadding = verticalPadding,
            iosMusicStyle = iosMusicStyle,
            sliderRounded = sliderRounded,
            volumeMode = volumeMode,
            showRinger = showRinger,
        )
    }
}

@Composable
private fun MaterialControlPanelContent(
    verticalPadding: Dp,
    iosMusicStyle: Boolean,
    sliderRounded: Boolean,
    volumeMode: Int,
    showRinger: Boolean,
) {
    val showBrightness = volumeMode != 2
    val showVolume = volumeMode != 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = verticalPadding)
            .height(165.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1.75f)
                .fillMaxHeight(),
        ) {
            if (iosMusicStyle) {
                IosMusicPlayer(modifier = Modifier.fillMaxWidth().fillMaxHeight())
            } else {
                MaterialMusicPlayer(modifier = Modifier.fillMaxWidth().fillMaxHeight())
            }
        }

        if (showBrightness) {
            MaterialVerticalBrightnessSlider(
                modifier = Modifier
                    .weight(0.69f)
                    .fillMaxHeight()
                    .widthIn(max = 64.dp),
                rounded = sliderRounded,
            )
        }

        if (showVolume) {
            MaterialVerticalVolumeSlider(
                modifier = Modifier
                    .weight(0.69f)
                    .fillMaxHeight()
                    .widthIn(max = 64.dp),
                rounded = sliderRounded,
                showRinger = showRinger,
            )
        }
    }
}
