// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

data class NodePosition(val index: Int, val count: Int, val row: Int, val column: Int)

interface PageProgress {
    fun offset(): Float
    fun departing(): Boolean
}

interface RecipeEffects {
    val clipsShape: Boolean get() = false

    @Composable
    fun Modifier.transform(
        node: PrismNode, placement: NodePosition, progress: PageProgress?, interaction: MutableInteractionSource?,
    ): Modifier = this

    @Composable
    fun Tile(
        node: PrismNode, position: NodePosition, front: @Composable () -> Unit, back: @Composable () -> Unit,
    ) = front()
}

object ExpressiveEffects : RecipeEffects {
    @Composable
    override fun Modifier.transform(
        node: PrismNode, placement: NodePosition, progress: PageProgress?, interaction: MutableInteractionSource?,
    ): Modifier {
        if (interaction == null) return this
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) .98f else 1f, spring(dampingRatio = .6f, stiffness = 450f))
        return graphicsLayer { scaleX = scale; scaleY = scale }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SemanticNode(
    node: PrismNode, tree: SlotTree, appearance: PrismAppearance, modifier: Modifier,
    position: NodePosition, progress: PageProgress?, effects: RecipeEffects,
    tile: Boolean = false, shape: RoundedCornerShape = RoundedCornerShape(appearance.corner.dp),
    controlStyle: ControlStyle = ControlStyle.Expressive,
) {
    val interaction = if (node is PrismNode.Action || node is PrismNode.Toggle) remember { MutableInteractionSource() } else null
    val checked = (node as? PrismNode.Toggle)?.checked == true
    val colors = MaterialTheme.colorScheme
    val rootFill = (tree as? SlotTree.Branch)?.fill ?: SlotFill.None
    val background = slotColor(rootFill, checked, colors) ?: if (tile) colors.surface else Color.Transparent
    val content = when (rootFill) {
        SlotFill.Accent -> colors.onPrimary
        SlotFill.CheckedAccent -> if (checked) colors.onPrimary else colors.onSurface
        else -> colors.onSurface
    }
    val actions = remember(node) {
        (node as? PrismNode.Toggle)?.onSecondaryDetail?.let { detail ->
            listOf(CustomAccessibilityAction("详情") { detail(); true })
        }.orEmpty()
    }
    val transform = with(effects) { modifier.transform(node, position, progress, interaction) }
    val base = transform.then(if (effects.clipsShape) Modifier else Modifier.clip(shape))
        .background(background).heightIn(min = 48.dp)
    val semanticModifier = when (node) {
        is PrismNode.Action -> base.clickable(
            interactionSource = interaction, indication = ripple(), enabled = node.enabled,
            role = Role.Button, onClick = node.invoke,
        )
        is PrismNode.Toggle -> base.toggleable(
            value = node.checked, enabled = node.enabled, role = Role.Switch,
            interactionSource = interaction, indication = ripple(), onValueChange = node.onChange,
        ).semantics {
            if (actions.isNotEmpty()) customActions = actions
        }
        else -> base
    }
    val merge = node.kind != NodeKind.Slider && node.kind != NodeKind.Choice
    CompositionLocalProvider(LocalContentColor provides content) {
        Box(semanticModifier.semantics(mergeDescendants = merge) {
            traversalIndex = position.index.toFloat()
            if (merge) {
                contentDescription = node.title
                val metric = node.liveTile?.metric
                val value = node.displayValue()
                stateDescription = when {
                    node is PrismNode.Toggle -> if (node.checked) "已开启" else "已关闭"
                    value != null -> value
                    else -> metric.orEmpty()
                }
                if (node.label.subtitle != null) contentDescription = "${node.title}，${node.label.subtitle}"
            }
        }) {
            val front: @Composable () -> Unit = {
                RenderSlot(
                    tree, node, appearance, controlStyle,
                    Modifier.fillMaxWidth().then(if (tile) Modifier.fillMaxHeight() else Modifier), true,
                )
            }
            val metric = node.liveTile?.metric
            if (tile && !metric.isNullOrBlank()) {
                effects.Tile(node, position, front) {
                    Column(
                        Modifier.fillMaxSize().padding(12.dp).clearAndSetSemantics {},
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(appearance.text.apply(node.title, TextScope.Title), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(appearance.text.apply(metric, TextScope.Value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    }
                }
            } else front()
        }
    }
}

@Composable
private fun RenderSlot(
    slot: SlotTree, node: PrismNode, appearance: PrismAppearance, controlStyle: ControlStyle,
    modifier: Modifier, root: Boolean = false,
) {
    if (slot is SlotTree.Leaf) {
        SemanticLeaf(slot, node, appearance, controlStyle, modifier)
        return
    }
    slot as SlotTree.Branch
    val checked = (node as? PrismNode.Toggle)?.checked == true
    val colors = MaterialTheme.colorScheme
    val fill = if (root) null else slotColor(slot.fill, checked, colors)
    val box = modifier.then(if (fill != null) Modifier.background(fill) else Modifier).padding(slot.padding.dp)
    when (slot.container) {
        SlotContainer.Row -> Row(box, horizontalArrangement = Arrangement.spacedBy(slot.gap.dp), verticalAlignment = Alignment.CenterVertically) {
            slot.children.forEach { child ->
                RenderSlot(child, node, appearance, controlStyle, if (child.weight > 0f) Modifier.weight(child.weight) else Modifier)
            }
        }
        SlotContainer.Column -> Column(box, verticalArrangement = Arrangement.spacedBy(slot.gap.dp)) {
            slot.children.forEach { child ->
                RenderSlot(child, node, appearance, controlStyle, if (child.weight > 0f) Modifier.weight(child.weight) else Modifier)
            }
        }
        SlotContainer.Box, SlotContainer.LayeredTile -> Box(box) {
            slot.children.forEach { child ->
                RenderSlot(child, node, appearance, controlStyle, Modifier.align(child.alignment.composeAlignment()))
            }
        }
    }
}

private fun SlotAlignment.composeAlignment(): Alignment = when (this) {
    SlotAlignment.TopStart -> Alignment.TopStart
    SlotAlignment.TopEnd -> Alignment.TopEnd
    SlotAlignment.Center -> Alignment.Center
    SlotAlignment.BottomStart -> Alignment.BottomStart
    SlotAlignment.BottomEnd -> Alignment.BottomEnd
}

private fun slotColor(fill: SlotFill, checked: Boolean, colors: ColorScheme): Color? = when (fill) {
    SlotFill.None -> null
    SlotFill.Surface -> colors.surface
    SlotFill.Accent -> colors.primary
    SlotFill.CheckedAccent -> if (checked) colors.primary else colors.surface
}

@Composable
private fun SemanticLeaf(
    slot: SlotTree.Leaf, node: PrismNode, appearance: PrismAppearance, controlStyle: ControlStyle, modifier: Modifier,
) {
    val contentModifier = if (node.kind == NodeKind.Slider || node.kind == NodeKind.Choice) modifier
        else modifier.clearAndSetSemantics {}
    val style = when (slot.slot) {
        SlotKind.Title -> MaterialTheme.typography.titleSmall
        SlotKind.Subtitle -> MaterialTheme.typography.bodySmall
        SlotKind.Value, SlotKind.Metric, SlotKind.Badge -> MaterialTheme.typography.labelMedium
        else -> MaterialTheme.typography.bodyMedium
    }
    when (slot.slot) {
        SlotKind.Icon -> node.label.icon?.let {
            Text(it, contentModifier, fontSize = (if (slot.size > 0f) slot.size else 22f).sp, maxLines = 1)
        }
        SlotKind.Title -> Text(appearance.text.apply(node.title, TextScope.Title), contentModifier, style = style, maxLines = slot.maxLines, overflow = TextOverflow.Ellipsis)
        SlotKind.Subtitle -> node.label.subtitle?.let {
            Text(appearance.text.apply(it, TextScope.Subtitle), contentModifier, style = style, maxLines = slot.maxLines, overflow = TextOverflow.Ellipsis)
        }
        SlotKind.Value -> node.displayValue()?.let {
            Text(appearance.text.apply(it, TextScope.Value), contentModifier, style = style, maxLines = slot.maxLines, overflow = TextOverflow.Ellipsis)
        }
        SlotKind.Metric -> node.liveTile?.metric?.let {
            Text(appearance.text.apply(it, TextScope.Value), contentModifier, style = style, maxLines = slot.maxLines, overflow = TextOverflow.Ellipsis)
        }
        SlotKind.Badge -> (node as? PrismNode.Toggle)?.let {
            Text(appearance.text.apply(if (it.checked) "开" else "关", TextScope.Value), contentModifier, style = style, maxLines = 1)
        }
        SlotKind.Control -> when (node) {
            is PrismNode.Toggle -> when (controlStyle) {
                ControlStyle.AngularFlat -> AngularSwitch(node.checked, node.enabled, appearance, contentModifier)
                ControlStyle.Expressive -> Switch(node.checked, null, contentModifier, enabled = node.enabled, thumbContent = {
                    if (node.checked) Text("✓", fontSize = 11.sp)
                })
            }
            is PrismNode.Slider -> when (controlStyle) {
                ControlStyle.AngularFlat -> AngularSlider(node, appearance, modifier)
                ControlStyle.Expressive -> Slider(
                    node.value, node.onChange, modifier.semantics {
                        contentDescription = node.title
                        if (node.unit.isNotBlank()) stateDescription = node.displayValue().orEmpty()
                    },
                    enabled = node.enabled, valueRange = node.range, steps = node.steps,
                    onValueChangeFinished = node.onFinished,
                )
            }
            is PrismNode.Choice -> when (controlStyle) {
                ControlStyle.AngularFlat -> AngularChoiceControl(node, appearance, modifier)
                ControlStyle.Expressive -> ChoiceControl(node, appearance, modifier)
            }
            else -> Unit
        }
    }
}

private fun PrismNode.displayValue(): String? = when (this) {
    is PrismNode.Action -> value
    is PrismNode.Metric -> value
    is PrismNode.Slider -> "${(value * 100).toInt() / 100f} $unit".trimEnd()
    is PrismNode.Choice -> options.getOrNull(selected)
    is PrismNode.Toggle -> null
}

@Composable
private fun ChoiceControl(node: PrismNode.Choice, appearance: PrismAppearance, modifier: Modifier) {
    var expanded by rememberSaveable(node.id) { mutableStateOf(false) }
    val selected = node.options.getOrNull(node.selected).orEmpty()
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true }, enabled = node.enabled,
            modifier = Modifier.semantics { contentDescription = node.title; stateDescription = selected },
        ) { Text(appearance.text.apply(selected, TextScope.Value), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Column(Modifier.selectableGroup()) {
                node.options.forEachIndexed { index, option ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(index == node.selected, role = Role.RadioButton, onClick = {
                                expanded = false
                                node.onSelect(index)
                            }).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { Text(appearance.text.apply(option, TextScope.Value)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SemanticOverlay(overlay: PrismOverlay?, recipe: LayoutRecipe, appearance: PrismAppearance) {
    if (overlay == null) return
    if (recipe.overlays == OverlayStyle.FullBleedBand) {
        FullBleedBandOverlay(overlay, recipe, appearance)
        return
    }
    when (overlay) {
        is PrismOverlay.Dialog -> AlertDialog(
            onDismissRequest = overlay.onDismiss, title = { Text(appearance.text.apply(overlay.title, TextScope.Title)) },
            text = { Text(appearance.text.apply(overlay.message, TextScope.Subtitle)) },
            confirmButton = { TextButton(onClick = overlay.onDismiss) { Text(appearance.text.apply("关闭", TextScope.Button)) } },
        )
        is PrismOverlay.Sheet -> ModalBottomSheet(onDismissRequest = overlay.onDismiss) {
            Text(appearance.text.apply(overlay.title, TextScope.Title), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.headlineSmall)
            RenderSection(
                PrismSection("overlay", overlay.title, "", listOf(overlay.collection)),
                recipe, appearance, ExpressiveEffects, Modifier.weight(1f, fill = false),
            )
        }
        is PrismOverlay.Menu -> Dialog(onDismissRequest = overlay.onDismiss) {
            Surface(shape = RoundedCornerShape(appearance.corner.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(appearance.text.apply(overlay.title, TextScope.Title), Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
                    overlay.actions.forEachIndexed { index, action ->
                        SemanticNode(action, recipe.slots.getValue(action.kind), appearance, Modifier.fillMaxWidth(),
                            NodePosition(index, overlay.actions.size, index, 0), null, ExpressiveEffects, controlStyle = recipe.controls)
                    }
                }
            }
        }
        is PrismOverlay.TextInput -> {
            var text by rememberSaveable(overlay.title) { mutableStateOf(overlay.value) }
            AlertDialog(
                onDismissRequest = overlay.onDismiss, title = { Text(appearance.text.apply(overlay.title, TextScope.Title)) },
                text = { OutlinedTextField(text, { if (it.length <= 120) text = it }, singleLine = true, label = { Text(appearance.text.apply(overlay.title, TextScope.Title)) }) },
                confirmButton = { TextButton(onClick = { overlay.onSave(text) }) { Text(appearance.text.apply("保存", TextScope.Button)) } },
                dismissButton = { TextButton(onClick = overlay.onDismiss) { Text(appearance.text.apply("取消", TextScope.Button)) } },
            )
        }
    }
}
