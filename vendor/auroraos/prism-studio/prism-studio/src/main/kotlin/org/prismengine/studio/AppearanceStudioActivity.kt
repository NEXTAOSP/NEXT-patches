// SPDX-License-Identifier: Apache-2.0
package org.prismengine.studio

import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prismengine.bridge.PrismSystemBridge
import org.prismengine.core.BaselineMd3eArchetype
import org.prismengine.core.resolvePrismColorScheme
import org.prismengine.runtime.PackSnapshot
import org.prismengine.runtime.PrismThemePublication
import org.prismengine.runtime.SystemCornersSpec
import org.prismengine.runtime.SystemNavigationSpec
import org.prismengine.runtime.SystemStatusIconsSpec
import org.prismengine.runtime.SystemVolumePanelSpec

/**
 * Standalone Appearance, Corners & Classic Interaction Studio
 * (`org.nextaosp.action.APPEARANCE_STUDIO`).
 *
 * Covers PixelMotionSuite v2.5/v2.6 system appearance controls (Kyant Capsule G2 continuous
 * corners, launcher icon & search bar radius, Google Blue classic palette, portrait volume bar
 * offset/length, Android 10 gesture pill/back arrow/assist corners, and Android 10 status icons)
 * backed by `/data/system/prism/active/{corners,navigation,status_icons,volume_panel}.json`.
 */
class AppearanceStudioActivity : ComponentActivity() {
    private val requestedTab = mutableStateOf(AppearanceStudioTab.CORNERS)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        window.setBackgroundDrawable(
            ColorDrawable(if (night) 0xFF141218.toInt() else 0xFFFEF7FF.toInt()),
        )
        enableEdgeToEdge()
        parseIntent(intent)
        val bridge = PrismSystemBridge(applicationContext)
        setContent {
            AppearanceStudioRoot(
                bridge = bridge,
                initialTab = requestedTab.value,
                onClose = { finish() },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIntent(intent)
    }

    private fun parseIntent(intent: Intent?) {
        val raw = (intent?.getStringExtra("section") ?: intent?.getStringExtra("tab"))?.lowercase()
        requestedTab.value = when (raw) {
            "navigation", "nav", "gesture", "back" -> AppearanceStudioTab.NAVIGATION
            "status_icons", "status", "statusbar" -> AppearanceStudioTab.STATUS_ICONS
            "volume", "palette", "volume_palette" -> AppearanceStudioTab.VOLUME_PALETTE
            else -> AppearanceStudioTab.CORNERS
        }
    }

    companion object {
        const val ACTION_APPEARANCE_STUDIO = "org.nextaosp.action.APPEARANCE_STUDIO"
        const val KEY_GOOGLE_BLUE_CLASSIC = "nextaosp_google_blue_classic"
        const val KEY_PRISM_FOLLOW_SYSTEM_COLORS = "prism_follow_system_colors"
    }
}

private enum class AppearanceStudioTab(val label: String, val glyph: String) {
    CORNERS("平滑圆角", "◫"),
    NAVIGATION("导航与返回", "〰"),
    STATUS_ICONS("状态栏图标", "▤"),
    VOLUME_PALETTE("音量与配色", "◈"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AppearanceStudioRoot(
    bridge: PrismSystemBridge,
    initialTab: AppearanceStudioTab,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot by remember(context.applicationContext) {
        PrismThemePublication.observe(context.applicationContext)
    }.collectAsState(initial = PackSnapshot())
    val appearance = remember(snapshot, context.packageName) {
        runCatching {
            snapshot.pack?.resolveForApp(context.packageName)?.appearance
        }.getOrNull() ?: BaselineMd3eArchetype.appearance
    }
    val prismColors = resolvePrismColorScheme(appearance)

    var activeTab by rememberSaveable { mutableStateOf(initialTab) }
    var corners by remember { mutableStateOf(SystemCornersSpec()) }
    var navigation by remember { mutableStateOf(SystemNavigationSpec()) }
    var statusIcons by remember { mutableStateOf(SystemStatusIconsSpec()) }
    var volumePanel by remember { mutableStateOf(SystemVolumePanelSpec()) }
    var googleBlueClassic by remember {
        mutableStateOf(
            Settings.Secure.getInt(context.contentResolver, AppearanceStudioActivity.KEY_GOOGLE_BLUE_CLASSIC, 0) != 0,
        )
    }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialTab) { activeTab = initialTab }

    LaunchedEffect(bridge) {
        withContext(Dispatchers.IO) {
            val c = runCatching { bridge.readActiveCorners() }.getOrDefault(SystemCornersSpec())
            val n = runCatching { bridge.readActiveNavigation() }.getOrDefault(SystemNavigationSpec())
            val s = runCatching { bridge.readActiveStatusIcons() }.getOrDefault(SystemStatusIconsSpec())
            val vRaw = runCatching { bridge.readActiveVolumePanel() }.getOrDefault(SystemVolumePanelSpec())
            val cr = context.contentResolver
            val vStyle = runCatching { Settings.Secure.getInt(cr, "aurora_volume_panel_style", vRaw.style) }.getOrDefault(vRaw.style).coerceIn(0, 4)
            val vGlass = runCatching { Settings.Secure.getInt(cr, "aurora_volume_panel_glass", if (vRaw.useGlass) 1 else 0) != 0 }.getOrDefault(vRaw.useGlass)
            val vCorner = runCatching { Settings.Secure.getInt(cr, "aurora_volume_panel_corner_dp", vRaw.cornerRadiusDp) }.getOrDefault(vRaw.cornerRadiusDp)
            val v = vRaw.copy(style = vStyle, useGlass = vGlass, cornerRadiusDp = vCorner)
            withContext(Dispatchers.Main) {
                corners = c
                navigation = n
                statusIcons = s
                volumePanel = v
            }
        }
    }

    fun saveCorners(next: SystemCornersSpec, msg: String = "圆角配置已实时同步至 corners.json") {
        corners = next
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { bridge.writeActiveCorners(next) }.getOrDefault(false) }
            statusMessage = if (ok) msg else "已更新预览（写入 corners.json 需系统权限）"
        }
    }

    fun saveNavigation(next: SystemNavigationSpec, msg: String = "导航与返回配置已同步至 navigation.json") {
        navigation = next
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { bridge.writeActiveNavigation(next) }.getOrDefault(false) }
            statusMessage = if (ok) msg else "已更新预览（写入 navigation.json 需系统权限）"
        }
    }

    fun saveStatusIcons(next: SystemStatusIconsSpec, msg: String = "状态栏图标配置已同步至 status_icons.json") {
        statusIcons = next
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { bridge.writeActiveStatusIcons(next) }.getOrDefault(false) }
            statusMessage = if (ok) msg else "已更新预览（写入 status_icons.json 需系统权限）"
        }
    }

    fun saveVolumePanel(next: SystemVolumePanelSpec, msg: String = "音量面板配置已同步至 volume_panel.json") {
        volumePanel = next
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { bridge.writeActiveVolumePanel(next) }.getOrDefault(false) }
            runCatching {
                Settings.Secure.putInt(context.contentResolver, "aurora_volume_panel_style", next.style)
                Settings.Secure.putInt(context.contentResolver, "aurora_volume_panel_glass", if (next.useGlass) 1 else 0)
                Settings.Secure.putInt(context.contentResolver, "aurora_volume_panel_corner_dp", next.cornerRadiusDp)
            }
            statusMessage = if (ok) msg else "已更新预览（写入 volume_panel.json 需系统权限）"
        }
    }

    MaterialTheme(colorScheme = prismColors) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "外观与交互工坊",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Capsule 平滑圆角 · 经典导航与图标 · 音量条与配色",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = onClose) { Text("完成") }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppearanceStudioTab.entries.forEach { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text("${tab.glyph} ${tab.label}") },
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (activeTab) {
                        AppearanceStudioTab.CORNERS -> CornersPane(
                            corners = corners,
                            onPreview = { corners = it },
                            onCommit = { saveCorners(corners) },
                            onUpdate = { transform -> saveCorners(transform(corners)) },
                            onReset = { saveCorners(SystemCornersSpec(), "已恢复系统默认圆角") },
                        )

                        AppearanceStudioTab.NAVIGATION -> NavigationPane(
                            nav = navigation,
                            onPreview = { navigation = it },
                            onCommit = { saveNavigation(navigation) },
                            onUpdate = { transform -> saveNavigation(transform(navigation)) },
                            onReset = { saveNavigation(SystemNavigationSpec(), "已恢复系统默认导航与返回样式") },
                        )

                        AppearanceStudioTab.STATUS_ICONS -> StatusIconsPane(
                            spec = statusIcons,
                            onUpdate = { transform -> saveStatusIcons(transform(statusIcons)) },
                            onReset = { saveStatusIcons(SystemStatusIconsSpec(), "已恢复系统默认状态栏图标") },
                        )

                        AppearanceStudioTab.VOLUME_PALETTE -> VolumeAndPalettePane(
                            vp = volumePanel,
                            googleBlueClassic = googleBlueClassic,
                            onPreviewVolume = { volumePanel = it },
                            onCommitVolume = { saveVolumePanel(volumePanel) },
                            onUpdateVolume = { transform -> saveVolumePanel(transform(volumePanel)) },
                            onResetVolume = { saveVolumePanel(SystemVolumePanelSpec(), "已恢复音量条默认位置与长度") },
                            onGoogleBlueToggle = { enabled ->
                                googleBlueClassic = enabled
                                runCatching {
                                    Settings.Secure.putInt(
                                        context.contentResolver,
                                        AppearanceStudioActivity.KEY_GOOGLE_BLUE_CLASSIC,
                                        if (enabled) 1 else 0,
                                    )
                                    Settings.Secure.putInt(
                                        context.contentResolver,
                                        AppearanceStudioActivity.KEY_PRISM_FOLLOW_SYSTEM_COLORS,
                                        if (enabled) 0 else 1,
                                    )
                                    val raw = Settings.Secure.getString(
                                        context.contentResolver,
                                        Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES,
                                    )
                                    val obj = runCatching { org.json.JSONObject(raw ?: "{}") }
                                        .getOrDefault(org.json.JSONObject())
                                    if (enabled) {
                                        obj.put("android.theme.customization.system_palette", "1A73E8")
                                        obj.put("android.theme.customization.accent_color", "1A73E8")
                                        obj.put("android.theme.customization.color_source", "preset")
                                        obj.put("android.theme.customization.theme_style", "TONAL_SPOT")
                                    } else {
                                        obj.remove("android.theme.customization.system_palette")
                                        obj.remove("android.theme.customization.accent_color")
                                        obj.put("android.theme.customization.color_source", "home_wallpaper")
                                    }
                                    Settings.Secure.putString(
                                        context.contentResolver,
                                        Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES,
                                        obj.toString(),
                                    )
                                }
                                statusMessage = if (enabled) {
                                    "已启用固定谷歌蓝经典配色（#1A73E8，关闭壁纸动态取色）"
                                } else {
                                    "已恢复系统 Monet 壁纸动态配色"
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CornersPane(
    corners: SystemCornersSpec,
    onPreview: (SystemCornersSpec) -> Unit,
    onCommit: () -> Unit,
    onUpdate: ((SystemCornersSpec) -> SystemCornersSpec) -> Unit,
    onReset: () -> Unit,
) {
    var expandPerSurface by rememberSaveable { mutableStateOf(false) }
    val effSys = if (corners.enabled) corners.systemRadiusDp else 16
    val effIcon = if (corners.enabled) (corners.launcherIconRadiusDp ?: corners.systemRadiusDp) else 14
    val effSearch = if (corners.enabled) (corners.searchBarRadiusDp ?: effIcon) else 24

    // Live geometry preview
    StudioCard("平滑圆角实时示意（${cornerProfileLabel(corners.profile)}）") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .height(64.dp)
                    .clip(RoundedCornerShape(effSys.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Column {
                    Text("通知与卡片", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Text("${effSys} dp", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(effIcon.coerceAtMost(28).dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(effIcon.coerceAtMost(28).dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("图标", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(effSearch.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Text("搜索栏 ${effSearch}dp", fontSize = 11.sp)
            }
        }
    }

    StudioCard("统一系统圆角与图标圆角（v2.6）") {
        StudioToggleRow(
            title = "启用统一系统圆角",
            subtitle = "接管通知、磁贴、滑块、音量面板、系统对话框、多任务卡片与桌面图标，关闭恢复系统值",
            checked = corners.enabled,
            onCheckedChange = { en -> onUpdate { it.copy(enabled = en) } },
        )
        Text("圆角曲线类型", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("capsule_g2", "circular", "squircle").forEach { p ->
                FilterChip(
                    selected = corners.profile == p,
                    enabled = corners.enabled,
                    onClick = { onUpdate { it.copy(profile = p) } },
                    label = { Text(cornerProfileLabel(p)) },
                )
            }
        }
        StudioSliderRow(
            label = "系统圆角半径（0 dp 为直角，默认 8 dp）",
            valueText = "${corners.systemRadiusDp} dp",
            value = corners.systemRadiusDp.toFloat(),
            range = 0f..36f,
            enabled = corners.enabled,
            onValueChange = { onPreview(corners.copy(systemRadiusDp = it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 4, 8, 12, 20, 28).forEach { presetDp ->
                FilterChip(
                    selected = corners.systemRadiusDp == presetDp,
                    enabled = corners.enabled,
                    onClick = { onUpdate { it.copy(systemRadiusDp = presetDp) } },
                    label = { Text(if (presetDp == 0) "0 直角" else "${presetDp}dp") },
                )
            }
        }
        HorizontalDivider()
        val independentIcon = corners.launcherIconRadiusDp != null
        StudioToggleRow(
            title = "独立设置桌面图标与搜索栏圆角",
            subtitle = if (independentIcon) "当前独立值 ${corners.launcherIconRadiusDp} dp（适用于桌面、Dock、抽屉与搜索栏）" else "当前跟随系统圆角 (${corners.systemRadiusDp} dp)",
            checked = independentIcon,
            enabled = corners.enabled,
            onCheckedChange = { indep ->
                onUpdate { it.copy(launcherIconRadiusDp = if (indep) it.systemRadiusDp else null) }
            },
        )
        if (independentIcon) {
            StudioSliderRow(
                label = "桌面图标圆角半径（0 dp 为直角）",
                valueText = "${corners.launcherIconRadiusDp} dp",
                value = (corners.launcherIconRadiusDp ?: corners.systemRadiusDp).toFloat(),
                range = 0f..32f,
                enabled = corners.enabled,
                onValueChange = { onPreview(corners.copy(launcherIconRadiusDp = it.roundToInt())) },
                onValueChangeFinished = onCommit,
            )
        }
        ExpandToggleButton("Prism 分部位圆角覆写与平滑曲率", expandPerSurface) { expandPerSurface = !expandPerSurface }
        if (expandPerSurface) {
            HorizontalDivider()
            StudioSliderRow(
                label = "Capsule G2 曲率扩展系数",
                valueText = String.format(Locale.US, "%.2f", corners.capsuleExtension),
                value = corners.capsuleExtension,
                range = 0.2f..0.9f,
                enabled = corners.enabled && corners.profile == "capsule_g2",
                onValueChange = {
                    val v = (it * 50f).roundToInt() / 50f
                    onPreview(corners.copy(capsuleExtension = v))
                },
                onValueChangeFinished = onCommit,
            )
            OptionalRadiusRow(
                label = "通知卡片独立圆角",
                value = corners.notificationRadiusDp,
                fallback = corners.systemRadiusDp,
                enabled = corners.enabled,
                onChange = { v -> onPreview(corners.copy(notificationRadiusDp = v)) },
                onCommit = onCommit,
                onClear = { onUpdate { it.copy(notificationRadiusDp = null) } },
            )
            OptionalRadiusRow(
                label = "QS 磁贴独立圆角",
                value = corners.qsTileRadiusDp,
                fallback = corners.systemRadiusDp,
                enabled = corners.enabled,
                onChange = { v -> onPreview(corners.copy(qsTileRadiusDp = v)) },
                onCommit = onCommit,
                onClear = { onUpdate { it.copy(qsTileRadiusDp = null) } },
            )
            OptionalRadiusRow(
                label = "多任务缩略图独立圆角",
                value = corners.recentsCardRadiusDp,
                fallback = corners.systemRadiusDp,
                enabled = corners.enabled,
                onChange = { v -> onPreview(corners.copy(recentsCardRadiusDp = v)) },
                onCommit = onCommit,
                onClear = { onUpdate { it.copy(recentsCardRadiusDp = null) } },
            )
            OptionalRadiusRow(
                label = "桌面搜索栏独立圆角",
                value = corners.searchBarRadiusDp,
                fallback = corners.launcherIconRadiusDp ?: corners.systemRadiusDp,
                enabled = corners.enabled,
                onChange = { v -> onPreview(corners.copy(searchBarRadiusDp = v)) },
                onCommit = onCommit,
                onClear = { onUpdate { it.copy(searchBarRadiusDp = null) } },
            )
        }
        OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
            Text("↺ 恢复默认圆角配置")
        }
    }
}

@Composable
private fun OptionalRadiusRow(
    label: String,
    value: Int?,
    fallback: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    onCommit: () -> Unit,
    onClear: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (value == null) "$label（跟随 ${fallback}dp）" else "$label：${value} dp",
                style = MaterialTheme.typography.bodySmall,
            )
            if (value != null) {
                TextButton(onClick = onClear, enabled = enabled) { Text("跟随全局") }
            }
        }
        Slider(
            value = (value ?: fallback).toFloat().coerceIn(0f, 36f),
            onValueChange = { onChange(it.roundToInt()) },
            onValueChangeFinished = onCommit,
            valueRange = 0f..36f,
            enabled = enabled,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NavigationPane(
    nav: SystemNavigationSpec,
    onPreview: (SystemNavigationSpec) -> Unit,
    onCommit: () -> Unit,
    onUpdate: ((SystemNavigationSpec) -> SystemNavigationSpec) -> Unit,
    onReset: () -> Unit,
) {
    var expandPill by rememberSaveable { mutableStateOf(false) }
    var expandBack by rememberSaveable { mutableStateOf(false) }

    StudioCard("手势导航条（安卓 10 细条与 1px 占位）") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("stock" to "系统默认", "classic_a10" to "安卓 10 细条 (72×2dp)", "custom" to "自定义尺寸").forEach { (id, label) ->
                FilterChip(
                    selected = nav.gesturePill.style == id,
                    onClick = {
                        onUpdate {
                            val pill = if (id == "classic_a10") {
                                it.gesturePill.copy(style = id, widthDp = 72, heightDp = 2, bottomMarginDp = 6, frameHeightDp = 16, minimalInset = true)
                            } else {
                                it.gesturePill.copy(style = id)
                            }
                            it.copy(gesturePill = pill)
                        }
                    },
                    label = { Text(label) },
                )
            }
        }
        StudioToggleRow(
            title = "极小 1 像素导航栏占位",
            subtitle = "减少应用底部黑边，同时保留系统手势识别区域与收起方向",
            checked = nav.gesturePill.minimalInset,
            enabled = nav.gesturePill.style != "stock",
            onCheckedChange = { en -> onUpdate { it.copy(gesturePill = it.gesturePill.copy(minimalInset = en)) } },
        )
        ExpandToggleButton("导航条尺寸精细参数", expandPill) { expandPill = !expandPill }
        if (expandPill) {
            HorizontalDivider()
            StudioSliderRow(
                label = "导航条长度",
                valueText = "${nav.gesturePill.widthDp} dp",
                value = nav.gesturePill.widthDp.toFloat(),
                range = 40f..140f,
                enabled = nav.gesturePill.style != "stock",
                onValueChange = {
                    onPreview(nav.copy(gesturePill = nav.gesturePill.copy(style = "custom", widthDp = it.roundToInt())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "导航条粗细",
                valueText = "${nav.gesturePill.heightDp} dp",
                value = nav.gesturePill.heightDp.toFloat(),
                range = 1f..6f,
                enabled = nav.gesturePill.style != "stock",
                onValueChange = {
                    onPreview(nav.copy(gesturePill = nav.gesturePill.copy(style = "custom", heightDp = it.roundToInt())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "距底边高度",
                valueText = "${nav.gesturePill.bottomMarginDp} dp",
                value = nav.gesturePill.bottomMarginDp.toFloat(),
                range = 2f..18f,
                enabled = nav.gesturePill.style != "stock",
                onValueChange = {
                    onPreview(nav.copy(gesturePill = nav.gesturePill.copy(style = "custom", bottomMarginDp = it.roundToInt())))
                },
                onValueChangeFinished = onCommit,
            )
        }
    }

    StudioCard("返回手势箭头（安卓 10 细线弹簧）") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("stock" to "系统默认", "classic_a10" to "安卓 10 细线箭头", "custom" to "自定义参数").forEach { (id, label) ->
                FilterChip(
                    selected = nav.backArrow.style == id,
                    onClick = { onUpdate { it.copy(backArrow = it.backArrow.copy(style = id)) } },
                    label = { Text(label) },
                )
            }
        }
        ExpandToggleButton("返回箭头几何与弹簧参数", expandBack) { expandBack = !expandBack }
        if (expandBack) {
            HorizontalDivider()
            StudioSliderRow(
                label = "箭头线宽",
                valueText = String.format(Locale.US, "%.1f dp", nav.backArrow.strokeWidthDp),
                value = nav.backArrow.strokeWidthDp,
                range = 1f..5f,
                enabled = nav.backArrow.style != "stock",
                onValueChange = {
                    val v = (it * 10f).roundToInt() / 10f
                    onPreview(nav.copy(backArrow = nav.backArrow.copy(style = "custom", strokeWidthDp = v)))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "箭头尺寸",
                valueText = String.format(Locale.US, "%.0f dp", nav.backArrow.arrowLengthDp),
                value = nav.backArrow.arrowLengthDp,
                range = 6f..20f,
                enabled = nav.backArrow.style != "stock",
                onValueChange = {
                    onPreview(nav.copy(backArrow = nav.backArrow.copy(style = "custom", arrowLengthDp = it.roundToInt().toFloat())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "收缩弹簧刚度",
                valueText = "${nav.backArrow.springStiffness.roundToInt()}",
                value = nav.backArrow.springStiffness,
                range = 200f..1400f,
                enabled = nav.backArrow.style != "stock",
                onValueChange = {
                    onPreview(nav.copy(backArrow = nav.backArrow.copy(style = "custom", springStiffness = it.roundToInt().toFloat())))
                },
                onValueChangeFinished = onCommit,
            )
        }
    }

    StudioCard("安卓 10 助手边角提示（与锁屏工坊同步）") {
        StudioToggleRow(
            title = "启用左右下角弧形助手提示",
            subtitle = "亮屏锁屏与普通桌面显示四段回弹弧线，进入应用/抽屉/多任务自动隐藏",
            checked = nav.assistCorners.enabled,
            onCheckedChange = { en -> onUpdate { it.copy(assistCorners = it.assistCorners.copy(enabled = en)) } },
        )
        StudioToggleRow(
            title = "在普通桌面显示（随导航条反色）",
            checked = nav.assistCorners.showOnHome,
            enabled = nav.assistCorners.enabled,
            onCheckedChange = { en -> onUpdate { it.copy(assistCorners = it.assistCorners.copy(showOnHome = en)) } },
        )
    }

    OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
        Text("↺ 恢复导航与返回默认样式")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusIconsPane(
    spec: SystemStatusIconsSpec,
    onUpdate: ((SystemStatusIconsSpec) -> SystemStatusIconsSpec) -> Unit,
    onReset: () -> Unit,
) {
    StudioCard("状态栏图标风格（安卓 10 经典与主题矢量）") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("stock" to "系统默认", "classic_a10" to "安卓 10 经典（含竖向电池）", "custom" to "跟随主题矢量").forEach { (id, label) ->
                FilterChip(
                    selected = spec.style == id,
                    onClick = { onUpdate { it.copy(style = id) } },
                    label = { Text(label) },
                )
            }
        }
        HorizontalDivider()
        Text("Wi-Fi 图标", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("inherit" to "跟随总风格", "stock" to "原生", "classic_a10" to "A10 经典", "custom" to "主题").forEach { (id, label) ->
                FilterChip(
                    selected = spec.wifiStyle == id,
                    onClick = { onUpdate { it.copy(wifiStyle = id) } },
                    label = { Text(label) },
                )
            }
        }
        Text("移动信号图标", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("inherit" to "跟随总风格", "stock" to "原生", "classic_a10" to "A10 经典", "custom" to "主题").forEach { (id, label) ->
                FilterChip(
                    selected = spec.signalStyle == id,
                    onClick = { onUpdate { it.copy(signalStyle = id) } },
                    label = { Text(label) },
                )
            }
        }
        Text("电池图标样式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "inherit" to "跟随总风格",
                "stock" to "原生",
                "classic_a10" to "A10 竖向",
                "vertical" to "极简竖向",
                "circle" to "环形",
            ).forEach { (id, label) ->
                FilterChip(
                    selected = spec.batteryStyle == id,
                    onClick = { onUpdate { it.copy(batteryStyle = id) } },
                    label = { Text(label) },
                )
            }
        }
        StudioToggleRow(
            title = "同步应用到锁屏状态栏",
            checked = spec.applyToLockscreen,
            onCheckedChange = { en -> onUpdate { it.copy(applyToLockscreen = en) } },
        )
        StudioToggleRow(
            title = "同步应用到下拉控制中心状态栏",
            checked = spec.applyToShade,
            onCheckedChange = { en -> onUpdate { it.copy(applyToShade = en) } },
        )
        OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
            Text("↺ 恢复默认状态栏图标")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VolumeAndPalettePane(
    vp: SystemVolumePanelSpec,
    googleBlueClassic: Boolean,
    onPreviewVolume: (SystemVolumePanelSpec) -> Unit,
    onCommitVolume: () -> Unit,
    onUpdateVolume: ((SystemVolumePanelSpec) -> SystemVolumePanelSpec) -> Unit,
    onResetVolume: () -> Unit,
    onGoogleBlueToggle: (Boolean) -> Unit,
) {
    // Live portrait volume position schematic
    StudioCard("竖屏音量条位置与长度（v2.5 / v2.6）") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(
                text = "偏移 ${vp.portraitOffsetDp} dp · 长度 ${vp.portraitLengthDp} dp",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp),
            )
            val previewHeightDp = (vp.portraitLengthDp / 3.2f).coerceIn(36f, 116f)
            val previewOffsetDp = (vp.portraitOffsetDp / 8f).coerceIn(-30f, 30f)
            Box(
                modifier = Modifier
                    .padding(end = 16.dp)
                    .offset(y = previewOffsetDp.dp)
                    .width(16.dp)
                    .height(previewHeightDp.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }

        StudioSliderRow(
            label = "竖屏纵向位置偏移（负值上移，正值下移）",
            valueText = "${vp.portraitOffsetDp} dp",
            value = vp.portraitOffsetDp.toFloat(),
            range = -240f..240f,
            onValueChange = { onPreviewVolume(vp.copy(portraitOffsetDp = (it / 4f).roundToInt() * 4)) },
            onValueChangeFinished = onCommitVolume,
        )
        StudioSliderRow(
            label = "竖屏滑块长度（默认 254 dp）",
            valueText = "${vp.portraitLengthDp} dp",
            value = vp.portraitLengthDp.toFloat().coerceIn(120f, 420f),
            range = 120f..420f,
            onValueChange = { onPreviewVolume(vp.copy(portraitLengthDp = (it / 2f).roundToInt() * 2)) },
            onValueChangeFinished = onCommitVolume,
        )
        HorizontalDivider()
        Text("音量面板样式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "原生 AOSP", 1 to "Expandable", 2 to "One UI", 3 to "MyUI", 4 to "ColorOS").forEach { (id, label) ->
                FilterChip(
                    selected = vp.style == id,
                    onClick = { onUpdateVolume { it.copy(style = id) } },
                    label = { Text(label) },
                )
            }
        }
        StudioToggleRow(
            title = "音量面板启用 Prism 液态玻璃",
            checked = vp.useGlass,
            onCheckedChange = { en -> onUpdateVolume { it.copy(useGlass = en) } },
        )
        OutlinedButton(onClick = onResetVolume, modifier = Modifier.fillMaxWidth()) {
            Text("↺ 恢复音量条默认位置（0 dp / 254 dp）")
        }
    }

    StudioCard("固定配色预设（谷歌蓝经典）") {
        StudioToggleRow(
            title = "固定谷歌蓝配色",
            subtitle = "强调色固定为谷歌蓝，浅色纯白底、深色中性黑灰底，停用壁纸动态取色；关闭后恢复 Monet 动态配色",
            checked = googleBlueClassic,
            onCheckedChange = onGoogleBlueToggle,
        )
    }
}

private fun cornerProfileLabel(profile: String): String = when (profile) {
    "capsule_g2" -> "Capsule G2 平滑"
    "circular" -> "标准圆弧"
    "squircle" -> "超椭圆"
    else -> profile
}
