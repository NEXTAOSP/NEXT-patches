// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.prismengine.core.*

const val ENGINE_VERSION = 1

@Serializable
data class PackManifest(
    val id: String, val name: String, val version: Int, val engineMinVersion: Int,
    val capabilities: Set<String>, val author: String, val license: String, val formatVersion: Int = 1,
)

@Serializable
internal enum class ShellContract(val topology: ShellTopology) {
    @SerialName("bottom_bar") BottomBar(ShellTopology.BottomBar),
    @SerialName("floating_capsule") FloatingCapsule(ShellTopology.FloatingCapsule),
    @SerialName("panorama_pivot") Panorama(ShellTopology.PanoramaPivot),
}

@Serializable
internal enum class CollectionContract(val topology: CollectionTopology) {
    @SerialName("grouped_cards") Cards(CollectionTopology.GroupedCards),
    @SerialName("vertical_list") List(CollectionTopology.VerticalList),
    @SerialName("tile_grid") Grid(CollectionTopology.TileGrid),
}

@Serializable
internal enum class SpanContract(val span: TileSpan) {
    @SerialName("1x1") Unit(TileSpan.Unit), @SerialName("2x1") Wide(TileSpan.Wide),
    @SerialName("4x1") Strip(TileSpan.Strip), @SerialName("2x2") Square(TileSpan.Square),
    @SerialName("4x2") Banner(TileSpan.Banner),
}

@Serializable
internal enum class ControlContract(val style: ControlStyle) {
    @SerialName("expressive") Expressive(ControlStyle.Expressive),
    @SerialName("angular_flat") AngularFlat(ControlStyle.AngularFlat),
}

@Serializable
internal enum class OverlayContract(val style: OverlayStyle) {
    @SerialName("expressive") Expressive(OverlayStyle.Expressive),
    @SerialName("full_bleed_band") FullBleedBand(OverlayStyle.FullBleedBand),
}

@Serializable
internal data class SlotContract(
    val type: String, val children: List<SlotContract> = emptyList(),
    val alignment: String = "TopStart", val weight: Float = 0f,
    val padding: Float? = null, val gap: Float? = null, val fill: String? = null,
    val size: Float? = null, val maxLines: Int? = null,
) {
    fun compile(depth: Int, budget: SlotBudget, parent: SlotContainer? = null): SlotTree {
        require(depth <= 8 && ++budget.nodes <= 64) { "Slot tree limit exceeded" }
        require(weight in 0f..10f && (weight == 0f || parent == SlotContainer.Row || parent == SlotContainer.Column)) {
            "Slot weight requires a row or column"
        }
        val align = enumValueOf<SlotAlignment>(alignment)
        if (type.startsWith("@")) {
            require(children.isEmpty() && padding == null && gap == null && fill == null)
            val slot = SlotKind.entries.firstOrNull { it.name.equals(type.drop(1), ignoreCase = true) }
                ?: error("Unknown slot $type")
            require(budget.slots.add(slot)) { "Repeated semantic slot $type" }
            require((size ?: 0f) in 0f..96f && (maxLines ?: 2) in 1..10)
            return SlotTree.Leaf(slot, align, weight, size ?: 0f, maxLines ?: 2)
        }
        val container = enumValueOf<SlotContainer>(type)
        require(size == null && maxLines == null && children.size in 1..12)
        require((padding ?: 0f) in 0f..40f && (gap ?: 0f) in 0f..32f)
        return SlotTree.Branch(
            container, children.map { it.compile(depth + 1, budget, container) }, align, weight,
            padding ?: 0f, gap ?: 0f, fill?.let { enumValueOf<SlotFill>(it) } ?: SlotFill.None,
        )
    }
}

internal class SlotBudget {
    var nodes = 0
    val slots = mutableSetOf<SlotKind>()
}

@Serializable
internal data class ArchetypeContract(
    val shell: ShellContract, val collection: CollectionContract,
    val byRole: Map<String, CollectionContract> = emptyMap(),
    val slots: Map<String, SlotContract>,
    val spans: Map<String, SpanContract> = emptyMap(), val trackCount: Int = 4,
    val controls: ControlContract = ControlContract.Expressive,
    val overlays: OverlayContract = OverlayContract.Expressive,
) {
    fun compile(): LayoutRecipe {
        require(trackCount in 4..12) { "Tile grid track count must be 4–12" }
        val trees = slots.mapKeys { enumValueOf<NodeKind>(it.key) }.mapValues { (kind, slot) ->
            val budget = SlotBudget()
            slot.compile(0, budget).also {
                require(SlotKind.Title in budget.slots) { "$kind must display a title" }
                if (kind == NodeKind.Slider || kind == NodeKind.Choice) {
                    require(SlotKind.Control in budget.slots) { "$kind must display a control" }
                }
            }
        }
        require(trees.keys == NodeKind.entries.toSet()) { "Slot recipe required for every semantic node" }
        return LayoutRecipe(
            shell.topology, collection.topology, trees,
            byRole.mapKeys { enumValueOf<CollectionRole>(it.key) }.mapValues { it.value.topology },
            spans.mapKeys { enumValueOf<NodeKind>(it.key) }.mapValues { it.value.span },
            trackCount, controls.style, overlays.style,
        )
    }
}

@Serializable
internal data class RolesContract(
    val primary: String? = null, val onPrimary: String? = null,
    val background: String? = null, val onBackground: String? = null,
    val surface: String? = null, val onSurface: String? = null,
    val surfaceVariant: String? = null, val onSurfaceVariant: String? = null,
) {
    fun compile() = PrismColorRoles(
        primary?.let(::color), onPrimary?.let(::color), background?.let(::color), onBackground?.let(::color),
        surface?.let(::color), onSurface?.let(::color), surfaceVariant?.let(::color), onSurfaceVariant?.let(::color),
    )
}

@Serializable
internal data class TextRuleContract(
    val pattern: String,
    val replacement: String,
    val scope: String = "All",
    val ignoreCase: Boolean = false,
) {
    fun compile(): TextTransformRule =
        TextTransformRule(pattern, replacement, enumValueOf<TextScope>(scope), ignoreCase)
}

@Serializable
internal data class TextPipelineContract(
    val rules: List<TextRuleContract> = emptyList(),
    val defaultCase: String = "None",
    val scopeCases: Map<String, String> = emptyMap(),
) {
    fun compile(): PrismTextPipeline {
        require(rules.size <= PrismTextPipeline.MAX_RULES) { "Text transform rule limit exceeded" }
        return PrismTextPipeline(
            rules = rules.map { it.compile() },
            defaultCase = enumValueOf<TextCase>(defaultCase),
            scopeCases = scopeCases.mapKeys { enumValueOf<TextScope>(it.key) }
                .mapValues { enumValueOf<TextCase>(it.value) },
        )
    }
}

@Serializable
internal data class TokensContract(
    val seed: String = "#4059A9", val palette: String = "Seed",
    val roles: RolesContract = RolesContract(), val darkRoles: RolesContract = RolesContract(),
    val corner: Float = 24f, val gap: Float = 8f, val outerPadding: Float = 16f,
    val pivotTitleSize: Float = 48f, val headingWeight: Int = 600, val tileTrackHeight: Float = 64f,
    val tilePressedCorner: Float? = null,
    val label: String = "", val showSectionHeading: Boolean = true,
    val text: TextPipelineContract = TextPipelineContract(),
    val font: String = "", val displayFont: String = "",
) {
    fun compile(): PrismAppearance {
        require(corner in 0f..48f && gap in 0f..32f && outerPadding in 0f..48f)
        require(pivotTitleSize in 32f..72f && headingWeight in 100..900 && tileTrackHeight in 48f..100f)
        require((tilePressedCorner ?: corner) in 0f..48f && label.length <= 80)
        validateFontSpec(font)
        validateFontSpec(displayFont)
        return PrismAppearance(
            color(seed), enumValueOf<PaletteMode>(palette), roles.compile(), darkRoles.compile(),
            corner, gap, outerPadding, pivotTitleSize, headingWeight, tileTrackHeight, tilePressedCorner ?: corner,
            label, showSectionHeading, text.compile(), font.trim(), displayFont.trim(),
        )
    }
}

private val GENERIC_FONTS = setOf("", "default", "sans-serif", "sans", "serif", "monospace", "mono", "cursive")
private val FONT_RESOURCE_PATH = Regex("resources/[0-9a-f]{64}\\.(ttf|otf)")

internal fun validateFontSpec(spec: String) {
    val trimmed = spec.trim()
    require(trimmed.lowercase() in GENERIC_FONTS || FONT_RESOURCE_PATH.matches(trimmed)) {
        "Invalid font spec: $spec"
    }
}

private val RGB = Regex("#[0-9a-fA-F]{6}")
internal fun color(value: String): Int {
    require(RGB.matches(value)) { "Expected an opaque #RRGGBB color" }
    return (value.drop(1).toInt(16) or 0xff000000.toInt())
}

@Serializable
internal data class MotionContract(
    val parameters: Map<String, Float> = emptyMap(),
    val functions: Map<String, String> = emptyMap(),
    val channels: Map<String, String> = emptyMap(),
    val easing: String? = null, val exitEasing: String? = null,
    val delay: String = "0", val amplitude: String = "1",
    val durationMs: Int = 400, val livePeriodMs: Int = 0, val liveDurationMs: Int = 0,
    val pressEasing: String? = null, val pressDurationMs: Int = 160,
    val selectEasing: String? = null, val selectDurationMs: Int = 180,
) {
    fun compile(): CompiledMotion {
        require(functions.size <= 64 && parameters.size <= 32)
        require(parameters.keys.all { it.matches(Regex("[a-zA-Z_][a-zA-Z_0-9]*")) &&
            MotionInput.entries.none { input -> input.symbol == it } })
        require(parameters.values.all { it.isFinite() && it in -100_000f..100_000f })
        require(durationMs in 100..1500 && pressDurationMs in 40..1000 && selectDurationMs in 40..1000)
        require((livePeriodMs == 0 && liveDurationMs == 0) ||
            (livePeriodMs in 1000..30000 && liveDurationMs in 100..1000 && liveDurationMs * 2 < livePeriodMs))
        val compiled = functions.mapValues { MotionProgram.compile(it.value, parameters) }
        fun program(source: String): MotionProgram = compiled[source] ?: MotionProgram.compile(source, parameters)
        fun named(id: String?) = if (id == null) MotionProgram.compile("t") else compiled.getValue(id)
        return CompiledMotion(
            InteractionGraph(channels.mapKeys { enumValueOf<TransformChannel>(it.key) }.mapValues { program(it.value) }),
            Stagger(program(delay), program(amplitude)), named(easing), named(exitEasing),
            TransitionRecipe(durationMs, livePeriodMs, liveDurationMs),
            named(pressEasing), pressDurationMs, named(selectEasing), selectDurationMs,
        )
    }
}

data class CompiledMotion(
    val graph: InteractionGraph, val stagger: Stagger,
    val easeIn: MotionProgram, val easeOut: MotionProgram, val timing: TransitionRecipe,
    val pressEase: MotionProgram, val pressDuration: Int,
    val selectEase: MotionProgram, val selectDuration: Int,
)
