// SPDX-License-Identifier: Apache-2.0
package org.prismengine.studio

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prismengine.bridge.PrismSystemBridge
import org.prismengine.core.BaselineMd3eArchetype
import org.prismengine.core.resolvePrismColorScheme
import org.prismengine.runtime.MotionCurveSpec
import org.prismengine.runtime.PackSnapshot
import org.prismengine.runtime.PrismThemePublication
import org.prismengine.runtime.SystemHomeLandingMotionSpec
import org.prismengine.runtime.SystemMotionSpec
import org.prismengine.runtime.SystemOpeningMotionSpec
import org.prismengine.runtime.SystemPageRecoilSpec
import org.prismengine.runtime.SystemRecentsDockSpec
import org.prismengine.runtime.SystemSplashLayersSpec
import org.prismengine.runtime.SystemWallpaperZoomSpec
import org.prismengine.runtime.SystemWorkspaceShiftSpec

/**
 * Standalone Motion & Recents Dock Studio (`org.nextaosp.action.MOTION_STUDIO` /
 * `org.nextaosp.action.RECENTS_DOCK_STUDIO`).
 *
 * Replaces PixelMotionSuite v2.6's Motion, Recents, Splash, and AppPickerActivity pages with
 * progressive-disclosure Compose controls backed by `/data/system/prism/active/motion.json`
 * and `Settings.Secure` user overrides.
 */
class MotionStudioActivity : ComponentActivity() {
    private val requestedTab = mutableStateOf(MotionStudioTab.MOTION)
    private val requestedPicker = mutableStateOf(false)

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
            MotionStudioRoot(
                bridge = bridge,
                initialTab = requestedTab.value,
                initialOpenPicker = requestedPicker.value,
                onPickerHandled = { requestedPicker.value = false },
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
        val tabExtra = intent?.getStringExtra("tab")?.lowercase()
        val action = intent?.action
        requestedTab.value = when {
            tabExtra == "recents" || tabExtra == "dock" || tabExtra == "dock_picker" -> MotionStudioTab.RECENTS
            tabExtra == "splash" -> MotionStudioTab.SPLASH
            tabExtra == "motion" -> MotionStudioTab.MOTION
            action == ACTION_RECENTS_DOCK_STUDIO -> MotionStudioTab.RECENTS
            else -> MotionStudioTab.MOTION
        }
        requestedPicker.value = tabExtra == "dock_picker" || intent?.getBooleanExtra("open_picker", false) == true
    }

    companion object {
        const val ACTION_MOTION_STUDIO = "org.nextaosp.action.MOTION_STUDIO"
        const val ACTION_RECENTS_DOCK_STUDIO = "org.nextaosp.action.RECENTS_DOCK_STUDIO"
        const val KEY_RECENTS_CUSTOM_APPS_ENABLED = "nextaosp_recents_custom_apps_enabled"
        const val KEY_RECENTS_CUSTOM_APPS_LIST = "nextaosp_recents_custom_apps_list"
    }
}

private enum class MotionStudioTab(val label: String, val glyph: String) {
    MOTION("桌面与窗口动效", "✦"),
    RECENTS("多任务与 Dock", "◫"),
    SPLASH("启动页分层", "◈"),
}

private data class LaunchableAppEntry(
    val packageName: String,
    val label: String,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MotionStudioRoot(
    bridge: PrismSystemBridge,
    initialTab: MotionStudioTab,
    initialOpenPicker: Boolean,
    onPickerHandled: () -> Unit,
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

    var motion by remember { mutableStateOf(SystemMotionSpec()) }
    var activeTab by rememberSaveable { mutableStateOf(initialTab) }
    var showAppPicker by rememberSaveable { mutableStateOf(initialOpenPicker) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var customAppsEnabled by remember {
        mutableStateOf(
            Settings.Secure.getInt(context.contentResolver, MotionStudioActivity.KEY_RECENTS_CUSTOM_APPS_ENABLED, 0) != 0,
        )
    }
    var customAppsList by remember {
        mutableStateOf(readCustomDockApps(context))
    }

    LaunchedEffect(initialTab) { activeTab = initialTab }
    LaunchedEffect(initialOpenPicker) {
        if (initialOpenPicker) {
            activeTab = MotionStudioTab.RECENTS
            showAppPicker = true
            onPickerHandled()
        }
    }

    LaunchedEffect(bridge) {
        motion = withContext(Dispatchers.IO) {
            runCatching { bridge.readActiveMotion() }.getOrDefault(SystemMotionSpec())
        }
    }

    fun persistMotion(next: SystemMotionSpec, notice: String = "动效配置已实时同步至 motion.json") {
        motion = next
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { bridge.writeActiveMotion(next) }.getOrDefault(false)
            }
            statusMessage = if (ok) notice else "已更新预览（写入 motion.json 需系统权限）"
        }
    }

    fun updateMotion(transform: (SystemMotionSpec) -> SystemMotionSpec) {
        val next = transform(motion)
        if (next != motion) persistMotion(next)
    }

    MaterialTheme(colorScheme = prismColors) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            if (showAppPicker) {
                DockAppOrderScreen(
                    initialSelected = customAppsList,
                    onSave = { updated ->
                        customAppsList = updated
                        writeCustomDockApps(context, updated)
                        if (updated.isNotEmpty() && !customAppsEnabled) {
                            customAppsEnabled = true
                            Settings.Secure.putInt(
                                context.contentResolver,
                                MotionStudioActivity.KEY_RECENTS_CUSTOM_APPS_ENABLED,
                                1,
                            )
                        }
                        showAppPicker = false
                        statusMessage = "已保存 ${updated.size} 个自选 Dock 应用顺序"
                    },
                    onCancel = { showAppPicker = false },
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding(),
                ) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "动效与多任务工坊",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "PixelMotionSuite v2.6 · Prism system.motion.v1",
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

                    // Tab Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MotionStudioTab.entries.forEach { tab ->
                            FilterChip(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                label = { Text("${tab.glyph} ${tab.label}") },
                            )
                        }
                    }

                    // Body
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (activeTab) {
                            MotionStudioTab.MOTION -> MotionAnimationsPane(
                                motion = motion,
                                onPreset = { preset ->
                                    persistMotion(applyMotionPreset(motion, preset), "已切换动效预设：${motionPresetLabel(preset)}")
                                },
                                onPreview = { motion = it },
                                onCommit = { persistMotion(motion) },
                                onUpdate = ::updateMotion,
                                onReset = {
                                    persistMotion(SystemMotionSpec(), "已恢复全部桌面动效默认值")
                                },
                            )

                            MotionStudioTab.RECENTS -> RecentsDockPane(
                                dock = motion.recentsDock,
                                customAppsEnabled = customAppsEnabled,
                                customAppsCount = customAppsList.size,
                                onCustomAppsToggle = { enabled ->
                                    customAppsEnabled = enabled
                                    Settings.Secure.putInt(
                                        context.contentResolver,
                                        MotionStudioActivity.KEY_RECENTS_CUSTOM_APPS_ENABLED,
                                        if (enabled) 1 else 0,
                                    )
                                    statusMessage = if (enabled) "已启用自选应用顺序" else "已切回系统应用建议"
                                },
                                onOpenPicker = { showAppPicker = true },
                                onPreviewDock = { d -> motion = motion.copy(recentsDock = d, preset = "custom") },
                                onCommit = { persistMotion(motion) },
                                onUpdateDock = { transform ->
                                    updateMotion { it.copy(recentsDock = transform(it.recentsDock), preset = "custom") }
                                },
                                onResetDock = {
                                    updateMotion { it.copy(recentsDock = SystemRecentsDockSpec()) }
                                },
                            )

                            MotionStudioTab.SPLASH -> SplashLayersPane(
                                splash = motion.splashLayers,
                                onPreviewSplash = { s -> motion = motion.copy(splashLayers = s, preset = "custom") },
                                onCommit = { persistMotion(motion) },
                                onUpdateSplash = { transform ->
                                    updateMotion { it.copy(splashLayers = transform(it.splashLayers), preset = "custom") }
                                },
                                onResetSplash = {
                                    updateMotion { it.copy(splashLayers = SystemSplashLayersSpec()) }
                                },
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MotionAnimationsPane(
    motion: SystemMotionSpec,
    onPreset: (String) -> Unit,
    onPreview: (SystemMotionSpec) -> Unit,
    onCommit: () -> Unit,
    onUpdate: ((SystemMotionSpec) -> SystemMotionSpec) -> Unit,
    onReset: () -> Unit,
) {
    var expandOpening by rememberSaveable { mutableStateOf(false) }
    var expandWorkspace by rememberSaveable { mutableStateOf(false) }
    var expandWallpaper by rememberSaveable { mutableStateOf(false) }
    var expandRecoil by rememberSaveable { mutableStateOf(false) }

    // 1. Preset selector
    StudioCard("动效物理预设") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf("pixel_a10", "pixel_a11", "snappy", "bouncy", "stock", "custom").forEach { id ->
                FilterChip(
                    selected = motion.preset == id,
                    onClick = { onPreset(id) },
                    label = { Text(motionPresetLabel(id)) },
                )
            }
        }
    }

    // 2. App Opening & Home Landing
    StudioCard("应用开关动画") {
        StudioToggleRow(
            title = "应用开关动画与回桌弹簧",
            subtitle = "A10 分区打开时序、第 16ms 起步推进、15° 斜抛回桌与图标前后景分层弹簧",
            checked = motion.opening.enabled && motion.homeLanding.enabled,
            onCheckedChange = { enabled ->
                onUpdate {
                    it.copy(
                        preset = "custom",
                        opening = it.opening.copy(enabled = enabled),
                        homeLanding = it.homeLanding.copy(enabled = enabled),
                    )
                }
            },
        )
        StudioToggleRow(
            title = "应用内容随窗口缩放",
            subtitle = "热启动直接显示应用内容时，内容随打开窗口一起放大而非裁切展开",
            checked = motion.opening.openContentScale,
            onCheckedChange = { enabled ->
                onUpdate { it.copy(preset = "custom", opening = it.opening.copy(openContentScale = enabled)) }
            },
        )
        ExpandToggleButton("Prism 高级物理与曲线参数", expandOpening) { expandOpening = !expandOpening }
        if (expandOpening) {
            HorizontalDivider()
            StudioSliderRow(
                label = "主打开时长",
                valueText = "${motion.opening.a10TotalMs} ms",
                value = motion.opening.a10TotalMs.toFloat(),
                range = 150f..900f,
                onValueChange = {
                    onPreview(motion.copy(preset = "custom", opening = motion.opening.copy(a10TotalMs = it.roundToInt())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "裁切与圆角时长",
                valueText = "${motion.opening.cropRadiusMs} ms",
                value = motion.opening.cropRadiusMs.toFloat(),
                range = 120f..800f,
                onValueChange = {
                    onPreview(motion.copy(preset = "custom", opening = motion.opening.copy(cropRadiusMs = it.roundToInt())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "起步提前推进",
                valueText = "${motion.opening.startAdvanceMs} ms",
                value = motion.opening.startAdvanceMs.toFloat(),
                range = 0f..48f,
                onValueChange = {
                    onPreview(motion.copy(preset = "custom", opening = motion.opening.copy(startAdvanceMs = it.roundToInt())))
                },
                onValueChangeFinished = onCommit,
            )
            Text("缩放曲线预设", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("a10_exaggerated", "a11_exaggerated", "snappy", "bouncy", "stock").forEach { c ->
                    FilterChip(
                        selected = motion.opening.scaleCurve.type == "preset" && motion.opening.scaleCurve.name == c,
                        onClick = {
                            val curve = MotionCurveSpec(type = "preset", name = c)
                            onUpdate { it.copy(preset = "custom", opening = it.opening.copy(scaleCurve = curve, cropCurve = curve)) }
                        },
                        label = { Text(curvePresetLabel(c)) },
                    )
                }
            }
            StudioSliderRow(
                label = "回桌弹簧刚度 (Stiffness)",
                valueText = "${motion.homeLanding.stiffness.roundToInt()}",
                value = motion.homeLanding.stiffness,
                range = 80f..800f,
                onValueChange = {
                    onPreview(motion.copy(preset = "custom", homeLanding = motion.homeLanding.copy(stiffness = it.roundToInt().toFloat())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "回桌弹簧阻尼 (Damping)",
                valueText = String.format("%.2f", motion.homeLanding.dampingRatio),
                value = motion.homeLanding.dampingRatio,
                range = 0.4f..1.2f,
                onValueChange = {
                    val v = (it * 20f).roundToInt() / 20f
                    onPreview(motion.copy(preset = "custom", homeLanding = motion.homeLanding.copy(dampingRatio = v)))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "斜抛回桌最小角度",
                valueText = "${motion.homeLanding.diagonalMinAngleDeg.roundToInt()}°",
                value = motion.homeLanding.diagonalMinAngleDeg,
                range = 5f..45f,
                onValueChange = {
                    onPreview(motion.copy(preset = "custom", homeLanding = motion.homeLanding.copy(diagonalMinAngleDeg = it.roundToInt().toFloat())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioToggleRow(
                title = "自适应图标前后景分离弹簧",
                subtitle = "开合落地时图标前景相对背景独立弹性滞后",
                checked = motion.homeLanding.iconLayerSpring.enabled,
                onCheckedChange = { en ->
                    onUpdate {
                        it.copy(
                            preset = "custom",
                            homeLanding = it.homeLanding.copy(iconLayerSpring = it.homeLanding.iconLayerSpring.copy(enabled = en)),
                        )
                    }
                },
            )
        }
    }

    // 3. Workspace Shift (with outer 0-60dp min dip slider matching v2.5/v2.6)
    StudioCard("桌面元素错落下沉") {
        StudioToggleRow(
            title = "桌面元素错落下沉",
            subtitle = "返回桌面时图标和小组件按行错落下沉，回到底栏时增强下沉",
            checked = motion.workspaceShift.enabled,
            onCheckedChange = { en ->
                onUpdate { it.copy(preset = "custom", workspaceShift = it.workspaceShift.copy(enabled = en)) }
            },
        )
        StudioSliderRow(
            label = "最低下沉强度",
            valueText = "${motion.workspaceShift.minDipDp.roundToInt()} dp",
            value = motion.workspaceShift.minDipDp,
            range = 0f..60f,
            enabled = motion.workspaceShift.enabled,
            onValueChange = {
                val dp = it.roundToInt().toFloat()
                onPreview(
                    motion.copy(
                        preset = "custom",
                        workspaceShift = motion.workspaceShift.copy(minDipDp = dp, dipDistanceDp = dp),
                    ),
                )
            },
            onValueChangeFinished = onCommit,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = {
                    onUpdate {
                        it.copy(
                            preset = "custom",
                            workspaceShift = it.workspaceShift.copy(minDipDp = 22f, dipDistanceDp = 22f),
                        )
                    }
                },
                enabled = motion.workspaceShift.enabled,
            ) { Text("恢复默认 22 dp") }
            ExpandToggleButton("高级下沉参数", expandWorkspace) { expandWorkspace = !expandWorkspace }
        }
        if (expandWorkspace) {
            HorizontalDivider()
            StudioSliderRow(
                label = "高速甩动最大下沉",
                valueText = "${motion.workspaceShift.maxVelocityDipDp.roundToInt()} dp",
                value = motion.workspaceShift.maxVelocityDipDp,
                range = 24f..100f,
                enabled = motion.workspaceShift.enabled,
                onValueChange = {
                    onPreview(motion.copy(preset = "custom", workspaceShift = motion.workspaceShift.copy(maxVelocityDipDp = it.roundToInt().toFloat())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "底栏回桌增强倍率",
                valueText = String.format("%.2f×", motion.workspaceShift.hotseatMultiplier),
                value = motion.workspaceShift.hotseatMultiplier,
                range = 1.0f..2.4f,
                enabled = motion.workspaceShift.enabled,
                onValueChange = {
                    val v = (it * 20f).roundToInt() / 20f
                    onPreview(motion.copy(preset = "custom", workspaceShift = motion.workspaceShift.copy(hotseatMultiplier = v)))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "行间错落延迟",
                valueText = "${motion.workspaceShift.staggerMs} ms",
                value = motion.workspaceShift.staggerMs.toFloat(),
                range = 0f..60f,
                enabled = motion.workspaceShift.enabled,
                onValueChange = {
                    onPreview(motion.copy(preset = "custom", workspaceShift = motion.workspaceShift.copy(staggerMs = it.roundToInt())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioToggleRow(
                title = "横向翻页立即打断未完成回弹",
                subtitle = "回桌过程中开始左右翻页时立即结束关闭图标和桌面位移",
                checked = motion.workspaceShift.interruptOnHorizontalScroll,
                onCheckedChange = { en ->
                    onUpdate { it.copy(preset = "custom", workspaceShift = it.workspaceShift.copy(interruptOnHorizontalScroll = en)) }
                },
            )
        }
    }

    // 4. Android 11 Wallpaper Zoom
    StudioCard("安卓 11 壁纸缩放") {
        StudioToggleRow(
            title = "启用安卓 11 壁纸缩放",
            subtitle = "打开应用时壁纸 450ms 缩小退后，回桌随手势放大归位（需保持桌面允许壁纸缩放）",
            checked = motion.wallpaperZoom.enabled,
            onCheckedChange = { en ->
                onUpdate { it.copy(preset = "custom", wallpaperZoom = it.wallpaperZoom.copy(enabled = en)) }
            },
        )
        ExpandToggleButton("高级壁纸缩放参数", expandWallpaper) { expandWallpaper = !expandWallpaper }
        if (expandWallpaper) {
            HorizontalDivider()
            StudioSliderRow(
                label = "缩放时长",
                valueText = "${motion.wallpaperZoom.durationMs} ms",
                value = motion.wallpaperZoom.durationMs.toFloat(),
                range = 150f..900f,
                enabled = motion.wallpaperZoom.enabled,
                onValueChange = {
                    onPreview(motion.copy(preset = "custom", wallpaperZoom = motion.wallpaperZoom.copy(durationMs = it.roundToInt())))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "缩放行程系数",
                valueText = String.format("%.2f×", motion.wallpaperZoom.zoomScale),
                value = motion.wallpaperZoom.zoomScale,
                range = 0.5f..1.8f,
                enabled = motion.wallpaperZoom.enabled,
                onValueChange = {
                    val v = (it * 20f).roundToInt() / 20f
                    onPreview(motion.copy(preset = "custom", wallpaperZoom = motion.wallpaperZoom.copy(zoomScale = v)))
                },
                onValueChangeFinished = onCommit,
            )
        }
    }

    // 5. Page Recoil
    StudioCard("翻页超出回弹") {
        StudioToggleRow(
            title = "桌面翻页超出回弹",
            subtitle = "桌面翻页末尾轻微越过边界后弹性归位",
            checked = motion.pageRecoil.enabled,
            onCheckedChange = { en ->
                onUpdate { it.copy(preset = "custom", pageRecoil = it.pageRecoil.copy(enabled = en)) }
            },
        )
        ExpandToggleButton("高级翻页回弹参数", expandRecoil) { expandRecoil = !expandRecoil }
        if (expandRecoil) {
            HorizontalDivider()
            StudioSliderRow(
                label = "最大超调比例",
                valueText = "${(motion.pageRecoil.maxOvershootFraction * 100f).roundToInt()}%",
                value = motion.pageRecoil.maxOvershootFraction,
                range = 0.02f..0.25f,
                enabled = motion.pageRecoil.enabled,
                onValueChange = {
                    val v = (it * 100f).roundToInt() / 100f
                    onPreview(motion.copy(preset = "custom", pageRecoil = motion.pageRecoil.copy(maxOvershootFraction = v)))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "回弹归位时长",
                valueText = "${motion.pageRecoil.settleDurationMs} ms",
                value = motion.pageRecoil.settleDurationMs.toFloat(),
                range = 100f..600f,
                enabled = motion.pageRecoil.enabled,
                onValueChange = {
                    onPreview(motion.copy(preset = "custom", pageRecoil = motion.pageRecoil.copy(settleDurationMs = it.roundToInt())))
                },
                onValueChangeFinished = onCommit,
            )
        }
    }

    OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
        Text("↺ 恢复全部动效默认参数")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentsDockPane(
    dock: SystemRecentsDockSpec,
    customAppsEnabled: Boolean,
    customAppsCount: Int,
    onCustomAppsToggle: (Boolean) -> Unit,
    onOpenPicker: () -> Unit,
    onPreviewDock: (SystemRecentsDockSpec) -> Unit,
    onCommit: () -> Unit,
    onUpdateDock: ((SystemRecentsDockSpec) -> SystemRecentsDockSpec) -> Unit,
    onResetDock: () -> Unit,
) {
    var expandAdvanced by rememberSaveable { mutableStateOf(false) }

    StudioCard("多任务独立应用栏 (Overview Dock)") {
        StudioToggleRow(
            title = "启用多任务 Dock",
            subtitle = "竖屏底部显示含搜索栏的独立应用栏，正反横屏自动停靠画面右侧居中",
            checked = dock.enabled,
            onCheckedChange = { en -> onUpdateDock { it.copy(enabled = en) } },
        )
        StudioToggleRow(
            title = "从 Dock 启动小窗",
            subtitle = "点击多任务 Dock 图标时优先以自由小窗模式打开（不支持时自动降级全屏）",
            checked = dock.floatLaunchEnabled,
            enabled = dock.enabled,
            onCheckedChange = { en -> onUpdateDock { it.copy(floatLaunchEnabled = en) } },
        )
    }

    StudioCard("应用建议与自选排序") {
        StudioToggleRow(
            title = "使用自选应用顺序",
            subtitle = if (customAppsCount > 0) "已选 $customAppsCount 个应用，按顺序展示并每 2 秒轮换" else "关闭时使用系统应用预测建议",
            checked = customAppsEnabled,
            enabled = dock.enabled,
            onCheckedChange = onCustomAppsToggle,
        )
        Button(
            onClick = onOpenPicker,
            enabled = dock.enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("选择应用与排序（当前已选 $customAppsCount 个）")
        }
    }

    StudioCard("Prism Dock 几何与入场物理") {
        ExpandToggleButton("展开 Dock 几何与卡片入场参数", expandAdvanced) { expandAdvanced = !expandAdvanced }
        if (expandAdvanced) {
            HorizontalDivider()
            Text("停靠边缘模式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to "自动（竖底横右）", "bottom" to "始终底部", "right" to "始终右侧").forEach { (id, label) ->
                    FilterChip(
                        selected = dock.edgeMode == id,
                        onClick = { onUpdateDock { it.copy(edgeMode = id) } },
                        label = { Text(label) },
                    )
                }
            }
            StudioSliderRow(
                label = "显示图标数量",
                valueText = "${dock.maxIcons} 个",
                value = dock.maxIcons.toFloat(),
                range = 3f..6f,
                onValueChange = { onPreviewDock(dock.copy(maxIcons = it.roundToInt())) },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "图标飞行时长",
                valueText = "${dock.flightMs} ms",
                value = dock.flightMs.toFloat(),
                range = 200f..800f,
                onValueChange = { onPreviewDock(dock.copy(flightMs = it.roundToInt())) },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "图标随机错峰间隔",
                valueText = "${dock.iconStaggerMs} ms",
                value = dock.iconStaggerMs.toFloat(),
                range = 0f..50f,
                onValueChange = { onPreviewDock(dock.copy(iconStaggerMs = it.roundToInt())) },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "任务卡片伸展时长",
                valueText = "${dock.cardExtendMs} ms",
                value = dock.cardExtendMs.toFloat(),
                range = 120f..500f,
                onValueChange = {
                    val ext = it.roundToInt()
                    onPreviewDock(dock.copy(cardExtendMs = ext, cardTotalMs = (ext + dock.cardReboundMs).coerceIn(120, 1200)))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "任务卡片回弹时长",
                valueText = "${dock.cardReboundMs} ms",
                value = dock.cardReboundMs.toFloat(),
                range = 80f..400f,
                onValueChange = {
                    val reb = it.roundToInt()
                    onPreviewDock(dock.copy(cardReboundMs = reb, cardTotalMs = (dock.cardExtendMs + reb).coerceIn(120, 1200)))
                },
                onValueChangeFinished = onCommit,
            )
            StudioSliderRow(
                label = "胶囊背景圆角",
                valueText = "${dock.cornerRadiusDp} dp",
                value = dock.cornerRadiusDp.toFloat(),
                range = 0f..40f,
                onValueChange = { onPreviewDock(dock.copy(cornerRadiusDp = it.roundToInt())) },
                onValueChangeFinished = onCommit,
            )
            StudioToggleRow(
                title = "随机错峰入场顺序",
                subtitle = "每次松手进入多任务时图标以随机次序飞向落点",
                checked = dock.randomStaggerOrder,
                onCheckedChange = { en -> onUpdateDock { it.copy(randomStaggerOrder = en) } },
            )
            StudioToggleRow(
                title = "Dock 胶囊启用 Prism 液态玻璃",
                subtitle = "联动 glass.json 实时背景折射与模糊",
                checked = dock.useGlass,
                onCheckedChange = { en -> onUpdateDock { it.copy(useGlass = en) } },
            )
            StudioToggleRow(
                title = "横屏居中于卡片与屏幕边缘间",
                subtitle = "自动根据目标卡片矩形居中对齐",
                checked = dock.landscapeCenterInGap,
                onCheckedChange = { en -> onUpdateDock { it.copy(landscapeCenterInGap = en) } },
            )
            OutlinedButton(onClick = onResetDock, modifier = Modifier.fillMaxWidth()) {
                Text("↺ 恢复多任务 Dock 默认配置")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplashLayersPane(
    splash: SystemSplashLayersSpec,
    onPreviewSplash: (SystemSplashLayersSpec) -> Unit,
    onCommit: () -> Unit,
    onUpdateSplash: ((SystemSplashLayersSpec) -> SystemSplashLayersSpec) -> Unit,
    onResetSplash: () -> Unit,
) {
    StudioCard("启动页图标分层 (Splash Layers)") {
        StudioToggleRow(
            title = "启用启动页图标分层",
            subtitle = "冷启动普通应用图标时提取背景主色铺满启动页、居中仅画前景，专属启动图不变",
            checked = splash.enabled,
            onCheckedChange = { en -> onUpdateSplash { it.copy(enabled = en) } },
        )
        Text("背景填充模式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("dominant" to "图标背景主色（推荐）", "solid" to "纯色背景", "custom" to "主题自定义色").forEach { (id, label) ->
                FilterChip(
                    selected = splash.backgroundMode == id,
                    enabled = splash.enabled,
                    onClick = { onUpdateSplash { it.copy(backgroundMode = id) } },
                    label = { Text(label) },
                )
            }
        }
        StudioSliderRow(
            label = "前景图标缩放比例",
            valueText = String.format("%.2f×", splash.foregroundScale),
            value = splash.foregroundScale,
            range = 0.6f..1.4f,
            enabled = splash.enabled,
            onValueChange = {
                val v = (it * 20f).roundToInt() / 20f
                onPreviewSplash(splash.copy(foregroundScale = v))
            },
            onValueChangeFinished = onCommit,
        )
        StudioSliderRow(
            label = "图层跨进程缓存有效期",
            valueText = "${splash.lifetimeMs} ms",
            value = splash.lifetimeMs.toFloat(),
            range = 400f..3000f,
            enabled = splash.enabled,
            onValueChange = { onPreviewSplash(splash.copy(lifetimeMs = it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        OutlinedButton(onClick = onResetSplash, modifier = Modifier.fillMaxWidth()) {
            Text("↺ 恢复启动页分层默认")
        }
    }
}

@Composable
private fun DockAppOrderScreen(
    initialSelected: List<String>,
    onSave: (List<String>) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    var allApps by remember { mutableStateOf<List<LaunchableAppEntry>>(emptyList()) }
    var selected by remember { mutableStateOf(initialSelected) }
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        allApps = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
    }

    val labelMap = remember(allApps) { allApps.associate { it.packageName to it.label } }
    val selectedSet = remember(selected) { selected.toHashSet() }
    val filteredUnselected = remember(allApps, selectedSet, query) {
        val q = query.trim().lowercase()
        allApps.filter { app ->
            app.packageName !in selectedSet &&
                (q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
    }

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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onCancel) { Text("取消") }
            Text("选择 Dock 应用与排序", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Button(onClick = { onSave(selected) }) { Text("保存 (${selected.size})") }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索应用名称或包名") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "header_selected") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "已选顺序（${selected.size}）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (selected.isNotEmpty()) {
                        TextButton(onClick = { selected = emptyList() }) { Text("清空") }
                    }
                }
            }

            if (selected.isEmpty()) {
                item(key = "empty_selected") {
                    Text(
                        text = "尚未选择应用。点击下方列表添加，添加后可调整展示顺序。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                itemsIndexed(selected, key = { _, pkg -> "sel_$pkg" }) { index, pkg ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${index + 1}.",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = labelMap[pkg] ?: pkg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = pkg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                onClick = {
                                    if (index > 0) {
                                        val mutable = selected.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index - 1, item)
                                        selected = mutable
                                    }
                                },
                                enabled = index > 0,
                            ) { Text("↑") }
                            TextButton(
                                onClick = {
                                    if (index < selected.lastIndex) {
                                        val mutable = selected.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index + 1, item)
                                        selected = mutable
                                    }
                                },
                                enabled = index < selected.lastIndex,
                            ) { Text("↓") }
                            TextButton(onClick = { selected = selected.filterNot { it == pkg } }) { Text("移除") }
                        }
                    }
                }
            }

            item(key = "header_unselected") {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "可添加应用（${filteredUnselected.size}）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            itemsIndexed(filteredUnselected, key = { _, app -> "avail_${app.packageName}" }) { _, app ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selected = selected + app.packageName },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text("＋ 添加", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            item(key = "footer_space") { Spacer(Modifier.height(20.dp)) }
        }
    }
}

internal fun readCustomDockApps(context: Context): List<String> {
    val raw = Settings.Secure.getString(context.contentResolver, MotionStudioActivity.KEY_RECENTS_CUSTOM_APPS_LIST).orEmpty()
    if (raw.isBlank()) return emptyList()
    return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

internal fun writeCustomDockApps(context: Context, packages: List<String>) {
    val serialized = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(",")
    Settings.Secure.putString(context.contentResolver, MotionStudioActivity.KEY_RECENTS_CUSTOM_APPS_LIST, serialized)
}

private fun loadLaunchableApps(context: Context): List<LaunchableAppEntry> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = pm.queryIntentActivities(intent, 0)
    val seen = LinkedHashMap<String, LaunchableAppEntry>()
    for (ri in resolved) {
        val pkg = ri.activityInfo?.packageName ?: continue
        if (pkg in seen) continue
        val label = runCatching { ri.loadLabel(pm)?.toString() }.getOrNull().orEmpty().ifBlank { pkg }
        seen[pkg] = LaunchableAppEntry(pkg, label)
    }
    return seen.values.sortedBy { it.label.lowercase() }
}

private fun applyMotionPreset(current: SystemMotionSpec, preset: String): SystemMotionSpec = when (preset) {
    "pixel_a10" -> SystemMotionSpec(
        preset = "pixel_a10",
        ambientAod = current.ambientAod,
        fluidClock = current.fluidClock,
    )
    "pixel_a11" -> current.copy(
        preset = "pixel_a11",
        opening = SystemOpeningMotionSpec(
            enabled = true,
            a10TotalMs = 420,
            scaleCurve = MotionCurveSpec(type = "preset", name = "a11_exaggerated"),
            cropCurve = MotionCurveSpec(type = "preset", name = "a11_exaggerated"),
        ),
        wallpaperZoom = SystemWallpaperZoomSpec(enabled = true, durationMs = 450, zoomScale = 1.0f),
        homeLanding = SystemHomeLandingMotionSpec(enabled = true, stiffness = 240f, dampingRatio = 0.85f),
        workspaceShift = SystemWorkspaceShiftSpec(enabled = true, minDipDp = 20f, dipDistanceDp = 20f),
        pageRecoil = SystemPageRecoilSpec(enabled = true),
    )
    "snappy" -> current.copy(
        preset = "snappy",
        opening = SystemOpeningMotionSpec(
            enabled = true,
            a10TotalMs = 280,
            scaleMs = 280,
            cropRadiusMs = 240,
            startAdvanceMs = 16,
            scaleCurve = MotionCurveSpec(type = "preset", name = "snappy"),
            cropCurve = MotionCurveSpec(type = "preset", name = "snappy"),
        ),
        homeLanding = SystemHomeLandingMotionSpec(enabled = true, stiffness = 420f, dampingRatio = 0.92f),
        workspaceShift = SystemWorkspaceShiftSpec(enabled = true, minDipDp = 14f, dipDistanceDp = 14f, durationMs = 220),
        pageRecoil = SystemPageRecoilSpec(enabled = true, maxOvershootFraction = 0.06f, settleDurationMs = 180),
    )
    "bouncy" -> current.copy(
        preset = "bouncy",
        opening = SystemOpeningMotionSpec(
            enabled = true,
            a10TotalMs = 480,
            scaleCurve = MotionCurveSpec(type = "preset", name = "bouncy"),
            cropCurve = MotionCurveSpec(type = "preset", name = "bouncy"),
        ),
        homeLanding = SystemHomeLandingMotionSpec(enabled = true, stiffness = 220f, dampingRatio = 0.65f),
        workspaceShift = SystemWorkspaceShiftSpec(enabled = true, minDipDp = 30f, dipDistanceDp = 30f, durationMs = 360),
        pageRecoil = SystemPageRecoilSpec(enabled = true, maxOvershootFraction = 0.16f, settleDurationMs = 320),
    )
    "stock" -> current.copy(
        preset = "stock",
        opening = current.opening.copy(enabled = false, openContentScale = false),
        wallpaperZoom = current.wallpaperZoom.copy(enabled = false),
        homeLanding = current.homeLanding.copy(enabled = false),
        workspaceShift = current.workspaceShift.copy(enabled = false),
        pageRecoil = current.pageRecoil.copy(enabled = false),
        recentsDock = current.recentsDock.copy(enabled = false),
        splashLayers = current.splashLayers.copy(enabled = false),
    )
    else -> current.copy(preset = "custom")
}

private fun motionPresetLabel(id: String): String = when (id) {
    "pixel_a10" -> "Pixel A10 经典"
    "pixel_a11" -> "Pixel A11"
    "snappy" -> "干脆高速"
    "bouncy" -> "Q 弹回弹"
    "stock" -> "AOSP 原生"
    "custom" -> "自定义"
    else -> id
}

private fun curvePresetLabel(id: String): String = when (id) {
    "a10_exaggerated" -> "A10 夸张"
    "a11_exaggerated" -> "A11 夸张"
    "snappy" -> "干脆"
    "bouncy" -> "弹跳"
    "stock" -> "原生"
    else -> id
}

@Composable
internal fun StudioCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    summary: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    StudioToggleRow(
        title = title,
        subtitle = summary,
        checked = checked,
        enabled = enabled,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
internal fun IntSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    unit: String = "",
    onFinished: () -> Unit = {},
    onChange: (Int) -> Unit,
) {
    StudioSliderRow(
        label = label,
        valueText = "$value$unit",
        value = value.toFloat(),
        range = range.first.toFloat()..range.last.toFloat(),
        onValueChange = { onChange(it.roundToInt().coerceIn(range.first, range.last)) },
        onValueChangeFinished = onFinished,
    )
}

@Composable
internal fun FloatSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String = "",
    decimals: Int = 2,
    onFinished: () -> Unit = {},
    onChange: (Float) -> Unit,
) {
    val fmt = "%.${decimals.coerceIn(0, 4)}f"
    val factor = when (decimals) {
        0 -> 1f
        1 -> 10f
        2 -> 100f
        3 -> 1000f
        else -> 10000f
    }
    StudioSliderRow(
        label = label,
        valueText = "${String.format(Locale.US, fmt, value)}$unit",
        value = value,
        range = range,
        onValueChange = {
            val rounded = (it * factor).roundToInt() / factor
            onChange(rounded.coerceIn(range.start, range.endInclusive))
        },
        onValueChangeFinished = onFinished,
    )
}

@Composable
internal fun StudioToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
internal fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = range,
            enabled = enabled,
        )
    }
}

@Composable
internal fun ExpandToggleButton(
    label: String,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick) {
        Text(if (expanded) "▴ 收起$label" else "▾ 展开$label")
    }
}
