/*
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.uwuaosp.settingsext.powermenu

import android.content.Context
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import org.prismengine.core.BaselineMd3eArchetype
import org.prismengine.core.NodeLabel
import org.prismengine.core.PrismCollection
import org.prismengine.core.PrismHost
import org.prismengine.core.PrismNode
import org.prismengine.core.PrismSection
import org.prismengine.core.PrismShell
import org.prismengine.runtime.PackSnapshot
import org.prismengine.runtime.PrismThemePublication
import org.prismengine.runtime.archetype
import org.uwuaosp.settingsext.SettingsExtTheme

private const val KEY_USE_COMPOSE = "global_actions_use_compose_dialog"
private const val KEY_ACTIONS = "aurora_power_menu_actions"
private const val KEY_STYLE = "aurora_power_menu_style"
private const val KEY_COLUMNS = "aurora_power_menu_columns"
private const val KEY_SLIDE_CONFIRM = "aurora_power_menu_slide_confirm"
private const val KEY_SHOW_EDIT = "aurora_power_menu_show_edit"
private const val KEY_GLASS = "aurora_power_menu_glass"
private const val KEY_CORNER_DP = "aurora_power_menu_corner_dp"
private const val KEY_DIM_PCT = "aurora_power_menu_dim_pct"
private const val KEY_ADV_REBOOT_SECURED = "aurora_power_menu_advanced_reboot_secured"
private const val DEFAULT_ACTIONS = "emergency|power|restart|lockdown|screenshot|torch|airplane|silent"

private data class ActionEntry(val key: String, val title: String, val summary: String)

private val ALL_ACTIONS = listOf(
    ActionEntry("power", "关机", "关闭设备电源"),
    ActionEntry("restart", "重启", "重新启动（开启高级重启时展开多模式菜单）"),
    ActionEntry("emergency", "紧急呼叫", "快速拨打紧急电话"),
    ActionEntry("lockdown", "锁定模式", "立即锁定并暂时停用生物识别"),
    ActionEntry("screenshot", "截屏", "单击全屏截屏，长按区域截屏"),
    ActionEntry("torch", "手电筒", "快速开关后置闪光灯"),
    ActionEntry("airplane", "飞行模式", "一键切换无线电开关"),
    ActionEntry("silent", "响铃 / 静音", "切换声音、振动与静音"),
    ActionEntry("settings", "系统设置", "快速跳转至设置"),
    ActionEntry("bugreport", "错误报告", "触发系统问题日志抓取"),
    ActionEntry("users", "切换用户", "多用户环境下快速切换"),
    ActionEntry("logout", "注销会话", "退出当前次级用户"),
    ActionEntry("lock", "立即锁屏", "锁定当前屏幕"),
    ActionEntry("standby", "待机", "进入低功耗待机"),
)

class PowerMenuSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SettingsExtTheme {
                PowerMenuSettingsScreen(onNavigateUp = ::finish)
            }
        }
    }
}

private fun getSecInt(context: Context, key: String, def: Int): Int =
    Settings.Secure.getIntForUser(context.contentResolver, key, def, UserHandle.myUserId())

private fun putSecInt(context: Context, key: String, value: Int) {
    Settings.Secure.putIntForUser(context.contentResolver, key, value, UserHandle.myUserId())
}

private fun getSysInt(context: Context, key: String, def: Int): Int =
    Settings.System.getIntForUser(context.contentResolver, key, def, UserHandle.myUserId())

private fun putSysInt(context: Context, key: String, value: Int) {
    Settings.System.putIntForUser(context.contentResolver, key, value, UserHandle.myUserId())
}

private fun loadEnabledActions(context: Context): Set<String> {
    val raw = Settings.Secure.getStringForUser(
        context.contentResolver,
        KEY_ACTIONS,
        UserHandle.myUserId(),
    )
    val effective = if (raw.isNullOrBlank()) DEFAULT_ACTIONS else raw
    return effective.split('|').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}

private fun saveEnabledActions(context: Context, enabled: Set<String>) {
    val ordered = ALL_ACTIONS.map { it.key }.filter { it in enabled }
    val value = if (ordered.isEmpty()) "power|restart" else ordered.joinToString("|")
    Settings.Secure.putStringForUser(
        context.contentResolver,
        KEY_ACTIONS,
        value,
        UserHandle.myUserId(),
    )
}

@Composable
private fun PowerMenuSettingsScreen(onNavigateUp: () -> Unit) {
    val context = LocalContext.current
    val updates = remember(context.applicationContext) {
        PrismThemePublication.observe(context.applicationContext)
    }
    val snapshot by updates.collectAsState(initial = PackSnapshot())
    val archetype = remember(snapshot, context.packageName) {
        runCatching { snapshot.archetype(context.packageName) }.getOrDefault(BaselineMd3eArchetype)
    }

    var useCompose by remember { mutableStateOf(getSecInt(context, KEY_USE_COMPOSE, 1) != 0) }
    var styleIdx by remember { mutableIntStateOf((getSecInt(context, KEY_STYLE, -1) + 1).coerceIn(0, 3)) }
    var columns by remember { mutableFloatStateOf(getSecInt(context, KEY_COLUMNS, 4).coerceIn(2, 4).toFloat()) }
    var cornerDp by remember { mutableFloatStateOf(getSecInt(context, KEY_CORNER_DP, 24).coerceIn(8, 36).toFloat()) }
    var dimPct by remember {
        val raw = getSecInt(context, KEY_DIM_PCT, 42)
        mutableFloatStateOf((if (raw < 0) 42 else raw).coerceIn(0, 85).toFloat())
    }
    var slideConfirm by remember { mutableStateOf(getSecInt(context, KEY_SLIDE_CONFIRM, 1) != 0) }
    var showEdit by remember { mutableStateOf(getSecInt(context, KEY_SHOW_EDIT, 1) != 0) }
    var glassIdx by remember { mutableIntStateOf((getSecInt(context, KEY_GLASS, -1) + 1).coerceIn(0, 2)) }
    var advancedReboot by remember { mutableStateOf(getSysInt(context, Settings.System.ADVANCED_REBOOT, 0) == 1) }
    var advRebootSecured by remember { mutableStateOf(getSecInt(context, KEY_ADV_REBOOT_SECURED, 0) == 1) }
    var lockscreenPowerMenu by remember {
        mutableStateOf(getSysInt(context, Settings.System.LOCKSCREEN_ENABLE_POWER_MENU, 1) == 1)
    }
    var enabledActions by remember { mutableStateOf(loadEnabledActions(context)) }

    val collections = listOf(
        PrismCollection(
            "pm-mode",
            "样式与交互",
            listOf(
                PrismNode.Toggle(
                    label = NodeLabel("use-compose", "自定义交互网格电源菜单", "支持拖拽排序、磁贴缩放、滑动确认与 Prism 液态玻璃"),
                    checked = useCompose,
                    onChange = { v ->
                        useCompose = v
                        putSecInt(context, KEY_USE_COMPOSE, if (v) 1 else 0)
                    },
                ),
                PrismNode.Choice(
                    label = NodeLabel("pm-style", "视觉风格"),
                    options = listOf("跟随 Prism 主题", "Prism 液态玻璃", "MD3 Expressive", "极简描边"),
                    selected = styleIdx,
                    onSelect = { idx ->
                        styleIdx = idx
                        putSecInt(context, KEY_STYLE, idx - 1)
                    },
                    enabled = useCompose,
                ),
                PrismNode.Choice(
                    label = NodeLabel("pm-glass", "Prism 液态玻璃光学", "联动 Prism Studio 的 Kyant0 模糊与高光参数"),
                    options = listOf("跟随 Prism 主题", "关闭", "强制开启"),
                    selected = glassIdx,
                    onSelect = { idx ->
                        glassIdx = idx
                        putSecInt(context, KEY_GLASS, idx - 1)
                    },
                    enabled = useCompose,
                ),
                PrismNode.Slider(
                    label = NodeLabel("pm-cols", "网格列数", "在弹出菜单中点击右上角编辑键还可自由缩放每个磁贴"),
                    value = columns,
                    range = 2f..4f,
                    onChange = { v ->
                        val c = v.roundToInt().coerceIn(2, 4)
                        columns = c.toFloat()
                        putSecInt(context, KEY_COLUMNS, c)
                    },
                    unit = " 列",
                    steps = 1,
                    enabled = useCompose,
                ),
                PrismNode.Slider(
                    label = NodeLabel("pm-corner", "圆角半径"),
                    value = cornerDp,
                    range = 8f..36f,
                    onChange = { v ->
                        val dp = v.roundToInt()
                        cornerDp = dp.toFloat()
                        putSecInt(context, KEY_CORNER_DP, dp)
                    },
                    unit = " dp",
                    steps = 27,
                    enabled = useCompose,
                ),
                PrismNode.Slider(
                    label = NodeLabel("pm-dim", "背景遮罩浓度"),
                    value = dimPct,
                    range = 0f..85f,
                    onChange = { v ->
                        val pct = v.roundToInt()
                        dimPct = pct.toFloat()
                        putSecInt(context, KEY_DIM_PCT, pct)
                    },
                    unit = "%",
                    steps = 16,
                    enabled = useCompose,
                ),
                PrismNode.Toggle(
                    label = NodeLabel("pm-slide", "关机与重启滑动确认", "防止误触关机或重启"),
                    checked = slideConfirm,
                    onChange = { v ->
                        slideConfirm = v
                        putSecInt(context, KEY_SLIDE_CONFIRM, if (v) 1 else 0)
                    },
                    enabled = useCompose,
                ),
                PrismNode.Toggle(
                    label = NodeLabel("pm-edit", "显示就地排版编辑按钮", "允许在电源菜单内直接拖拽排序、缩放与增删磁贴"),
                    checked = showEdit,
                    onChange = { v ->
                        showEdit = v
                        putSecInt(context, KEY_SHOW_EDIT, if (v) 1 else 0)
                    },
                    enabled = useCompose,
                ),
            ),
        ),
        PrismCollection(
            "pm-security",
            "高级重启与锁屏安全",
            listOf(
                PrismNode.Toggle(
                    label = NodeLabel("adv-reboot", "高级重启菜单", "包含 SystemUI、Recovery、Bootloader、Fastbootd 与下载模式"),
                    checked = advancedReboot,
                    onChange = { v ->
                        advancedReboot = v
                        putSysInt(context, Settings.System.ADVANCED_REBOOT, if (v) 1 else 0)
                    },
                ),
                PrismNode.Toggle(
                    label = NodeLabel("adv-reboot-sec", "安全锁屏允许高级重启", "关闭时需先解锁才能进入 Recovery / Bootloader"),
                    checked = advRebootSecured,
                    onChange = { v ->
                        advRebootSecured = v
                        putSecInt(context, KEY_ADV_REBOOT_SECURED, if (v) 1 else 0)
                    },
                    enabled = advancedReboot,
                ),
                PrismNode.Toggle(
                    label = NodeLabel("ls-power-menu", "锁屏界面允许呼出电源菜单"),
                    checked = lockscreenPowerMenu,
                    onChange = { v ->
                        lockscreenPowerMenu = v
                        putSysInt(context, Settings.System.LOCKSCREEN_ENABLE_POWER_MENU, if (v) 1 else 0)
                    },
                ),
            ),
        ),
        PrismCollection(
            "pm-actions",
            "可用操作项（勾选后可展示与排版）",
            ALL_ACTIONS.map { entry ->
                val checked = entry.key in enabledActions
                PrismNode.Toggle(
                    label = NodeLabel("act-${entry.key}", entry.title, entry.summary),
                    checked = checked,
                    onChange = { v ->
                        val next = if (v) enabledActions + entry.key else enabledActions - entry.key
                        enabledActions = next
                        saveEnabledActions(context, next)
                    },
                )
            },
        ),
        PrismCollection(
            "pm-reset",
            "重置",
            listOf(
                PrismNode.Action(
                    label = NodeLabel("reset", "恢复电源菜单默认设置", "恢复默认操作项与视觉参数", "↺"),
                    invoke = {
                        useCompose = true
                        styleIdx = 0
                        columns = 4f
                        cornerDp = 24f
                        dimPct = 42f
                        slideConfirm = true
                        showEdit = true
                        glassIdx = 0
                        advRebootSecured = false
                        enabledActions = DEFAULT_ACTIONS.split('|').toSet()
                        putSecInt(context, KEY_USE_COMPOSE, 1)
                        putSecInt(context, KEY_STYLE, -1)
                        putSecInt(context, KEY_COLUMNS, 0)
                        putSecInt(context, KEY_CORNER_DP, 0)
                        putSecInt(context, KEY_DIM_PCT, -1)
                        putSecInt(context, KEY_SLIDE_CONFIRM, -1)
                        putSecInt(context, KEY_SHOW_EDIT, -1)
                        putSecInt(context, KEY_GLASS, -1)
                        putSecInt(context, KEY_ADV_REBOOT_SECURED, 0)
                        Settings.Secure.putStringForUser(
                            context.contentResolver,
                            KEY_ACTIONS,
                            DEFAULT_ACTIONS,
                            UserHandle.myUserId(),
                        )
                    },
                ),
            ),
        ),
    )

    PrismHost(
        shell = PrismShell(
            title = "电源菜单自定义",
            sections = listOf(PrismSection("power-menu", "电源菜单", "", collections)),
            selectedSection = "power-menu",
            onSelectSection = {},
            commands = listOf(PrismNode.Action(NodeLabel("back", "返回"), onNavigateUp)),
        ),
        archetype = archetype,
    )
}
