// SPDX-License-Identifier: Apache-2.0
// Expressive motion & component primitives adapted from JustForPixel-ExpressiveLab (MIT License,
// Copyright Er. Mohd Amaan) for PrismEngine Material 3 Expressive baseline.
package org.prismengine.core

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

/**
 * Standardized Material 3 Expressive motion tokens from JustForPixel-ExpressiveLab.
 */
object ExpressiveMotionTokens {
    const val PRESS_SCALE_STANDARD = 0.92f
    const val PRESS_SCALE_FAB = 0.88f
    const val PRESS_SCALE_CARD = 0.96f
    val hapticTap = HapticFeedbackType.TextHandleMove

    fun <T> bouncySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessLow,
    )

    fun <T> gentleSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )
}

/**
 * Resolves Prism icon tokens (both semantic names and legacy Unicode glyphs) to official
 * Material Rounded vector icons so MD3E never falls back to mismatched system-font symbols.
 */
fun resolveMaterialIconVector(raw: String?): ImageVector? {
    val token = raw?.trim().orEmpty()
    if (token.isEmpty()) return null
    return when (token) {
        "←", "arrow_back", "back" -> Icons.AutoMirrored.Rounded.ArrowBack
        "→", "arrow_forward" -> Icons.AutoMirrored.Rounded.ArrowForward
        "⌕", "search" -> Icons.Rounded.Search
        "•••", "more_vert", "more" -> Icons.Rounded.MoreVert
        "◇", "palette", "colors" -> Icons.Rounded.Palette
        "≡", "tune" -> Icons.Rounded.Tune
        "✦", "auto_awesome" -> Icons.Rounded.AutoAwesome
        "◎", "science" -> Icons.Rounded.Science
        "↧", "download" -> Icons.Rounded.Download
        "↥", "upload" -> Icons.Rounded.Upload
        "◈", "check_circle" -> Icons.Rounded.CheckCircle
        "﹗", "error" -> Icons.Rounded.Error
        "▤", "description" -> Icons.Rounded.Description
        "↺", "restart_alt" -> Icons.Rounded.RestartAlt
        "⌁", "⚯", "wifi" -> Icons.Rounded.Wifi
        "◫", "dashboard" -> Icons.Rounded.Dashboard
        "☾", "bedtime" -> Icons.Rounded.Bedtime
        "↗", "bolt" -> Icons.Rounded.Bolt
        "◐", "graphic_eq" -> Icons.Rounded.GraphicEq
        "≋", "category" -> Icons.Rounded.Category
        "◉", "radio_button_checked" -> Icons.Rounded.RadioButtonChecked
        "ⓘ", "info" -> Icons.Rounded.Info
        "⚙", "settings" -> Icons.Rounded.Settings
        "▣", "devices", "smartphone" -> Icons.Rounded.Smartphone
        "home" -> Icons.Rounded.Home
        "sync_alt" -> Icons.Rounded.SyncAlt
        "star" -> Icons.Rounded.Star
        "favorite" -> Icons.Rounded.Favorite
        "delete" -> Icons.Rounded.Delete
        "edit" -> Icons.Rounded.Edit
        "warning" -> Icons.Rounded.Warning
        "lock" -> Icons.Rounded.Lock
        "language" -> Icons.Rounded.Language
        "dark_mode" -> Icons.Rounded.DarkMode
        "light_mode" -> Icons.Rounded.LightMode
        "contrast" -> Icons.Rounded.Contrast
        "water_drop" -> Icons.Rounded.WaterDrop
        "blur_on" -> Icons.Rounded.BlurOn
        "animation" -> Icons.Rounded.Animation
        "text_fields" -> Icons.Rounded.TextFields
        "image" -> Icons.Rounded.Image
        "wallpaper" -> Icons.Rounded.Wallpaper
        "battery_full" -> Icons.Rounded.BatteryFull
        "volume_up" -> Icons.Rounded.VolumeUp
        "power_settings_new" -> Icons.Rounded.PowerSettingsNew
        "nightlight" -> Icons.Rounded.Nightlight
        "speed" -> Icons.Rounded.Speed
        "timer" -> Icons.Rounded.Timer
        "schedule" -> Icons.Rounded.Schedule
        "update" -> Icons.Rounded.Update
        "backup" -> Icons.Rounded.Backup
        "folder" -> Icons.Rounded.Folder
        "save" -> Icons.Rounded.Save
        "add" -> Icons.Rounded.Add
        "close" -> Icons.Rounded.Close
        "check" -> Icons.Rounded.Check
        "chevron_right" -> Icons.Rounded.ChevronRight
        "expand_more" -> Icons.Rounded.ExpandMore
        "•" -> Icons.Rounded.Devices
        else -> null
    }
}

/**
 * Renders a Prism icon token using:
 * 1. Official Material Rounded [ImageVector] (preferred for crisp MD3E consistency),
 * 2. Pack-provided custom icon font codepoint (if the active `.prism` pack overrides `iconFont`),
 * 3. Legacy glyph text fallback.
 */
@Composable
fun PrismIconGlyph(
    raw: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null,
) {
    val token = raw?.trim().orEmpty()
    if (token.isEmpty()) return
    val spec = LocalPrismIconSpec.current
    val customCodepoint = spec.codepoints[token]
    val useCustomFont = customCodepoint != null && spec.fontFamily != null
    val vector = resolveMaterialIconVector(token)
    when {
        vector != null && !useCustomFont -> {
            Icon(
                imageVector = vector,
                contentDescription = contentDescription,
                tint = tint,
                modifier = modifier.size(size),
            )
        }
        else -> {
            val resolved = resolvePrismIcon(token) ?: return
            Text(
                text = resolved.text,
                modifier = modifier,
                fontSize = size.value.sp,
                color = tint,
                maxLines = 1,
                fontFamily = resolved.fontFamily,
            )
        }
    }
}

/**
 * Official Material 3 Expressive Loading Indicator (35-shape morphing polygon loader).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier.size(48.dp),
    color: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        LoadingIndicator(color = color)
    }
}

/**
 * Official Material 3 Expressive Wavy Linear Progress Bar.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveWavyProgress(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    LinearWavyProgressIndicator(
        progress = progress,
        modifier = modifier.fillMaxWidth(),
        color = color,
        trackColor = trackColor,
    )
}

/**
 * Material 3 Expressive Wavy Slider from JustForPixel-ExpressiveLab:
 * thick track + vertical capsule handle on drag + dynamic track gap + end stop dot.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveWavySlider(
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    activeTrackColor: Color = MaterialTheme.colorScheme.primary,
    inactiveTrackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    thumbColor: Color = MaterialTheme.colorScheme.primary,
    isPlaying: Boolean = true,
    strokeWidth: Dp = 6.dp,
    thumbRadius: Dp = 8.dp,
    wavelength: Dp = WavyProgressIndicatorDefaults.LinearDeterminateWavelength,
    waveSpeed: Dp = WavyProgressIndicatorDefaults.LinearDeterminateWavelength / 2.5f,
    thumbLineHeightWhenInteracting: Dp = 28.dp,
    semanticsLabel: String? = null,
) {
    val density = LocalDensity.current
    val strokeWidthPx = with(density) { strokeWidth.toPx() }
    val thumbRadiusPx = with(density) { thumbRadius.toPx() }
    val thumbLineHeightPx = with(density) { thumbLineHeightWhenInteracting.toPx() }
    val stroke = remember(strokeWidthPx) { Stroke(width = strokeWidthPx, cap = StrokeCap.Round) }

    val normalizedValueState = remember(valueRange) {
        derivedStateOf {
            val v = value()
            if (valueRange.endInclusive == valueRange.start) 0f
            else ((v - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
        }
    }
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    var isPointerSeeking by remember { mutableStateOf(false) }

    val thumbInteractionFraction by animateFloatAsState(
        targetValue = if (isPointerSeeking) 1f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "ThumbInteractionAnim",
    )
    val animatedAmplitude by animateFloatAsState(
        targetValue = if (enabled && isPlaying && !isPointerSeeking) 1f else 0f,
        animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "AmplitudeAnim",
    )
    val dynamicGapSize = remember {
        derivedStateOf {
            val idleGap = 6.dp
            val draggingGap = thumbRadius + 2.dp
            idleGap + (draggingGap - idleGap) * thumbInteractionFraction
        }
    }
    val renderedNormalizedProgress = remember { mutableFloatStateOf(normalizedValueState.value) }

    LaunchedEffect(isPointerSeeking, enabled) {
        snapshotFlow { normalizedValueState.value }.collect { target ->
            if (!enabled || isPointerSeeking) {
                renderedNormalizedProgress.floatValue = target
                return@collect
            }
            val start = renderedNormalizedProgress.floatValue
            if (abs(start - target) > 0.15f) {
                renderedNormalizedProgress.floatValue = target
                return@collect
            }
            var startFrameNanos = 0L
            val durationNanos = 120_000_000L
            while (isActive) {
                val frameNanos = withFrameNanos { it }
                if (startFrameNanos == 0L) startFrameNanos = frameNanos
                val fraction = ((frameNanos - startFrameNanos).coerceAtLeast(0L).toDouble() / durationNanos)
                    .toFloat().coerceIn(0f, 1f)
                renderedNormalizedProgress.floatValue = start + (target - start) * fraction
                if (fraction >= 1f) break
            }
            renderedNormalizedProgress.floatValue = target
        }
    }

    val containerHeight = max(WavyProgressIndicatorDefaults.LinearContainerHeight, thumbLineHeightWhenInteracting)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight)
            .clearAndSetSemantics {
                if (!semanticsLabel.isNullOrBlank()) contentDescription = semanticsLabel
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value(),
                    range = valueRange.start..valueRange.endInclusive,
                    steps = 0,
                )
                if (enabled) {
                    setProgress { requested ->
                        val coerced = requested.coerceIn(valueRange.start, valueRange.endInclusive)
                        latestOnValueChange(coerced)
                        latestOnValueChangeFinished?.invoke()
                        true
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        LinearWavyProgressIndicator(
            progress = { renderedNormalizedProgress.floatValue },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = thumbRadius)
                .clearAndSetSemantics { },
            color = activeTrackColor,
            trackColor = inactiveTrackColor,
            stroke = stroke,
            trackStroke = stroke,
            gapSize = dynamicGapSize.value * 2f,
            stopSize = 4.dp,
            amplitude = { p -> if (p > 0f) animatedAmplitude else 0f },
            wavelength = wavelength,
            waveSpeed = waveSpeed,
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val edgePaddingPx = thumbRadiusPx.coerceIn(0f, size.width / 2f)
            val trackWidth = (size.width - edgePaddingPx * 2f).coerceAtLeast(0f)
            val thumbY = size.height / 2f
            val renderedProgress = renderedNormalizedProgress.floatValue
            val currentWidth = thumbRadiusPx * 0.75f + (strokeWidthPx * 0.9f - thumbRadiusPx * 0.75f) * thumbInteractionFraction
            val currentHeight = (thumbLineHeightPx * 0.78f) + (thumbLineHeightPx * 0.22f) * thumbInteractionFraction
            val thumbX = (edgePaddingPx + trackWidth * renderedProgress)
                .coerceIn(currentWidth / 2f, size.width - currentWidth / 2f)
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(thumbX - currentWidth / 2f, thumbY - currentHeight / 2f),
                size = Size(currentWidth, currentHeight),
                cornerRadius = CornerRadius(currentWidth / 2f),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(enabled, valueRange, thumbRadiusPx) {
                    if (!enabled) return@pointerInput
                    fun valueForX(rawX: Float): Float {
                        val edgePadding = thumbRadiusPx.coerceIn(0f, size.width / 2f)
                        val trackWidth = (size.width - edgePadding * 2f).coerceAtLeast(1f)
                        val normalized = ((rawX - edgePadding) / trackWidth).coerceIn(0f, 1f)
                        return valueRange.start + normalized * (valueRange.endInclusive - valueRange.start)
                    }
                    awaitEachGesture {
                        try {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            isPointerSeeking = true
                            down.consume()
                            latestOnValueChange(valueForX(down.position.x))
                            var pointerId = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId }
                                    ?: event.changes.firstOrNull { it.pressed }
                                    ?: break
                                pointerId = change.id
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                if (change.position != change.previousPosition) {
                                    change.consume()
                                    latestOnValueChange(valueForX(change.position.x))
                                }
                            }
                            latestOnValueChangeFinished?.invoke()
                        } finally {
                            isPointerSeeking = false
                        }
                    }
                },
        )
    }
}

/**
 * Interactive Segmented Button Group from JustForPixel-ExpressiveLab:
 * separated pill items with elastic neighbor-push weight physics and selected corner morphing.
 */
@Composable
fun ExpressiveToggleSegmentRow(
    options: List<String>,
    selectedIndex: Int,
    onOptionSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var lastClickedIndex by remember { mutableStateOf<Int?>(null) }
    var clickTrigger by remember { mutableStateOf(0) }
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(lastClickedIndex, clickTrigger) {
        if (lastClickedIndex != null) {
            delay(300L)
            lastClickedIndex = null
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surfaceContainerHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, title ->
            val active = index == selectedIndex
            val targetWeight = when {
                lastClickedIndex == index -> 1.30f
                lastClickedIndex != null -> 0.70f
                active -> 1.15f
                else -> 0.90f
            }
            val weightAnim by animateFloatAsState(
                targetValue = targetWeight,
                animationSpec = ExpressiveMotionTokens.bouncySpring(),
                label = "SegmentWeightPushAnim",
            )
            val cornerRadius by animateDpAsState(
                targetValue = if (active) 12.dp else 22.dp,
                animationSpec = ExpressiveMotionTokens.bouncySpring(),
                label = "SegmentCornerMorph",
            )
            val bgColor by animateColorAsState(
                targetValue = if (active) colors.primary else colors.surfaceBright,
                animationSpec = tween(200),
                label = "SegmentBgColor",
            )
            val textColor = if (active) colors.onPrimary else colors.onSurfaceVariant

            Box(
                modifier = Modifier
                    .weight(weightAnim)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(bgColor)
                    .clickable(enabled = enabled) {
                        lastClickedIndex = index
                        clickTrigger++
                        haptic.performHapticFeedback(ExpressiveMotionTokens.hapticTap)
                        onOptionSelected(index)
                    }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    color = textColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Centered Material 3 Expressive Floating Capsule Bottom Bar from JustForPixel-ExpressiveLab:
 * bouncy press scale (0.86f) + corner morphing (25dp -> 12dp) + official rounded vector icons.
 */
@Composable
fun ExpressiveFloatingCapsuleBar(
    sections: List<PrismSection>,
    selectedIndex: Int,
    appearance: PrismAppearance,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = colors.surfaceContainerHighest,
            shadowElevation = 8.dp,
            tonalElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 6.dp, vertical = 5.dp)
                    .height(52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                sections.forEachIndexed { index, section ->
                    val selected = index == selectedIndex
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = if (pressed) 0.86f else 1.0f,
                        animationSpec = ExpressiveMotionTokens.bouncySpring(),
                        label = "NavItemScaleAnim",
                    )
                    val cornerRadius by animateDpAsState(
                        targetValue = if (pressed) 12.dp else 26.dp,
                        animationSpec = ExpressiveMotionTokens.bouncySpring(),
                        label = "NavItemCornerMorphAnim",
                    )
                    val bgColor by animateColorAsState(
                        targetValue = if (selected) colors.primaryContainer else Color.Transparent,
                        animationSpec = tween(140),
                        label = "NavItemBgColor",
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        animationSpec = tween(140),
                        label = "NavItemContentColor",
                    )
                    val label = appearance.text.apply(section.title, TextScope.Section)
                    val compact = sections.size >= 4

                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                clip = true
                                shape = RoundedCornerShape(cornerRadius)
                            }
                            .background(bgColor)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    haptic.performHapticFeedback(ExpressiveMotionTokens.hapticTap)
                                    onSelectIndex(index)
                                },
                            )
                            .padding(horizontal = if (selected) 16.dp else 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            PrismIconGlyph(
                                raw = section.icon.ifBlank { "•" },
                                size = 20.dp,
                                tint = contentColor,
                            )
                            AnimatedVisibility(
                                visible = selected || !compact,
                                enter = fadeIn(tween(120)) + expandHorizontally(tween(140)),
                                exit = fadeOut(tween(100)) + shrinkHorizontally(tween(120)),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = contentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
