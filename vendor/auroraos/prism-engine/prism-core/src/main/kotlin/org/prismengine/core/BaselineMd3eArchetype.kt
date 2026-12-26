// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier

object BaselineMd3eArchetype : PrismArchetype {
    const val ID = "md3-expressive"
    // Aligned with JustForPixel-ExpressiveLab modern MD3E geometry
    // (24dp outer card radius, 12dp pressed morph corner, 2dp item gap, 16dp page margin).
    val appearance = PrismAppearance(
        corner = 24f,
        gap = 2f,
        outerPadding = 16f,
        tilePressedCorner = 12f,
    )

    override val recipe = LayoutRecipe(
        shell = ShellTopology.FloatingCapsule,
        collection = CollectionTopology.GroupedCards,
        byRole = mapOf(CollectionRole.Details to CollectionTopology.VerticalList),
        slots = NodeKind.entries.associateWith { kind ->
            val details = SlotTree.Branch(
                SlotContainer.Column,
                buildList {
                    add(SlotTree.Leaf(SlotKind.Title))
                    add(SlotTree.Leaf(SlotKind.Subtitle))
                    if (kind == NodeKind.Action || kind == NodeKind.Metric) add(SlotTree.Leaf(SlotKind.Value))
                    if (kind == NodeKind.Slider || kind == NodeKind.Choice) add(SlotTree.Leaf(SlotKind.Control))
                    add(SlotTree.Leaf(SlotKind.Metric))
                },
                weight = 1f,
                gap = 2f,
            )
            SlotTree.Branch(
                SlotContainer.Row,
                buildList {
                    add(SlotTree.Leaf(SlotKind.Icon, size = 24f))
                    add(details)
                    if (kind == NodeKind.Toggle) add(SlotTree.Leaf(SlotKind.Control))
                },
                padding = 16f,
                gap = 16f,
            )
        },
    )

    @Composable
    override fun Render(shell: PrismShell, modifier: Modifier) {
        PrismRecipeSurface(shell, recipe, appearance, Modifier.then(modifier), ExpressiveEffects)
    }
}

@Composable
fun PrismHost(
    shell: PrismShell,
    modifier: Modifier = Modifier,
    archetype: PrismArchetype = BaselineMd3eArchetype,
    resourceLoader: ((String) -> ByteArray?)? = null,
) {
    val ambient = LocalPrismResourceLoader.current
    val loader = resourceLoader ?: ambient
    CompositionLocalProvider(LocalPrismResourceLoader provides loader) {
        archetype.Render(shell, modifier)
    }
}
