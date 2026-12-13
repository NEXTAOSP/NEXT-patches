/*
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.uwuaosp.settingsext.volumepanel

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

private const val KEY_STYLE = "aurora_volume_panel_style"
private const val KEY_ON_LEFT = "volume_panel_on_left"
private const val KEY_TIMEOUT_MS = "aurora_volume_panel_timeout_ms"
private const val KEY_GLASS = "aurora_volume_panel_glass"
private const val KEY_CORNER_DP = "aurora_volume_panel_corner_dp"
private const val KEY_COS_SLIM = "aurora_volume_panel_cos_slim"
private const val KEY_COS_WIDEN = "aurora_volume_panel_cos_widen"

class VolumePanelSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SettingsExtTheme {
                VolumePanelSettingsScreen(onNavigateUp = ::finish)
            }
        }
    }
}

private fun getSecInt(context: Context, key: String, def: Int): Int =
    Settings.Secure.getIntForUser(context.contentResolver, key, def, UserHandle.myUserId())

private fun putSecInt(context: Context, key: String, value: Int) {
    Settings.Secure.putIntForUser(context.contentResolver, key, value, UserHandle.myUserId())
}

@Composable
private fun VolumePanelSettingsScreen(onNavigateUp: () -> Unit) {
    val context = LocalContext.current
    val updates = remember(context.applicationContext) {
        PrismThemePublication.observe(context.applicationContext)
    }
    val snapshot by updates.collectAsState(initial = PackSnapshot())
    val archetype = remember(snapshot, context.packageName) {
        runCatching { snapshot.archetype(context.packageName) }.getOrDefault(BaselineMd3eArchetype)
    }

    // UI index: 0 = Follow Prism (-1), 1 = Default AOSP (0), 2 = Expandable (1), 3 = One UI (2), 4 = MyUI (3), 5 = ColorOS (4)
    var styleIdx by remember {
        mutableIntStateOf((getSecInt(context, KEY_STYLE, -1) + 1).coerceIn(0, 5))
    }
    // UI index: 0 = Follow System/Prism (-1), 1 = Right (0), 2 = Left (1)
    var sideIdx by remember {
        mutableIntStateOf((getSecInt(context, KEY_ON_LEFT, -1) + 1).coerceIn(0, 2))
    }
    var timeoutSec by remember {
        val raw = getSecInt(context, KEY_TIMEOUT_MS, 0)
        mutableFloatStateOf(if (raw <= 0) 3.0f else (raw / 1000f).coerceIn(1.5f, 10f))
    }
    var glassIdx by remember {
        // 0 = Follow Prism (-1), 1 = Off (0), 2 = On (1)
        mutableIntStateOf((getSecInt(context, KEY_GLASS, -1) + 1).coerceIn(0, 2))
    }
    var cornerDp by remember {
        mutableFloatStateOf(getSecInt(context, KEY_CORNER_DP, 0).coerceIn(0, 36).toFloat())
    }
    var cosSlim by remember { mutableStateOf(getSecInt(context, KEY_COS_SLIM, 1) != 0) }
    var cosWiden by remember { mutableStateOf(getSecInt(context, KEY_COS_WIDEN, 1) != 0) }

    val collections = listOf(
        PrismCollection(
            "vp-style",
            "面板样式与位置",
            listOf(
                PrismNode.Choice(
                    label = NodeLabel("style", "音量面板样式", "来自 PenguinOS 多样式，支持随 Prism 主题联动"),
                    options = listOf("跟随 Prism 主题", "原生 AOSP", "Expandable 胶囊", "One UI 卡片", "MyUI 极简", "ColorOS 液态条"),
                    selected = styleIdx,
                    onSelect = { idx ->
                        styleIdx = idx
                        putSecInt(context, KEY_STYLE, idx - 1)
                    },
                ),
                PrismNode.Choice(
                    label = NodeLabel("side", "显示位置", "自由切换左侧或右侧弹出"),
                    options = listOf("跟随系统/主题", "右侧", "左侧"),
                    selected = sideIdx,
                    onSelect = { idx ->
                        sideIdx = idx
                        putSecInt(context, KEY_ON_LEFT, idx - 1)
                    },
                ),
                PrismNode.Slider(
                    label = NodeLabel("timeout", "自动隐藏延时", "无操作后音量条自动收起时间"),
                    value = timeoutSec,
                    range = 1.5f..10.0f,
                    onChange = { v ->
                        val snapped = (v * 2f).roundToInt() / 2f
                        timeoutSec = snapped
                        putSecInt(context, KEY_TIMEOUT_MS, (snapped * 1000f).roundToInt())
                    },
                    unit = " s",
                    steps = 16,
                ),
            ),
        ),
        PrismCollection(
            "vp-prism",
            "Prism 液态玻璃与外观",
            listOf(
                PrismNode.Choice(
                    label = NodeLabel("glass", "Prism 液态玻璃光学", "联动 Prism Studio 的 Kyant0 模糊与高光参数"),
                    options = listOf("跟随 Prism 主题", "关闭", "强制开启"),
                    selected = glassIdx,
                    onSelect = { idx ->
                        glassIdx = idx
                        putSecInt(context, KEY_GLASS, idx - 1)
                    },
                ),
                PrismNode.Slider(
                    label = NodeLabel("corner", "自定义圆角半径", "0 dp 表示使用各样式预设圆角"),
                    value = cornerDp,
                    range = 0f..36f,
                    onChange = { v ->
                        val dp = v.roundToInt()
                        cornerDp = dp.toFloat()
                        putSecInt(context, KEY_CORNER_DP, dp)
                    },
                    unit = " dp",
                    steps = 35,
                ),
            ),
        ),
        PrismCollection(
            "vp-cos",
            "ColorOS 灵动条动效",
            listOf(
                PrismNode.Toggle(
                    label = NodeLabel("cos-slim", "连续按键贴边收缩", "连按音量键时平滑收窄为极简贴边条"),
                    checked = cosSlim,
                    onChange = { v ->
                        cosSlim = v
                        putSecInt(context, KEY_COS_SLIM, if (v) 1 else 0)
                    },
                ),
                PrismNode.Toggle(
                    label = NodeLabel("cos-widen", "拖动时弹性加宽", "手指滑动调节音量时轻微放大增强手感"),
                    checked = cosWiden,
                    onChange = { v ->
                        cosWiden = v
                        putSecInt(context, KEY_COS_WIDEN, if (v) 1 else 0)
                    },
                ),
            ),
        ),
        PrismCollection(
            "vp-reset",
            "重置",
            listOf(
                PrismNode.Action(
                    label = NodeLabel("reset", "恢复音量面板默认设置", "清除全部自定义覆写并恢复跟随系统/Prism", "↺"),
                    invoke = {
                        styleIdx = 0
                        sideIdx = 0
                        timeoutSec = 3.0f
                        glassIdx = 0
                        cornerDp = 0f
                        cosSlim = true
                        cosWiden = true
                        putSecInt(context, KEY_STYLE, -1)
                        putSecInt(context, KEY_ON_LEFT, -1)
                        putSecInt(context, KEY_TIMEOUT_MS, 0)
                        putSecInt(context, KEY_GLASS, -1)
                        putSecInt(context, KEY_CORNER_DP, 0)
                        putSecInt(context, KEY_COS_SLIM, 1)
                        putSecInt(context, KEY_COS_WIDEN, 1)
                    },
                ),
            ),
        ),
    )

    PrismHost(
        shell = PrismShell(
            title = "音量面板自定义",
            sections = listOf(PrismSection("volume-panel", "音量面板", "", collections)),
            selectedSection = "volume-panel",
            onSelectSection = {},
            commands = listOf(PrismNode.Action(NodeLabel("back", "返回"), onNavigateUp)),
        ),
        archetype = archetype,
    )
}
