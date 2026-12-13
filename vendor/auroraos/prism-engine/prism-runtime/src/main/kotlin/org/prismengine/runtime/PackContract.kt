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
    @SerialName("hyper_smooth") HyperSmooth(ControlStyle.HyperSmooth),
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
internal data class SwitchRecipeContract(
    val trackWidthDp: Float? = null,
    val trackHeightDp: Float? = null,
    val cornerDp: Float? = null,
    val borderWidthDp: Float? = null,
    val trackPaddingDp: Float? = null,
    val thumbWidthDp: Float? = null,
    val thumbHeightDp: Float? = null,
    val thumbOffWidthDp: Float? = null,
    val thumbOffHeightDp: Float? = null,
    val thumbPressedWidthDp: Float? = null,
    val thumbCornerDp: Float? = null,
    val showCheckGlyph: Boolean? = null,
    val filledOffTrack: Boolean? = null,
    val springDamping: Float? = null,
    val springStiffness: Float? = null,
) {
    fun mergeOnto(base: SwitchRecipe) = base.copy(
        trackWidthDp = (trackWidthDp ?: base.trackWidthDp).coerceIn(24f, 96f),
        trackHeightDp = (trackHeightDp ?: base.trackHeightDp).coerceIn(16f, 48f),
        cornerDp = (cornerDp ?: base.cornerDp).coerceIn(-1f, 48f),
        borderWidthDp = (borderWidthDp ?: base.borderWidthDp).coerceIn(0f, 6f),
        trackPaddingDp = (trackPaddingDp ?: base.trackPaddingDp).coerceIn(0f, 12f),
        thumbWidthDp = (thumbWidthDp ?: base.thumbWidthDp).coerceIn(6f, 40f),
        thumbHeightDp = (thumbHeightDp ?: base.thumbHeightDp).coerceIn(6f, 40f),
        thumbOffWidthDp = (thumbOffWidthDp ?: base.thumbOffWidthDp).coerceIn(6f, 40f),
        thumbOffHeightDp = (thumbOffHeightDp ?: base.thumbOffHeightDp).coerceIn(6f, 40f),
        thumbPressedWidthDp = (thumbPressedWidthDp ?: base.thumbPressedWidthDp).coerceIn(6f, 44f),
        thumbCornerDp = (thumbCornerDp ?: base.thumbCornerDp).coerceIn(-1f, 48f),
        showCheckGlyph = showCheckGlyph ?: base.showCheckGlyph,
        filledOffTrack = filledOffTrack ?: base.filledOffTrack,
        springDamping = (springDamping ?: base.springDamping).coerceIn(0.3f, 1.2f),
        springStiffness = (springStiffness ?: base.springStiffness).coerceIn(120f, 1500f),
    )
}

@Serializable
internal data class SliderRecipeContract(
    val trackHeightDp: Float? = null,
    val cornerDp: Float? = null,
    val thumbWidthDp: Float? = null,
    val thumbHeightDp: Float? = null,
    val thumbCornerDp: Float? = null,
    val pressedScaleY: Float? = null,
    val springDamping: Float? = null,
    val springStiffness: Float? = null,
) {
    fun mergeOnto(base: SliderRecipe) = base.copy(
        trackHeightDp = (trackHeightDp ?: base.trackHeightDp).coerceIn(2f, 40f),
        cornerDp = (cornerDp ?: base.cornerDp).coerceIn(-1f, 48f),
        thumbWidthDp = (thumbWidthDp ?: base.thumbWidthDp).coerceIn(0f, 36f),
        thumbHeightDp = (thumbHeightDp ?: base.thumbHeightDp).coerceIn(4f, 40f),
        thumbCornerDp = (thumbCornerDp ?: base.thumbCornerDp).coerceIn(-1f, 48f),
        pressedScaleY = (pressedScaleY ?: base.pressedScaleY).coerceIn(0.9f, 1.3f),
        springDamping = (springDamping ?: base.springDamping).coerceIn(0.3f, 1.2f),
        springStiffness = (springStiffness ?: base.springStiffness).coerceIn(120f, 1500f),
    )
}

@Serializable
internal data class ChoiceRecipeContract(
    val cornerDp: Float? = null,
    val borderWidthDp: Float? = null,
    val filledSurface: Boolean? = null,
    val menuCornerDp: Float? = null,
    val pressedScale: Float? = null,
) {
    fun mergeOnto(base: ChoiceRecipe) = base.copy(
        cornerDp = (cornerDp ?: base.cornerDp).coerceIn(-1f, 48f),
        borderWidthDp = (borderWidthDp ?: base.borderWidthDp).coerceIn(0f, 6f),
        filledSurface = filledSurface ?: base.filledSurface,
        menuCornerDp = (menuCornerDp ?: base.menuCornerDp).coerceIn(-1f, 48f),
        pressedScale = (pressedScale ?: base.pressedScale).coerceIn(0.9f, 1f),
    )
}

@Serializable
internal data class ControlRecipeContract(
    val switch: SwitchRecipeContract? = null,
    val slider: SliderRecipeContract? = null,
    val choice: ChoiceRecipeContract? = null,
) {
    fun compile(base: ControlRecipe) = ControlRecipe(
        switch = switch?.mergeOnto(base.switch) ?: base.switch,
        slider = slider?.mergeOnto(base.slider) ?: base.slider,
        choice = choice?.mergeOnto(base.choice) ?: base.choice,
    )
}

@Serializable
internal data class ShaderBindingsContract(
    val surface: String? = null,
    val capsule: String? = null,
) {
    fun compile(): ShaderBindings {
        val valid = Regex("[a-z0-9_-]{1,48}")
        surface?.let { require(valid.matches(it)) { "Invalid surface shader name: $it" } }
        capsule?.let { require(valid.matches(it)) { "Invalid capsule shader name: $it" } }
        return ShaderBindings(surface = surface, capsule = capsule)
    }
}

@Serializable
internal data class ArchetypeContract(
    val shell: ShellContract, val collection: CollectionContract,
    val byRole: Map<String, CollectionContract> = emptyMap(),
    val slots: Map<String, SlotContract>,
    val spans: Map<String, SpanContract> = emptyMap(), val trackCount: Int = 4,
    val controls: ControlContract = ControlContract.Expressive,
    val overlays: OverlayContract = OverlayContract.Expressive,
    val controlRecipe: ControlRecipeContract? = null,
    val shaders: ShaderBindingsContract? = null,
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
        val baseControlRecipe = ControlRecipe.fromStyle(controls.style)
        return LayoutRecipe(
            shell.topology, collection.topology, trees,
            byRole.mapKeys { enumValueOf<CollectionRole>(it.key) }.mapValues { it.value.topology },
            spans.mapKeys { enumValueOf<NodeKind>(it.key) }.mapValues { it.value.span },
            trackCount, controls.style, overlays.style,
            controlRecipe = controlRecipe?.compile(baseControlRecipe),
            shaders = shaders?.compile() ?: ShaderBindings(),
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
    val iconFont: String = "", val iconMap: Map<String, String> = emptyMap(),
) {
    fun compile(): PrismAppearance {
        require(corner in 0f..48f && gap in 0f..32f && outerPadding in 0f..48f)
        require(pivotTitleSize in 32f..72f && headingWeight in 100..900 && tileTrackHeight in 48f..100f)
        require((tilePressedCorner ?: corner) in 0f..48f && label.length <= 80)
        validateFontSpec(font)
        validateFontSpec(displayFont)
        validateFontSpec(iconFont)
        require(iconMap.size <= 512) { "Icon vocabulary limit exceeded" }
        iconMap.forEach { (token, codepoint) ->
            require(token.length in 1..64 && token.none { it.isWhitespace() }) { "Invalid icon token: $token" }
            require(codepoint.length in 1..6 && codepoint.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                "Invalid icon codepoint: $codepoint"
            }
            require(codepoint.toInt(16) in 0..0x10FFFF) { "Icon codepoint out of range: $codepoint" }
        }
        return PrismAppearance(
            color(seed), enumValueOf<PaletteMode>(palette), roles.compile(), darkRoles.compile(),
            corner, gap, outerPadding, pivotTitleSize, headingWeight, tileTrackHeight, tilePressedCorner ?: corner,
            label, showSectionHeading, text.compile(), font.trim(), displayFont.trim(),
            iconFont.trim(), iconMap.mapValues { it.value.toInt(16) },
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
