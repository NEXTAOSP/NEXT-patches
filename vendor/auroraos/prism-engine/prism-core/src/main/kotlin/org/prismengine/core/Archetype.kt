// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier

enum class ShellTopology { BottomBar, FloatingCapsule, PanoramaPivot }
enum class CollectionTopology { GroupedCards, VerticalList, TileGrid }
enum class ControlStyle { Expressive, AngularFlat }
enum class OverlayStyle { Expressive, FullBleedBand }
enum class SlotKind { Icon, Title, Subtitle, Value, Control, Metric, Badge }
enum class SlotContainer { Row, Column, Box, LayeredTile }
enum class SlotAlignment { TopStart, TopEnd, Center, BottomStart, BottomEnd }
enum class SlotFill { None, Surface, Accent, CheckedAccent }

@Immutable
sealed interface SlotTree {
    val alignment: SlotAlignment
    val weight: Float

    data class Leaf(
        val slot: SlotKind,
        override val alignment: SlotAlignment = SlotAlignment.TopStart,
        override val weight: Float = 0f,
        val size: Float = 0f,
        val maxLines: Int = 2,
    ) : SlotTree

    data class Branch(
        val container: SlotContainer,
        val children: List<SlotTree>,
        override val alignment: SlotAlignment = SlotAlignment.TopStart,
        override val weight: Float = 0f,
        val padding: Float = 0f,
        val gap: Float = 0f,
        val fill: SlotFill = SlotFill.None,
    ) : SlotTree
}

@Immutable
data class LayoutRecipe(
    val shell: ShellTopology,
    val collection: CollectionTopology,
    val slots: Map<NodeKind, SlotTree>,
    val byRole: Map<CollectionRole, CollectionTopology> = emptyMap(),
    val spans: Map<NodeKind, TileSpan> = emptyMap(),
    val trackCount: Int = 4,
    val controls: ControlStyle = ControlStyle.Expressive,
    val overlays: OverlayStyle = OverlayStyle.Expressive,
) {
    fun collectionFor(role: CollectionRole) = byRole[role] ?: collection
    fun spanOf(node: PrismNode) = node.liveTile?.preferredSpan ?: spans[node.kind] ?: TileSpan.Unit
}

interface PrismArchetype {
    val recipe: LayoutRecipe

    @Composable
    fun Render(shell: PrismShell, modifier: Modifier = Modifier)
}
