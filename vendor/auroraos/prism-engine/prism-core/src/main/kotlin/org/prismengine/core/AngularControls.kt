// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

@Composable
internal fun AngularSwitch(
    checked: Boolean,
    enabled: Boolean,
    appearance: PrismAppearance,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(appearance.corner.dp)
    val thumbProgress by animateFloatAsState(if (checked) 1f else 0f, tween(140))
    val borderColor = if (checked) colors.primary else colors.onSurface.copy(alpha = if (enabled) 0.85f else 0.35f)
    val trackFill = if (checked) colors.primary else Color.Transparent
    val thumbColor = if (checked) colors.onPrimary else colors.onSurface.copy(alpha = if (enabled) 0.9f else 0.35f)
    Box(
        modifier = modifier
            .size(width = 48.dp, height = 22.dp)
            .clip(shape)
            .background(trackFill)
            .border(BorderStroke(2.dp, borderColor), shape)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .width(12.dp)
                .offset(x = (28f * thumbProgress).dp)
                .background(thumbColor, shape),
        )
    }
}

@Composable
internal fun AngularSlider(
    node: PrismNode.Slider,
    appearance: PrismAppearance,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(appearance.corner.dp)
    val span = (node.range.endInclusive - node.range.start).takeIf { it > 0f } ?: 1f
    val fraction = ((node.value - node.range.start) / span).coerceIn(0f, 1f)
    var widthPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    val latestNode by rememberUpdatedState(node)

    fun dispatchPosition(x: Float) {
        val rawFraction = (x / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        val rawValue = latestNode.range.start + rawFraction * span
        val stepped = if (latestNode.steps > 0) {
            val segments = latestNode.steps + 1
            val stepSize = span / segments
            latestNode.range.start + ((rawValue - latestNode.range.start) / stepSize).roundToInt() * stepSize
        } else rawValue
        latestNode.onChange(stepped.coerceIn(latestNode.range.start, latestNode.range.endInclusive))
    }

    val gestureModifier = if (node.enabled) {
        Modifier.pointerInput(node.id) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                dragging = true
                dispatchPosition(down.position.x)
                try {
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            change.consume()
                            dispatchPosition(change.position.x)
                        }
                    } while (change.pressed)
                } finally {
                    dragging = false
                    latestNode.onFinished?.invoke()
                }
            }
        }
    } else Modifier

    val thumbWidth = if (dragging) 10.dp else 8.dp
    val thumbHeight = if (dragging) 26.dp else 22.dp
    val alpha = if (node.enabled) 1f else 0.38f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .then(gestureModifier)
            .semantics(mergeDescendants = true) {
                contentDescription = node.title
                if (node.unit.isNotBlank()) stateDescription = "${(node.value * 100).toInt() / 100f} ${node.unit}".trimEnd()
                progressBarRangeInfo = ProgressBarRangeInfo(node.value, node.range, node.steps)
                if (node.enabled) {
                    setProgress { target ->
                        node.onChange(target.coerceIn(node.range.start, node.range.endInclusive))
                        node.onFinished?.invoke()
                        true
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(colors.onSurface.copy(alpha = 0.28f * alpha), shape),
        )
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(4.dp)
                .background(colors.primary.copy(alpha = alpha), shape),
        )
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            val travel = (maxWidth - thumbWidth).coerceAtLeast(0.dp)
            Box(
                Modifier
                    .offset(x = travel * fraction)
                    .size(width = thumbWidth, height = thumbHeight)
                    .background(if (dragging) colors.onBackground else colors.primary.copy(alpha = alpha), shape),
            )
        }
    }
}

@Composable
internal fun AngularChoiceControl(
    node: PrismNode.Choice,
    appearance: PrismAppearance,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(node.id) { mutableStateOf(false) }
    val selected = node.options.getOrNull(node.selected).orEmpty()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(appearance.corner.dp)
    val borderColor = if (expanded) colors.primary else colors.onSurface.copy(alpha = if (node.enabled) 0.72f else 0.3f)

    Box(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(shape)
                .background(colors.background.copy(alpha = 0.7f))
                .border(BorderStroke(2.dp, borderColor), shape)
                .clickable(enabled = node.enabled, role = Role.DropdownList) { expanded = true }
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics {
                    contentDescription = node.title
                    stateDescription = selected
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                appearance.text.apply(selected, TextScope.Value),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onBackground.copy(alpha = if (node.enabled) 1f else 0.4f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "▾",
                color = borderColor,
                fontSize = 16.sp,
                maxLines = 1,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = shape,
            containerColor = colors.background,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(2.dp, colors.primary),
        ) {
            Column(Modifier.selectableGroup().widthIn(min = 180.dp)) {
                node.options.forEachIndexed { index, option ->
                    val isSelected = index == node.selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .background(if (isSelected) colors.primary else Color.Transparent)
                            .selectable(isSelected, role = Role.RadioButton, onClick = {
                                expanded = false
                                node.onSelect(index)
                            })
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            appearance.text.apply(option, TextScope.Value),
                            color = if (isSelected) colors.onPrimary else colors.onBackground,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AngularActionButton(
    text: String,
    onClick: () -> Unit,
    appearance: PrismAppearance,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(appearance.corner.dp)
    val fill = if (primary) colors.primary else Color.Transparent
    val border = if (primary) colors.primary else colors.onBackground.copy(alpha = if (enabled) 0.85f else 0.35f)
    val labelColor = if (primary) colors.onPrimary else colors.onBackground.copy(alpha = if (enabled) 1f else 0.4f)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(fill)
            .border(BorderStroke(2.dp, border), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            appearance.text.apply(text, TextScope.Button),
            color = labelColor,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun FullBleedBandOverlay(
    overlay: PrismOverlay,
    recipe: LayoutRecipe,
    appearance: PrismAppearance,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(appearance.corner.dp)
    val dismiss = when (overlay) {
        is PrismOverlay.Dialog -> overlay.onDismiss
        is PrismOverlay.Sheet -> overlay.onDismiss
        is PrismOverlay.Menu -> overlay.onDismiss
        is PrismOverlay.TextInput -> overlay.onDismiss
    }
    val bandAlignment = when (overlay) {
        is PrismOverlay.Sheet, is PrismOverlay.Menu -> Alignment.BottomCenter
        is PrismOverlay.Dialog, is PrismOverlay.TextInput -> Alignment.TopCenter
    }
    val isBottom = bandAlignment == Alignment.BottomCenter
    val reveal = remember(overlay) { Animatable(0f) }
    LaunchedEffect(overlay) {
        reveal.animateTo(1f, tween(250, easing = CubicBezierEasing(0.1f, 0.9f, 0.2f, 1f)))
    }

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.66f * reveal.value))
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = dismiss,
                ),
            contentAlignment = bandAlignment,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = reveal.value
                        alpha = 0.25f + 0.75f * p
                        translationY = (if (isBottom) 72.dp.toPx() else -56.dp.toPx()) * (1f - p)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .background(colors.background, shape),
            ) {
                Box(Modifier.fillMaxWidth().height(2.dp).background(colors.primary))
                when (overlay) {
                    is PrismOverlay.Dialog -> {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 22.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                appearance.text.apply(overlay.title, TextScope.Title),
                                fontSize = 24.sp,
                                fontWeight = FontWeight(appearance.headingWeight),
                                color = colors.onBackground,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                appearance.text.apply(overlay.message, TextScope.Subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onBackground.copy(alpha = 0.86f),
                            )
                            Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AngularActionButton(
                                    text = "关闭",
                                    onClick = overlay.onDismiss,
                                    appearance = appearance,
                                    primary = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    is PrismOverlay.TextInput -> {
                        var text by rememberSaveable(overlay.title) { mutableStateOf(overlay.value) }
                        val interaction = remember { MutableInteractionSource() }
                        val focused by interaction.collectIsFocusedAsState()
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 22.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                appearance.text.apply(overlay.title, TextScope.Title),
                                fontSize = 24.sp,
                                fontWeight = FontWeight(appearance.headingWeight),
                                color = colors.onBackground,
                                modifier = Modifier.semantics { heading() },
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .background(colors.surface, shape)
                                    .border(
                                        BorderStroke(2.dp, if (focused) colors.primary else colors.onBackground.copy(alpha = 0.72f)),
                                        shape,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                BasicTextField(
                                    value = text,
                                    onValueChange = { if (it.length <= 120) text = it },
                                    singleLine = true,
                                    interactionSource = interaction,
                                    textStyle = TextStyle(color = colors.onSurface, fontSize = 16.sp),
                                    cursorBrush = SolidColor(colors.primary),
                                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = overlay.title },
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AngularActionButton(
                                    text = "保存",
                                    onClick = { overlay.onSave(text) },
                                    appearance = appearance,
                                    primary = true,
                                    modifier = Modifier.weight(1f),
                                )
                                AngularActionButton(
                                    text = "取消",
                                    onClick = overlay.onDismiss,
                                    appearance = appearance,
                                    primary = false,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    is PrismOverlay.Sheet -> {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 520.dp)
                                .navigationBarsPadding()
                                .padding(top = 18.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                appearance.text.apply(overlay.title, TextScope.Title),
                                fontSize = 24.sp,
                                fontWeight = FontWeight(appearance.headingWeight),
                                color = colors.onBackground,
                                modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() },
                            )
                            RenderSection(
                                PrismSection("overlay", overlay.title, "", listOf(overlay.collection)),
                                recipe, appearance, ExpressiveEffects, Modifier.weight(1f, fill = false),
                            )
                            AngularActionButton(
                                text = "关闭",
                                onClick = overlay.onDismiss,
                                appearance = appearance,
                                primary = false,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            )
                        }
                    }

                    is PrismOverlay.Menu -> {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .heightIn(max = 520.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                appearance.text.apply(overlay.title, TextScope.Title),
                                fontSize = 22.sp,
                                fontWeight = FontWeight(appearance.headingWeight),
                                color = colors.onBackground,
                                modifier = Modifier.semantics { heading() },
                            )
                            overlay.actions.forEach { action ->
                                AngularActionButton(
                                    text = action.title,
                                    onClick = action.invoke,
                                    appearance = appearance,
                                    primary = false,
                                    enabled = action.enabled,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(2.dp).background(colors.primary))
            }
        }
    }
}
