// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier

enum class ShellTopology { BottomBar, FloatingCapsule, PanoramaPivot }
enum class CollectionTopology { GroupedCards, VerticalList, TileGrid }
enum class ControlStyle { Expressive, AngularFlat, HyperSmooth }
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
data class SwitchRecipe(
    val trackWidthDp: Float = 52f,
    val trackHeightDp: Float = 32f,
    val cornerDp: Float = -1f, // < 0 means full pill (CircleShape)
    val borderWidthDp: Float = 0f,
    val trackPaddingDp: Float = 4f,
    val thumbWidthDp: Float = 24f,
    val thumbHeightDp: Float = 24f,
    val thumbOffWidthDp: Float = 16f,
    val thumbOffHeightDp: Float = 16f,
    val thumbPressedWidthDp: Float = 28f,
    val thumbCornerDp: Float = -1f, // < 0 means full circle/pill
    val showCheckGlyph: Boolean = true,
    val filledOffTrack: Boolean = true,
    val springDamping: Float = 0.72f,
    val springStiffness: Float = 520f,
)

@Immutable
data class SliderRecipe(
    val trackHeightDp: Float = 12f,
    val cornerDp: Float = -1f,
    val thumbWidthDp: Float = 20f, // <= 0 means filled capsule (Miuix/HyperOS style)
    val thumbHeightDp: Float = 20f,
    val thumbCornerDp: Float = -1f,
    val pressedScaleY: Float = 1.05f,
    val springDamping: Float = 0.75f,
    val springStiffness: Float = 540f,
)

@Immutable
data class ChoiceRecipe(
    val cornerDp: Float = -1f,
    val borderWidthDp: Float = 1f,
    val filledSurface: Boolean = false,
    val menuCornerDp: Float = 16f,
    val pressedScale: Float = 0.96f,
)

@Immutable
data class ControlRecipe(
    val switch: SwitchRecipe = SwitchRecipe(),
    val slider: SliderRecipe = SliderRecipe(),
    val choice: ChoiceRecipe = ChoiceRecipe(),
) {
    companion object {
        val Expressive = ControlRecipe()

        val AngularFlat = ControlRecipe(
            switch = SwitchRecipe(
                trackWidthDp = 48f,
                trackHeightDp = 22f,
                cornerDp = 0f,
                borderWidthDp = 2f,
                trackPaddingDp = 3f,
                thumbWidthDp = 12f,
                thumbHeightDp = 12f,
                thumbOffWidthDp = 12f,
                thumbOffHeightDp = 12f,
                thumbPressedWidthDp = 12f,
                thumbCornerDp = 0f,
                showCheckGlyph = false,
                filledOffTrack = false,
                springDamping = 0.95f,
                springStiffness = 700f,
            ),
            slider = SliderRecipe(
                trackHeightDp = 3f,
                cornerDp = 0f,
                thumbWidthDp = 10f,
                thumbHeightDp = 24f,
                thumbCornerDp = 0f,
                pressedScaleY = 1.0f,
                springDamping = 0.95f,
                springStiffness = 700f,
            ),
            choice = ChoiceRecipe(
                cornerDp = 0f,
                borderWidthDp = 2f,
                filledSurface = false,
                menuCornerDp = 0f,
                pressedScale = 0.98f,
            ),
        )

        val HyperSmooth = ControlRecipe(
            switch = SwitchRecipe(
                trackWidthDp = 50f,
                trackHeightDp = 28f,
                cornerDp = -1f,
                borderWidthDp = 0f,
                trackPaddingDp = 3f,
                thumbWidthDp = 22f,
                thumbHeightDp = 22f,
                thumbOffWidthDp = 22f,
                thumbOffHeightDp = 22f,
                thumbPressedWidthDp = 27f,
                thumbCornerDp = -1f,
                showCheckGlyph = false,
                filledOffTrack = true,
                springDamping = 0.72f,
                springStiffness = 520f,
            ),
            slider = SliderRecipe(
                trackHeightDp = 26f,
                cornerDp = -1f,
                thumbWidthDp = 0f,
                thumbHeightDp = 26f,
                thumbCornerDp = -1f,
                pressedScaleY = 1.08f,
                springDamping = 0.65f,
                springStiffness = 480f,
            ),
            choice = ChoiceRecipe(
                cornerDp = -1f,
                borderWidthDp = 0f,
                filledSurface = true,
                menuCornerDp = 18f,
                pressedScale = 0.96f,
            ),
        )

        fun fromStyle(style: ControlStyle): ControlRecipe = when (style) {
            ControlStyle.Expressive -> Expressive
            ControlStyle.AngularFlat -> AngularFlat
            ControlStyle.HyperSmooth -> HyperSmooth
        }
    }
}

@Immutable
data class ShaderBindings(
    val surface: String? = null,
    val capsule: String? = null,
)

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
    val controlRecipe: ControlRecipe? = null,
    val shaders: ShaderBindings = ShaderBindings(),
) {
    fun collectionFor(role: CollectionRole) = byRole[role] ?: collection
    fun spanOf(node: PrismNode) = node.liveTile?.preferredSpan ?: spans[node.kind] ?: TileSpan.Unit
}

interface PrismArchetype {
    val recipe: LayoutRecipe

    @Composable
    fun Render(shell: PrismShell, modifier: Modifier)
}
