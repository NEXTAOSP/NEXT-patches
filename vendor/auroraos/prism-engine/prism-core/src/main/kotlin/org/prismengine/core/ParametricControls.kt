// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private fun shapeForCorner(cornerDp: Float): Shape =
    if (cornerDp < 0f) CircleShape else RoundedCornerShape(cornerDp.coerceAtLeast(0f).dp)

/**
 * Fully parametric switch driven purely by [SwitchRecipe] declarations from `.prism` packs.
 * Renders MD3E, Win10 Mobile angular flat, HyperOS/Miuix elastic stretch, or any future style
 * (e.g. iOS 27) without adding new engine enums.
 */
@Composable
internal fun ParametricSwitch(
    checked: Boolean,
    enabled: Boolean,
    recipe: SwitchRecipe,
    modifier: Modifier = Modifier,
    pressed: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val trackShape = remember(recipe.cornerDp) { shapeForCorner(recipe.cornerDp) }
    val thumbShape = remember(recipe.thumbCornerDp) { shapeForCorner(recipe.thumbCornerDp) }
    val damping = recipe.springDamping.coerceIn(0.3f, 1.2f)
    val stiffness = recipe.springStiffness.coerceIn(120f, 1500f)

    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> colors.primary
            recipe.filledOffTrack -> colors.surfaceContainerHighest
            else -> Color.Transparent
        },
        animationSpec = spring(dampingRatio = damping, stiffness = stiffness),
        label = "param_switch_track",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            checked -> colors.primary
            recipe.filledOffTrack -> colors.outline
            else -> colors.onSurface.copy(alpha = 0.85f)
        },
        animationSpec = spring(dampingRatio = damping, stiffness = stiffness),
        label = "param_switch_border",
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            checked -> colors.onPrimary
            recipe.filledOffTrack -> if (recipe.showCheckGlyph) colors.outline else Color.White
            else -> colors.onSurface.copy(alpha = 0.9f)
        },
        animationSpec = spring(dampingRatio = damping, stiffness = stiffness),
        label = "param_switch_thumb_color",
    )

    val targetThumbW = when {
        pressed -> recipe.thumbPressedWidthDp
        checked -> recipe.thumbWidthDp
        else -> recipe.thumbOffWidthDp
    }.coerceAtLeast(6f)
    val targetThumbH = (if (checked || pressed) recipe.thumbHeightDp else recipe.thumbOffHeightDp).coerceAtLeast(6f)

    val thumbW by animateDpAsState(
        targetValue = targetThumbW.dp,
        animationSpec = spring(dampingRatio = damping, stiffness = stiffness),
        label = "param_switch_thumb_w",
    )
    val thumbH by animateDpAsState(
        targetValue = targetThumbH.dp,
        animationSpec = spring(dampingRatio = damping, stiffness = stiffness),
        label = "param_switch_thumb_h",
    )
    val travel by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = damping, stiffness = stiffness),
        label = "param_switch_travel",
    )

    val trackW = recipe.trackWidthDp.coerceAtLeast(24f).dp
    val trackH = recipe.trackHeightDp.coerceAtLeast(16f).dp
    val pad = recipe.trackPaddingDp.coerceAtLeast(0f).dp
    val maxOffset = (trackW - pad * 2 - thumbW).coerceAtLeast(0.dp)
    val borderMod = if (recipe.borderWidthDp > 0f) {
        Modifier.border(BorderStroke(recipe.borderWidthDp.dp, borderColor), trackShape)
    } else if (recipe.showCheckGlyph && !checked) {
        Modifier.border(BorderStroke(1.5.dp, colors.outline), trackShape)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.42f)
            .size(width = trackW, height = trackH)
            .clip(trackShape)
            .background(trackColor)
            .then(borderMod)
            .padding(horizontal = pad),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = maxOffset * travel)
                .size(width = thumbW, height = thumbH)
                .then(
                    if (recipe.filledOffTrack && recipe.borderWidthDp == 0f) {
                        Modifier.shadow(elevation = 1.5.dp, shape = thumbShape, clip = false)
                    } else {
                        Modifier
                    }
                )
                .clip(thumbShape)
                .background(thumbColor),
            contentAlignment = Alignment.Center,
        ) {
            if (recipe.showCheckGlyph && checked) {
                Text("✓", fontSize = 11.sp, color = colors.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Fully parametric slider driven by [SliderRecipe]. Supports thin rail + thumb (MD3E / Win10)
 * and thick capsule fill with damped expansion (HyperOS / Miuix / iOS).
 */
@Composable
internal fun ParametricSlider(
    node: PrismNode.Slider,
    recipe: SliderRecipe,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val trackShape = remember(recipe.cornerDp) { shapeForCorner(recipe.cornerDp) }
    val thumbShape = remember(recipe.thumbCornerDp) { shapeForCorner(recipe.thumbCornerDp) }
    val damping = recipe.springDamping.coerceIn(0.3f, 1.2f)
    val stiffness = recipe.springStiffness.coerceIn(120f, 1500f)

    val span = (node.range.endInclusive - node.range.start).takeIf { it > 0f } ?: 1f
    val fraction = ((node.value - node.range.start) / span).coerceIn(0f, 1f)
    var widthPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    val latestNode by rememberUpdatedState(node)

    val scaleY by animateFloatAsState(
        targetValue = if (dragging) recipe.pressedScaleY.coerceIn(0.9f, 1.3f) else 1f,
        animationSpec = spring(dampingRatio = damping, stiffness = stiffness),
        label = "param_slider_scale",
    )
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = spring(dampingRatio = damping.coerceAtLeast(0.75f), stiffness = stiffness),
        label = "param_slider_frac",
    )

    fun dispatchPosition(x: Float) {
        val rawFraction = (x / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        val rawValue = latestNode.range.start + rawFraction * span
        val stepped = if (latestNode.steps > 0) {
            val segments = latestNode.steps + 1
            val stepSize = span / segments
            latestNode.range.start + ((rawValue - latestNode.range.start) / stepSize).roundToInt() * stepSize
        } else {
            rawValue
        }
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
    } else {
        Modifier
    }

    val hasExternalThumb = recipe.thumbWidthDp > 0f
    val containerHeight = maxOf(36f, recipe.trackHeightDp + 10f, recipe.thumbHeightDp + 10f).dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight)
            .alpha(if (node.enabled) 1f else 0.42f)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .then(gestureModifier)
            .semantics {
                contentDescription = node.title
                if (node.unit.isNotBlank()) stateDescription = "${(node.value * 100).toInt() / 100f} ${node.unit}"
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(recipe.trackHeightDp.coerceAtLeast(2f).dp)
                .graphicsLayer { this.scaleY = scaleY }
                .clip(trackShape)
                .background(colors.surfaceContainerHighest),
        ) {
            val fillFrac = if (hasExternalThumb) animatedFraction else animatedFraction.coerceIn(0.06f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fillFrac)
                    .clip(trackShape)
                    .background(colors.primary),
            )
        }
        if (hasExternalThumb) {
            val thumbW = recipe.thumbWidthDp.dp
            val thumbH = recipe.thumbHeightDp.coerceAtLeast(8f).dp
            val travelWidth = (maxWidth - thumbW).coerceAtLeast(0.dp)
            Box(
                modifier = Modifier
                    .offset(x = travelWidth * animatedFraction)
                    .size(width = thumbW, height = thumbH)
                    .shadow(elevation = if (recipe.cornerDp == 0f) 0.dp else 2.dp, shape = thumbShape, clip = false)
                    .clip(thumbShape)
                    .background(colors.primary),
            )
        }
    }
}

/** Fully parametric choice dropdown driven by [ChoiceRecipe]. */
@Composable
internal fun ParametricChoiceControl(
    node: PrismNode.Choice,
    appearance: PrismAppearance,
    recipe: ChoiceRecipe,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(node.id) { mutableStateOf(false) }
    val selected = node.options.getOrNull(node.selected).orEmpty()
    val colors = MaterialTheme.colorScheme
    val shape = remember(recipe.cornerDp) { shapeForCorner(recipe.cornerDp) }
    val menuShape = remember(recipe.menuCornerDp) { shapeForCorner(recipe.menuCornerDp) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) recipe.pressedScale.coerceIn(0.9f, 1f) else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "param_choice_scale",
    )

    Box(modifier) {
        Row(
            modifier = Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(shape)
                .background(if (recipe.filledSurface) colors.surfaceContainerHigh else Color.Transparent)
                .then(
                    if (recipe.borderWidthDp > 0f) {
                        Modifier.border(BorderStroke(recipe.borderWidthDp.dp, colors.outline), shape)
                    } else {
                        Modifier
                    }
                )
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    enabled = node.enabled,
                    role = Role.DropdownList,
                ) { expanded = true }
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .semantics {
                    contentDescription = node.title
                    stateDescription = selected
                },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = appearance.text.apply(selected, TextScope.Value),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("▾", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = menuShape,
            containerColor = colors.surfaceContainerHigh,
        ) {
            node.options.forEachIndexed { index, option ->
                val isSelected = index == node.selected
                DropdownMenuItem(
                    text = {
                        Text(
                            text = appearance.text.apply(option, TextScope.Value),
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) colors.primary else colors.onSurface,
                        )
                    },
                    onClick = {
                        expanded = false
                        node.onSelect(index)
                    },
                )
            }
        }
    }
}
