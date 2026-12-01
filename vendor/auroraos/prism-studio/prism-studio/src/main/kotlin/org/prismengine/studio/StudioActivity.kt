// SPDX-License-Identifier: Apache-2.0
package org.prismengine.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.serialization.json.*
import org.prismengine.core.*
import org.prismengine.runtime.*
import kotlin.math.roundToInt

class StudioActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this)[StudioModel::class.java]
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            Studio(model, state)
        }
    }
}

@Composable
private fun Studio(model: StudioModel, state: StudioState) {
    val snapshot = state.snapshot
    val active = snapshot.pack
    val name = active?.manifest?.name ?: "MD3 Expressive"
    val id = active?.manifest?.id ?: BaselineMd3eArchetype.ID
    val packageName = LocalContext.current.packageName
    val archetype = remember(active, packageName) { snapshot.archetype(packageName) }
    var selected by rememberSaveable { mutableStateOf(model.section) }
    var overlay by remember { mutableStateOf<PrismOverlay?>(null) }
    val dismiss: () -> Unit = remember { { overlay = null } }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.import(uri)
    }
    val pickMixDonor = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.loadMixDonor(uri)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) model.export(uri)
    }
    val importAction = PrismNode.Action(
        NodeLabel("import", "导入 .prism / .mtz", "支持 Prism 包与小米明文主题", "↧"),
        { import.launch(arrayOf("*/*")) }, enabled = state.ready,
    )
    val exportAction = PrismNode.Action(
        NodeLabel("export", "导出 .prism", "保存当前主题包", "↥"),
        { export.launch("$id.prism") }, enabled = state.ready,
    )
    val hasPivot = archetype.recipe.shell == ShellTopology.PanoramaPivot
    val themeLabel = if (hasPivot) "纵向分组 · 底部导航" else "横向枢轴 · 动态磁贴"
    val switchTheme = PrismNode.Action(
        NodeLabel("switch", if (hasPivot) "切换到 MD3 Expressive" else "切换到 Metro",
            themeLabel, "⇄"),
        invoke = { if (hasPivot) model.baseline() else model.demo() },
        liveTile = LiveTileMeta(TileSpan.Banner), enabled = state.ready,
    )
    val diagnostic = snapshot.diagnostic
    val themes = PrismSection("themes", "主题", "◇", listOf(
        PrismCollection("active", "当前主题", buildList {
            add(PrismNode.Metric(NodeLabel("active", "正在使用", icon = "◈"), name, LiveTileMeta(TileSpan.Banner)))
            add(switchTheme)
            if (diagnostic != null) add(PrismNode.Action(NodeLabel("diagnostic", "已回退至默认主题", "查看错误报告", "﹗"),
                { overlay = PrismOverlay.Dialog("主题无法加载", diagnostic, dismiss) }, liveTile = LiveTileMeta(TileSpan.Banner)))
            state.importReport?.let { report ->
                add(PrismNode.Action(
                    NodeLabel("mtz-report", "查看小米主题转换报告", "已映射应用与未映射项", "▤"),
                    { overlay = PrismOverlay.Dialog("小米主题转换报告", report, dismiss) },
                    liveTile = LiveTileMeta(TileSpan.Banner),
                ))
            }
            state.message?.let { message ->
                add(PrismNode.Metric(NodeLabel("status", "最近操作"), message, LiveTileMeta(TileSpan.Wide)))
            }
        }),
        PrismCollection("files", "主题包", listOf(importAction, exportAction), CollectionRole.Commands),
        PrismCollection("mix", "单项混搭", buildList {
            add(PrismNode.Action(
                NodeLabel("mix-donor", "读取混搭来源", state.mixDonor?.manifest?.name ?: "选择 .prism 文件"),
                invoke = { pickMixDonor.launch(arrayOf("*/*")) },
                enabled = state.ready,
            ))
            val sources = buildList {
                add(MixSource.Default to "MD3 Expressive")
                add(MixSource.Metro to "Metro · Panorama")
                state.mixDonor?.let { add(MixSource.Imported to it.manifest.name) }
            }
            ThemeComponent.entries.forEach { component ->
                val name = componentLabel(component)
                add(PrismNode.Action(
                    NodeLabel("mix-${component.name.lowercase()}", name, "选择这一项的来源"),
                    invoke = {
                        overlay = PrismOverlay.Menu(
                            "选择${name}来源",
                            sources.map { (source, title) ->
                                PrismNode.Action(
                                    NodeLabel(source.name.lowercase(), title),
                                    invoke = {
                                        dismiss()
                                        model.mix(component, source)
                                    },
                                )
                            },
                            dismiss,
                        )
                    },
                    enabled = state.ready,
                ))
            }
        }),
    ))
    val editor = PrismSection("author", "属性", "≡", authorCollections(active, model, dismiss) { overlay = it })
    val lab = experienceSection(dismiss) { overlay = it }
    PrismHost(
        PrismShell(
            "Prism Studio", listOf(themes, editor, lab), selected,
            { selected = it; model.section = it },
            commands = buildList {
                add(importAction)
                add(exportAction)
                add(switchTheme)
                if (active != null && !hasPivot || diagnostic != null) {
                    add(PrismNode.Action(NodeLabel("reset-theme", "恢复内置默认主题"), model::baseline))
                }
            },
            overlay = overlay,
        ),
        archetype = archetype,
    )
}

private fun authorCollections(
    pack: PrismPack?, model: StudioModel, dismiss: () -> Unit, show: (PrismOverlay) -> Unit,
): List<PrismCollection> {
    if (pack == null || pack.properties.isEmpty()) return listOf(
        PrismCollection("empty", null, listOf(
            PrismNode.Metric(NodeLabel("status", "主题没有作者属性"), "切换到 Metro 可体验实时编辑。", LiveTileMeta(TileSpan.Banner)),
            PrismNode.Action(NodeLabel("open-editor", "启用 Metro", icon = "⇄"), model::demo, liveTile = LiveTileMeta(TileSpan.Banner)),
        )),
    )
    val packId = pack.manifest.id
    return pack.properties.groupBy { it.group.orEmpty() }.map { (group, properties) ->
        PrismCollection("group/$group", group.ifBlank { null }, buildList {
            for (property in properties) {
                val current = pack.value(property.id)
                val enabled = pack.enabled(property.id)
                val label = NodeLabel(property.id, property.label)
                fun update(value: JsonPrimitive) = model.edit(packId, property.id, value)
                add(when (property.type) {
                    PropertyType.Toggle -> PrismNode.Toggle(label, current.boolean, { update(JsonPrimitive(it)) }, enabled = enabled)
                    PropertyType.Choice -> PrismNode.Choice(
                        label, property.options.map { it.content }, property.options.indexOf(current),
                        { update(property.options[it]) }, enabled,
                    )
                    PropertyType.Number, PropertyType.Integer -> {
                        val start = requireNotNull(property.min)
                        val step = requireNotNull(property.step)
                        val end = requireNotNull(property.max)
                        val count = ((end - start) / step).roundToInt()
                        PrismNode.Slider(
                            label, current.float, start.toFloat()..end.toFloat(),
                            { value ->
                                val adjusted = start + (((value - start) / step).roundToInt() * step)
                                update(if (property.type == PropertyType.Integer) JsonPrimitive(adjusted.roundToInt()) else JsonPrimitive(adjusted))
                            },
                            property.unit.orEmpty(), steps = (count - 1).coerceAtLeast(0), enabled = enabled,
                        )
                    }
                    PropertyType.Text, PropertyType.Color -> PrismNode.Action(
                        label, invoke = {
                            show(PrismOverlay.TextInput(property.label, current.content, {
                                update(JsonPrimitive(it)); dismiss()
                            }, dismiss))
                        }, value = current.content, enabled = enabled,
                        liveTile = LiveTileMeta(TileSpan.Banner),
                    )
                })
                if (current != property.default) add(PrismNode.Action(
                    NodeLabel("${property.id}/reset", "复位 ${property.label}", icon = "↺"),
                    { model.edit(packId, property.id, null) }, enabled = enabled, liveTile = LiveTileMeta(TileSpan.Square),
                ))
            }
        })
    }
}

@Composable
private fun experienceSection(dismiss: () -> Unit, show: (PrismOverlay) -> Unit): PrismSection {
    var power by rememberSaveable { mutableStateOf(false) }
    var level by rememberSaveable { mutableFloatStateOf(42f) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val channels = remember { mutableStateMapOf<String, Boolean>() }
    val modes = remember { listOf("均衡", "节能", "高性能") }
    return PrismSection("experience", "体验", "◎", listOf(
        PrismCollection("controls", "设备控制", listOf(
            PrismNode.Toggle(
                NodeLabel("power", "网络", icon = "⌁"), power, { power = it },
                LiveTileMeta(TileSpan.Square, if (power) "866 Mbps" else "未连接"),
                onSecondaryDetail = { show(PrismOverlay.Dialog("网络", if (power) "连接速率 866 Mbps" else "网络未连接", dismiss)) },
            ),
            PrismNode.Action(
                NodeLabel("scene", "情景控制", icon = "◫"),
                {
                    show(PrismOverlay.Sheet("情景控制", PrismCollection("sheet", null, listOf(
                        PrismNode.Action(NodeLabel("quiet", "应用节能", icon = "☾"), { mode = 1; level = 25f; dismiss() },
                            liveTile = LiveTileMeta(TileSpan.Banner)),
                        PrismNode.Action(NodeLabel("boost", "应用高性能", icon = "↗"), { mode = 2; level = 90f; dismiss() },
                            liveTile = LiveTileMeta(TileSpan.Banner)),
                    )), dismiss))
                }, liveTile = LiveTileMeta(TileSpan.Square),
            ),
            PrismNode.Slider(NodeLabel("level", "信号增益", "水平拖动调节", "◐"),
                level, 0f..100f, { level = it }, "%"),
            PrismNode.Choice(NodeLabel("mode", "设备模式", icon = "≋"), modes, mode, { mode = it }),
            PrismNode.Metric(NodeLabel("rate", "链路速率", icon = "↗"), if (power) "866 Mbps" else "0 Mbps",
                LiveTileMeta(TileSpan.Square, "信号增益 ${level.roundToInt()}%")),
            PrismNode.Toggle(NodeLabel("mute", "静音", icon = null), channels["mute"] == true,
                { channels["mute"] = it }, LiveTileMeta(TileSpan.Unit)),
            PrismNode.Toggle(NodeLabel("sync", "同步", icon = null), channels["sync"] == true,
                { channels["sync"] = it }, LiveTileMeta(TileSpan.Unit)),
            PrismNode.Action(
                NodeLabel("inspect", "查看状态", icon = "◇"),
                { show(PrismOverlay.Dialog("设备状态", "${modes[mode]} · 信号增益 ${level.roundToInt()}%", dismiss)) },
                liveTile = LiveTileMeta(TileSpan.Wide),
            ),
        )),
    ) + listOf("客厅", "工作间", "卧室", "阳台", "门厅", "储藏间", "庭院", "车库").mapIndexed { room, title ->
        PrismCollection("profile/$room", title, listOf("主灯", "感应灯", "夜灯", "插座").mapIndexed { index, item ->
            val id = "$room/$index"
            PrismNode.Toggle(NodeLabel(id, item, icon = "◉"), channels[id] == true, { channels[id] = it },
                LiveTileMeta(TileSpan.Square))
        })
    })
}
