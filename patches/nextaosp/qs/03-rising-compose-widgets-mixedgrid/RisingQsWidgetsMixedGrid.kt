// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.qs.panels.ui.compose

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.prism.LocalPrismInsideGlassCard
import com.android.systemui.prism.prismSoftGlassTileFill
import com.android.systemui.prism.rememberPrismQsGlassParams
import org.prismengine.qs.AuroraQsContract

/**
 * Runtime state snapshot fed into RisingOS Compose Widgets hosted inside `AxQsMixedGrid`.
 * Backed by SystemUI controllers (Media, Network, Bluetooth, OmniJaws Weather, ActivityManager, Audio, Display).
 */
data class RisingQsWidgetState(
    val mediaTitle: String = "未在播放",
    val mediaArtist: String = "点击打开播放器",
    val mediaPlaying: Boolean = false,
    val wifiLabel: String = "Wi-Fi",
    val wifiActive: Boolean = false,
    val cellularLabel: String = "5G",
    val cellularActive: Boolean = false,
    val bluetoothLabel: String = "蓝牙",
    val bluetoothActive: Boolean = false,
    val torchActive: Boolean = false,
    val weatherTemp: String = "--°",
    val weatherCondition: String = "天气未更新",
    val weatherCity: String = "",
    val ramUsedLabel: String = "-- / -- GB",
    val ramUsageFraction: Float = 0f,
    val brightnessFraction: Float = 0.5f,
    val volumeFraction: Float = 0.5f,
)

/** Action callbacks bridged to SystemUI controllers & ActivityStarter. */
interface RisingQsWidgetActions {
    fun onMediaPrev() {}
    fun onMediaPlayPause() {}
    fun onMediaNext() {}
    fun onMediaOpen() {}
    fun onToggleWifi() {}
    fun onToggleCellular() {}
    fun onToggleBluetooth() {}
    fun onToggleTorch() {}
    fun onOpenWeather() {}
    fun onTrimMemory() {}
    fun onBrightnessChange(fraction: Float) {}
    fun onVolumeChange(fraction: Float) {}
    fun onOpenSettings() {}
    fun onOpenQsStudio() {}
}

/**
 * Native Jetpack Compose rewrite of RisingOS `QsControlsView` designed as a first-class
 * `AxQsMixedGrid` control container.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RisingQsMixedGridWidgetHost(
    spec: AuroraQsContract.WidgetSpec,
    pagedSpecs: List<AuroraQsContract.WidgetSpec>,
    state: RisingQsWidgetState,
    prismStyle: PrismQsResolvedStyle,
    actions: RisingQsWidgetActions,
    activeImageBrush: Brush? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val triggerHaptic = {
        if (prismStyle.config.widgetsHaptics) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val effectiveFill = if (prismStyle.config.widgetsShareImageFill) activeImageBrush else null

    if (prismStyle.config.widgetsPagerEnabled && pagedSpecs.size > 1) {
        val pagerState = rememberPagerState(pageCount = { pagedSpecs.size })
        val uniformHeight = if (pagedSpecs.any { it.rowSpan >= 2 || it.id == "sliders" }) 136.dp else 74.dp
        Column(
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
                pageSpacing = 8.dp,
            ) { page ->
                RisingQsWidgetCard(
                    spec = pagedSpecs[page],
                    state = state,
                    prismStyle = prismStyle,
                    actions = actions,
                    activeImageBrush = effectiveFill,
                    onHaptic = triggerHaptic,
                    overrideHeight = uniformHeight,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (prismStyle.config.widgetsPagerIndicator) {
                RisingQsPagerIndicator(
                    pageCount = pagedSpecs.size,
                    currentPage = pagerState.currentPage,
                )
            }
        }
    } else {
        RisingQsWidgetCard(
            spec = spec,
            state = state,
            prismStyle = prismStyle,
            actions = actions,
            activeImageBrush = effectiveFill,
            onHaptic = triggerHaptic,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun RisingQsWidgetCard(
    spec: AuroraQsContract.WidgetSpec,
    state: RisingQsWidgetState,
    prismStyle: PrismQsResolvedStyle,
    actions: RisingQsWidgetActions,
    activeImageBrush: Brush? = null,
    onHaptic: () -> Unit = {},
    overrideHeight: Dp? = null,
    modifier: Modifier = Modifier,
) {
    val defaultHeight = when {
        spec.rowSpan >= 2 -> 136.dp
        spec.id == "sliders" -> 112.dp
        else -> 72.dp
    }
    Box(
        modifier = modifier
            .height(overrideHeight ?: defaultHeight)
            .prismQsSurface(
                style = prismStyle,
                cornerRadiusDp = prismStyle.config.widgetRadiusDp,
                isActive = false,
                activeImageBrush = null,
                allowGlassBackdrop = true,
            )
            .padding(12.dp),
    ) {
        // Mark inner subtree as inside a glass card so sub-buttons never attach nested double blur.
        CompositionLocalProvider(LocalPrismInsideGlassCard provides true) {
            when (spec.id) {
                "media" -> MediaWidgetContent(state, prismStyle, actions, activeImageBrush, onHaptic)
                "connectivity" -> ConnectivityWidgetContent(state, prismStyle, actions, activeImageBrush, onHaptic)
                "weather" -> WeatherWidgetContent(state, actions, onHaptic)
                "access" -> QuickAccessWidgetContent(state, prismStyle, actions, activeImageBrush, onHaptic)
                "memory" -> MemoryWidgetContent(state, prismStyle, actions, activeImageBrush, onHaptic)
                "sliders" -> SlidersWidgetContent(state, actions, onHaptic)
                else -> WeatherWidgetContent(state, actions, onHaptic)
            }
        }
    }
}

@Composable
private fun MediaWidgetContent(
    state: RisingQsWidgetState,
    prismStyle: PrismQsResolvedStyle,
    actions: RisingQsWidgetActions,
    activeImageBrush: Brush?,
    onHaptic: () -> Unit,
) {
    val titleColor = prismQsContentColor(isActive = false)
    val subColor = titleColor.copy(alpha = 0.72f)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clickable {
                onHaptic()
                actions.onMediaOpen()
            },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                text = state.mediaTitle,
                color = titleColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = state.mediaArtist,
                color = subColor,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetPillButton("⏮", active = false, prismStyle = prismStyle, activeImageBrush = null) {
                onHaptic(); actions.onMediaPrev()
            }
            WidgetPillButton(
                label = if (state.mediaPlaying) "⏸" else "▶",
                active = state.mediaPlaying,
                prismStyle = prismStyle,
                activeImageBrush = activeImageBrush,
            ) {
                onHaptic(); actions.onMediaPlayPause()
            }
            WidgetPillButton("⏭", active = false, prismStyle = prismStyle, activeImageBrush = null) {
                onHaptic(); actions.onMediaNext()
            }
        }
    }
}

@Composable
private fun ConnectivityWidgetContent(
    state: RisingQsWidgetState,
    prismStyle: PrismQsResolvedStyle,
    actions: RisingQsWidgetActions,
    activeImageBrush: Brush?,
    onHaptic: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WidgetChipCell(
                label = state.wifiLabel,
                active = state.wifiActive,
                prismStyle = prismStyle,
                activeImageBrush = activeImageBrush,
                modifier = Modifier.weight(1f).fillMaxSize(),
            ) { onHaptic(); actions.onToggleWifi() }
            WidgetChipCell(
                label = state.cellularLabel,
                active = state.cellularActive,
                prismStyle = prismStyle,
                activeImageBrush = activeImageBrush,
                modifier = Modifier.weight(1f).fillMaxSize(),
            ) { onHaptic(); actions.onToggleCellular() }
        }
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WidgetChipCell(
                label = state.bluetoothLabel,
                active = state.bluetoothActive,
                prismStyle = prismStyle,
                activeImageBrush = activeImageBrush,
                modifier = Modifier.weight(1f).fillMaxSize(),
            ) { onHaptic(); actions.onToggleBluetooth() }
            WidgetChipCell(
                label = "手电筒",
                active = state.torchActive,
                prismStyle = prismStyle,
                activeImageBrush = activeImageBrush,
                modifier = Modifier.weight(1f).fillMaxSize(),
            ) { onHaptic(); actions.onToggleTorch() }
        }
    }
}

@Composable
private fun WeatherWidgetContent(
    state: RisingQsWidgetState,
    actions: RisingQsWidgetActions,
    onHaptic: () -> Unit,
) {
    val titleColor = prismQsContentColor(isActive = false)
    val subColor = titleColor.copy(alpha = 0.72f)
    Row(
        modifier = Modifier
            .fillMaxSize()
            .clickable {
                onHaptic()
                actions.onOpenWeather()
            },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.weatherTemp,
                color = titleColor,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = buildString {
                    append(state.weatherCondition)
                    if (state.weatherCity.isNotBlank()) append(" · ${state.weatherCity}")
                },
                color = subColor,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickAccessWidgetContent(
    state: RisingQsWidgetState,
    prismStyle: PrismQsResolvedStyle,
    actions: RisingQsWidgetActions,
    activeImageBrush: Brush?,
    onHaptic: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WidgetChipCell("清理", false, prismStyle, activeImageBrush, Modifier.weight(1f).fillMaxSize()) {
            onHaptic(); actions.onTrimMemory()
        }
        WidgetChipCell("手电", state.torchActive, prismStyle, activeImageBrush, Modifier.weight(1f).fillMaxSize()) {
            onHaptic(); actions.onToggleTorch()
        }
        WidgetChipCell("工坊", false, prismStyle, activeImageBrush, Modifier.weight(1f).fillMaxSize()) {
            onHaptic(); actions.onOpenQsStudio()
        }
        WidgetChipCell("设置", false, prismStyle, activeImageBrush, Modifier.weight(1f).fillMaxSize()) {
            onHaptic(); actions.onOpenSettings()
        }
    }
}

@Composable
private fun MemoryWidgetContent(
    state: RisingQsWidgetState,
    prismStyle: PrismQsResolvedStyle,
    actions: RisingQsWidgetActions,
    activeImageBrush: Brush?,
    onHaptic: () -> Unit,
) {
    val titleColor = prismQsContentColor(isActive = false)
    val subColor = titleColor.copy(alpha = 0.72f)
    Row(
        modifier = Modifier
            .fillMaxSize()
            .clickable {
                onHaptic()
                actions.onTrimMemory()
            },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "内存状态",
                color = titleColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = state.ramUsedLabel,
                color = subColor,
                fontSize = 11.sp,
            )
        }
        WidgetPillButton("释放", active = true, prismStyle = prismStyle, activeImageBrush = activeImageBrush) {
            onHaptic(); actions.onTrimMemory()
        }
    }
}

@Composable
private fun SlidersWidgetContent(
    state: RisingQsWidgetState,
    actions: RisingQsWidgetActions,
    onHaptic: () -> Unit,
) {
    val fg = prismQsContentColor(isActive = false)
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "☀", color = fg, fontSize = 13.sp)
            Slider(
                value = state.brightnessFraction.coerceIn(0f, 1f),
                onValueChange = { actions.onBrightnessChange(it) },
                onValueChangeFinished = onHaptic,
                modifier = Modifier.weight(1f).height(28.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "♪", color = fg, fontSize = 13.sp)
            Slider(
                value = state.volumeFraction.coerceIn(0f, 1f),
                onValueChange = { actions.onVolumeChange(it) },
                onValueChangeFinished = onHaptic,
                modifier = Modifier.weight(1f).height(28.dp),
            )
        }
    }
}

@Composable
private fun WidgetChipCell(
    label: String,
    active: Boolean,
    prismStyle: PrismQsResolvedStyle,
    activeImageBrush: Brush?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val radius = if (active) prismStyle.config.tileRadiusActiveDp else prismStyle.config.tileRadiusInactiveDp
    val hasImg = active && prismStyle.config.imageFillEnabled && activeImageBrush != null
    val fg = prismQsContentColor(isActive = active, hasImageFill = hasImg)
    Box(
        modifier = modifier
            .prismQsSurface(
                style = prismStyle,
                cornerRadiusDp = (radius - 4).coerceAtLeast(10),
                isActive = active,
                activeImageBrush = activeImageBrush,
                allowGlassBackdrop = false,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WidgetPillButton(
    label: String,
    active: Boolean,
    prismStyle: PrismQsResolvedStyle,
    activeImageBrush: Brush?,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    val glassParams = rememberPrismQsGlassParams()
    val isDark = isSystemInDarkTheme()
    val hasImg = active && prismStyle.config.imageFillEnabled && activeImageBrush != null
    val fg = prismQsContentColor(isActive = active, hasImageFill = hasImg)
    val bgColor = when {
        active && glassParams != null ->
            prismSoftGlassTileFill(MaterialTheme.colorScheme.primary, isActive = true, isDark = isDark)
        active -> MaterialTheme.colorScheme.primary
        glassParams != null ->
            if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
        else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    }
    Box(
        modifier = Modifier
            .clip(shape)
            .then(
                if (hasImg) Modifier.background(activeImageBrush!!)
                else Modifier.background(bgColor),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun RisingQsPagerIndicator(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
    val fg = prismQsContentColor(isActive = false)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { idx ->
            val selected = idx == currentPage
            Box(
                modifier = Modifier
                    .size(width = if (selected) 14.dp else 5.dp, height = 5.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else fg.copy(alpha = 0.30f),
                    ),
            )
        }
    }
}
