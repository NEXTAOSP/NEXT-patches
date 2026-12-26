// SPDX-License-Identifier: Apache-2.0
package org.prismengine.studio

import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prismengine.bridge.PrismSystemBridge
import org.prismengine.core.BaselineMd3eArchetype
import org.prismengine.core.resolvePrismColorScheme
import org.prismengine.lockscreen.AuroraLockscreenContract
import org.prismengine.runtime.ClassicLockClockSpec
import org.prismengine.runtime.LockScreenClockSpec
import org.prismengine.runtime.PackSnapshot
import org.prismengine.runtime.PrismThemePublication
import org.prismengine.runtime.SystemGlassSpec
import org.prismengine.runtime.SystemLockscreenSpec
import org.prismengine.runtime.SystemMotionSpec
import org.prismengine.runtime.SystemNavigationSpec

/**
 * Standalone WYSIWYG Lockscreen Studio gallery launched via
 * [AuroraLockscreenContract.ACTION_LOCKSCREEN_STUDIO] (`org.auroraaosp.action.LOCKSCREEN_STUDIO`).
 *
 * Integrates:
 * - Penguin / Dynamic clock style, typography, depth-layer toggle, and liquid-glass optics
 * - 4-slot lockscreen widget capsule bar (enable, style, slot picker, up/down reordering)
 * - Custom lockscreen signature (text, style, position, AOD visibility, quick presets)
 * - Bottom-left / bottom-right corner shortcut configuration & long-press lockscreen edit
 * - Live AOD & new-notification edge breathing light preview (following `.prism` tokens,
 *   notification accent, wallpaper accent, or custom color)
 *
 * Zero hardcoded dependencies on `uwuSettingsExt` or any ROM-specific Settings package.
 */
class LockscreenStudioActivity : ComponentActivity() {
    private val requestedTabState = mutableStateOf(StudioTab.CLOCK_GLASS)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        window.setBackgroundDrawable(
            ColorDrawable(if (night) 0xFF141218.toInt() else 0xFFFEF7FF.toInt()),
        )
        enableEdgeToEdge()
        parseIntent(intent)
        val bridge = PrismSystemBridge(application)
        setContent {
            LockscreenStudioRoot(
                bridge = bridge,
                requestedTab = requestedTabState.value,
                onClose = { finish() },
            )
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIntent(intent)
    }

    private fun parseIntent(intent: android.content.Intent?) {
        val section = (intent?.getStringExtra("section") ?: intent?.getStringExtra("tab"))?.lowercase()
        requestedTabState.value = when (section) {
            "aod", "assist", "aod_assist", "clock", "classic_clock" -> StudioTab.AOD_ASSIST
            "widgets" -> StudioTab.WIDGETS
            "signature" -> StudioTab.SIGNATURE
            "shortcuts" -> StudioTab.SHORTCUTS
            "edge_light" -> StudioTab.EDGE_LIGHT
            else -> StudioTab.CLOCK_GLASS
        }
    }
}

private enum class StudioTab(val label: String, val glyph: String) {
    CLOCK_GLASS("时钟与玻璃", "✦"),
    AOD_ASSIST("经典时钟与息屏", "☾"),
    WIDGETS("小组件", "◫"),
    SIGNATURE("自定义签名", "✎"),
    SHORTCUTS("快捷方式", "◎"),
    EDGE_LIGHT("边缘光效", "◈"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LockscreenStudioRoot(
    bridge: PrismSystemBridge,
    requestedTab: StudioTab,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updates = remember(context.applicationContext) {
        PrismThemePublication.observe(context.applicationContext)
    }
    var snapshot by remember { mutableStateOf(PackSnapshot()) }
    LaunchedEffect(updates) {
        updates.collect { snapshot = it }
    }
    val appearance = remember(snapshot, context.packageName) {
        snapshot.pack?.resolveForApp(context.packageName)?.appearance
            ?: BaselineMd3eArchetype.appearance
    }
    val prismColors = resolvePrismColorScheme(appearance)

    var config by remember { mutableStateOf(AuroraLockscreenContract.read(context.contentResolver)) }
    var glass by remember { mutableStateOf(SystemGlassSpec()) }
    var lockscreenSpec by remember { mutableStateOf(SystemLockscreenSpec()) }
    var motionSpec by remember { mutableStateOf(SystemMotionSpec()) }
    var navSpec by remember { mutableStateOf(SystemNavigationSpec()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var aodPreview by rememberSaveable { mutableStateOf(false) }
    var pulseNonce by remember { mutableIntStateOf(0) }
    var activeTab by rememberSaveable { mutableStateOf(requestedTab) }

    LaunchedEffect(requestedTab) { activeTab = requestedTab }

    // Load specs off the main thread
    LaunchedEffect(bridge) {
        val loaded = withContext(Dispatchers.IO) {
            val g = runCatching { bridge.readActiveGlass() }.getOrDefault(SystemGlassSpec())
            val ls = runCatching { bridge.readActiveLockscreen() }.getOrDefault(SystemLockscreenSpec())
            val m = runCatching { bridge.readActiveMotion() }.getOrDefault(SystemMotionSpec())
            val n = runCatching { bridge.readActiveNavigation() }.getOrDefault(SystemNavigationSpec())
            val cr = context.contentResolver
            val aodEnabled = runCatching { Settings.Secure.getInt(cr, "aurora_aod_wallpaper_enabled", if (m.ambientAod.enabled) 1 else 0) != 0 }.getOrDefault(m.ambientAod.enabled)
            val aodDim = runCatching { Settings.Secure.getInt(cr, "aurora_aod_wallpaper_dim", if (m.ambientAod.scrimAlpha > 0.01f) 1 else 0) != 0 }.getOrDefault(m.ambientAod.scrimAlpha > 0.01f)
            val aodGain = runCatching { Settings.Secure.getInt(cr, "aurora_aod_wallpaper_gain", if (m.ambientAod.brightnessFloor > 0f) 1 else 0) != 0 }.getOrDefault(m.ambientAod.brightnessFloor > 0f)
            val aodTimeoutSec = runCatching { Settings.Secure.getInt(cr, "aurora_aod_active_timeout_sec", m.ambientAod.timeoutMs / 1000) }.getOrDefault(m.ambientAod.timeoutMs / 1000)
            val syncedMotion = m.copy(
                ambientAod = m.ambientAod.copy(
                    enabled = aodEnabled,
                    scrimAlpha = if (!aodDim) 0f else if (m.ambientAod.scrimAlpha <= 0.01f) 0.8984375f else m.ambientAod.scrimAlpha,
                    brightnessFloor = if (!aodGain) 0f else if (m.ambientAod.brightnessFloor <= 0f) 0.025f else m.ambientAod.brightnessFloor,
                    timeoutMs = if (aodTimeoutSec <= 0) 0 else (aodTimeoutSec.coerceIn(3, 60) * 1000),
                ),
            )
            listOf(g, ls, syncedMotion, n)
        }
        glass = loaded[0] as SystemGlassSpec
        lockscreenSpec = loaded[1] as SystemLockscreenSpec
        motionSpec = loaded[2] as SystemMotionSpec
        navSpec = loaded[3] as SystemNavigationSpec
    }

    // Keep state synchronized with external Settings / SystemUI edits via ContentObserver
    DisposableEffect(context.applicationContext) {
        val cr = context.applicationContext.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                config = AuroraLockscreenContract.read(cr)
            }
        }
        AuroraLockscreenContract.ALL_LOCKSCREEN_AND_CLOCK_KEYS.forEach { key ->
            runCatching {
                cr.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
            }
        }
        onDispose {
            runCatching { cr.unregisterContentObserver(observer) }
        }
    }

    fun persistGlassAsync(spec: SystemGlassSpec) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { bridge.writeActiveGlass(spec) }.getOrDefault(false)
            }
            statusMessage = if (ok) "液态玻璃参数已实时同步" else "已更新预览（写入 glass.json 需系统权限）"
        }
    }

    fun updateGlassImmediate(transform: (SystemGlassSpec) -> SystemGlassSpec) {
        val next = transform(glass)
        glass = next
        persistGlassAsync(next)
    }

    fun previewGlassOnly(transform: (SystemGlassSpec) -> SystemGlassSpec) {
        glass = transform(glass)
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
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "锁屏画廊 · Lockscreen Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = statusMessage ?: "所见即所得实时同步至系统锁屏与设置",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = aodPreview,
                        onClick = { aodPreview = !aodPreview },
                        label = { Text(if (aodPreview) "AOD 息屏" else "亮屏预览") },
                    )
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(onClick = onClose) {
                        Text("完成")
                    }
                }

                // Live WYSIWYG Lockscreen Preview Stage
                LockscreenPreviewStage(
                    config = config,
                    glass = glass,
                    aodPreview = aodPreview,
                    prismTokenColor = prismColors.primary,
                    pulseNonce = pulseNonce,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                )

                // Tab Selector Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StudioTab.entries.forEach { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text("${tab.glyph} ${tab.label}") },
                        )
                    }
                }

                // Controls Pane
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (activeTab) {
                        StudioTab.CLOCK_GLASS -> ClockAndGlassPanel(
                            config = config,
                            glass = glass,
                            onClockEnabled = { enabled ->
                                AuroraLockscreenContract.writeBool(
                                    context,
                                    AuroraLockscreenContract.KEY_CLOCK_ENABLED,
                                    enabled,
                                )
                                config = config.copy(clockEnabled = enabled)
                            },
                            onClockStyle = { style ->
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_CLOCK_STYLE,
                                    style,
                                )
                                AuroraLockscreenContract.writeBool(
                                    context,
                                    AuroraLockscreenContract.KEY_CLOCK_ENABLED,
                                    true,
                                )
                                config = config.copy(clockEnabled = true, clockStyle = style)
                            },
                            onClockFont = { font ->
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_CLOCK_FONT,
                                    font,
                                )
                                config = config.copy(clockFont = font)
                            },
                            onClockDepth = { depth ->
                                AuroraLockscreenContract.writeBool(
                                    context,
                                    AuroraLockscreenContract.KEY_CLOCK_DEPTH_ENABLED,
                                    depth,
                                )
                                config = config.copy(clockDepthEnabled = depth)
                            },
                            onGlassToggle = ::updateGlassImmediate,
                            onGlassPreview = ::previewGlassOnly,
                            onGlassCommit = { persistGlassAsync(glass) },
                            onResetAll = {
                                AuroraLockscreenContract.resetToDefaults(context)
                                config = AuroraLockscreenContract.read(context.contentResolver)
                                statusMessage = "已恢复全部锁屏默认配置"
                            },
                        )

                        StudioTab.WIDGETS -> WidgetsPanel(
                            config = config,
                            onEnabled = { enabled ->
                                AuroraLockscreenContract.writeBool(
                                    context,
                                    AuroraLockscreenContract.KEY_WIDGETS_ENABLED,
                                    enabled,
                                )
                                config = config.copy(widgetsEnabled = enabled)
                            },
                            onStyle = { style ->
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_WIDGETS_STYLE,
                                    style,
                                )
                                config = config.copy(widgetsStyle = style)
                            },
                            onSlotsChanged = { slots ->
                                val serialized = AuroraLockscreenContract.serializeSlots(slots)
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_WIDGETS_SLOTS,
                                    serialized,
                                )
                                config = config.copy(widgetSlots = AuroraLockscreenContract.parseSlots(serialized))
                            },
                        )

                        StudioTab.SIGNATURE -> SignaturePanel(
                            config = config,
                            onEnabled = { enabled ->
                                AuroraLockscreenContract.writeBool(
                                    context,
                                    AuroraLockscreenContract.KEY_SIGNATURE_ENABLED,
                                    enabled,
                                )
                                config = config.copy(signatureEnabled = enabled)
                            },
                            onTextChanged = { raw ->
                                val trimmed = raw.take(AuroraLockscreenContract.MAX_SIGNATURE_LENGTH)
                                val sanitized = AuroraLockscreenContract.sanitizeSignature(trimmed)
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_SIGNATURE_TEXT,
                                    sanitized,
                                )
                                val autoEnable = sanitized.isNotEmpty() || config.signatureEnabled
                                if (sanitized.isNotEmpty() && !config.signatureEnabled) {
                                    AuroraLockscreenContract.writeBool(
                                        context,
                                        AuroraLockscreenContract.KEY_SIGNATURE_ENABLED,
                                        true,
                                    )
                                }
                                config = config.copy(
                                    signatureEnabled = autoEnable,
                                    signatureText = trimmed,
                                )
                            },
                            onStyle = { style ->
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_SIGNATURE_STYLE,
                                    style,
                                )
                                config = config.copy(signatureStyle = style)
                            },
                            onPosition = { position ->
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_SIGNATURE_POSITION,
                                    position,
                                )
                                config = config.copy(signaturePosition = position)
                            },
                            onShowAod = { showAod ->
                                AuroraLockscreenContract.writeBool(
                                    context,
                                    AuroraLockscreenContract.KEY_SIGNATURE_SHOW_AOD,
                                    showAod,
                                )
                                config = config.copy(signatureShowAod = showAod)
                            },
                        )

                        StudioTab.SHORTCUTS -> ShortcutsPanel(
                            config = config,
                            onLeftChanged = { id ->
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_SHORTCUT_LEFT,
                                    id,
                                )
                                config = config.copy(shortcutLeft = id)
                            },
                            onRightChanged = { id ->
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_SHORTCUT_RIGHT,
                                    id,
                                )
                                config = config.copy(shortcutRight = id)
                            },
                            onLongPressChanged = { enabled ->
                                AuroraLockscreenContract.writeBool(
                                    context,
                                    AuroraLockscreenContract.KEY_LONG_PRESS_EDIT,
                                    enabled,
                                )
                                config = config.copy(longPressEdit = enabled)
                            },
                        )

                        StudioTab.EDGE_LIGHT -> EdgeLightPanel(
                            config = config,
                            onEnabled = { enabled ->
                                AuroraLockscreenContract.writeBool(
                                    context,
                                    AuroraLockscreenContract.KEY_EDGE_LIGHT_ENABLED,
                                    enabled,
                                )
                                config = config.copy(edgeLightEnabled = enabled)
                            },
                            onStyle = { style ->
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_EDGE_LIGHT_STYLE,
                                    style,
                                )
                                config = config.copy(edgeLightStyle = style)
                                pulseNonce++
                            },
                            onColorMode = { mode ->
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_EDGE_LIGHT_COLOR_MODE,
                                    mode,
                                )
                                config = config.copy(edgeLightColorMode = mode)
                                pulseNonce++
                            },
                            onCustomColor = { argb ->
                                AuroraLockscreenContract.writeInt(
                                    context,
                                    AuroraLockscreenContract.KEY_EDGE_LIGHT_CUSTOM_COLOR,
                                    argb,
                                )
                                AuroraLockscreenContract.writeString(
                                    context,
                                    AuroraLockscreenContract.KEY_EDGE_LIGHT_COLOR_MODE,
                                    "custom",
                                )
                                config = config.copy(
                                    edgeLightCustomColor = argb,
                                    edgeLightColorMode = "custom",
                                )
                                pulseNonce++
                            },
                            onSimulatePulse = {
                                pulseNonce++
                                statusMessage = "已触发边缘呼吸光效实时预览"
                            },
                        )

                        StudioTab.AOD_ASSIST -> ClassicLockAndAodPanel(
                            classicClock = lockscreenSpec.clock?.classicClock ?: ClassicLockClockSpec(),
                            assistCorners = navSpec.assistCorners,
                            ambientAod = motionSpec.ambientAod,
                            onPreviewClassicClock = { nextClassic ->
                                val baseClock = lockscreenSpec.clock ?: LockScreenClockSpec()
                                lockscreenSpec = lockscreenSpec.copy(clock = baseClock.copy(classicClock = nextClassic))
                            },
                            onCommitClassicClock = {
                                val snapshotLs = lockscreenSpec
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        runCatching { bridge.writeActiveLockscreen(snapshotLs) }.getOrDefault(false)
                                    }
                                    statusMessage = if (ok) "经典锁屏时钟配置已同步" else "写入 lockscreen.json 失败"
                                }
                            },
                            onPreviewAssistCorners = { nextAssist ->
                                navSpec = navSpec.copy(assistCorners = nextAssist)
                            },
                            onCommitAssistCorners = {
                                val snapshotNav = navSpec
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        runCatching { bridge.writeActiveNavigation(snapshotNav) }.getOrDefault(false)
                                    }
                                    statusMessage = if (ok) "助手边角提示配置已同步" else "写入 navigation.json 失败"
                                }
                            },
                            onPreviewAmbientAod = { nextAod ->
                                motionSpec = motionSpec.copy(ambientAod = nextAod)
                            },
                            onCommitAmbientAod = {
                                val snapshotMotion = motionSpec
                                val nextAod = snapshotMotion.ambientAod
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val cr = context.contentResolver
                                            Settings.Secure.putInt(cr, "aurora_aod_wallpaper_enabled", if (nextAod.enabled) 1 else 0)
                                            Settings.Secure.putInt(cr, "aurora_aod_wallpaper_dim", if (nextAod.scrimAlpha > 0.01f) 1 else 0)
                                            Settings.Secure.putInt(cr, "aurora_aod_wallpaper_gain", if (nextAod.brightnessFloor > 0f) 1 else 0)
                                            Settings.Secure.putInt(cr, "aurora_aod_active_timeout_sec", if (nextAod.timeoutMs <= 0) 0 else (nextAod.timeoutMs / 1000).coerceIn(3, 60))
                                        }
                                        runCatching { bridge.writeActiveMotion(snapshotMotion) }.getOrDefault(false)
                                    }
                                    statusMessage = if (ok) "全屏息屏壁纸参数已实时同步" else "写入 motion.json 失败"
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

@Composable
private fun ClassicLockAndAodPanel(
    classicClock: ClassicLockClockSpec,
    assistCorners: org.prismengine.runtime.AssistCornersSpec,
    ambientAod: org.prismengine.runtime.SystemAmbientAodSpec,
    onPreviewClassicClock: (ClassicLockClockSpec) -> Unit,
    onCommitClassicClock: () -> Unit,
    onPreviewAssistCorners: (org.prismengine.runtime.AssistCornersSpec) -> Unit,
    onCommitAssistCorners: () -> Unit,
    onPreviewAmbientAod: (org.prismengine.runtime.SystemAmbientAodSpec) -> Unit,
    onCommitAmbientAod: () -> Unit,
) {
    var expandClock by rememberSaveable { mutableStateOf(false) }
    var expandAssist by rememberSaveable { mutableStateOf(false) }

    StudioCard(title = "安卓 10/11 经典单行锁屏时钟", subtitle = "白色单行数字与渐隐阴影，日期下方内联显示早晚天气与耳机电量") {
        SwitchRow(
            title = "启用经典单行锁屏时钟",
            summary = "保留 A17 通知折叠、解锁与防烧屏机制",
            checked = classicClock.enabled,
            onCheckedChange = {
                onPreviewClassicClock(classicClock.copy(enabled = it))
                onCommitClassicClock()
            },
        )
        SwitchRow(
            title = "内联早晚天气预报摘要",
            summary = "在日期与气温下方单行显示今日/明日主预报",
            checked = classicClock.inlineWeatherSummary,
            enabled = classicClock.enabled,
            onCheckedChange = {
                onPreviewClassicClock(classicClock.copy(inlineWeatherSummary = it))
                onCommitClassicClock()
            },
        )
        SwitchRow(
            title = "内联蓝牙耳机名称与电量",
            summary = "连接蓝牙耳机时显示设备名与剩余电量",
            checked = classicClock.inlineBluetoothBattery,
            enabled = classicClock.enabled,
            onCheckedChange = {
                onPreviewClassicClock(classicClock.copy(inlineBluetoothBattery = it))
                onCommitClassicClock()
            },
        )
        TextButton(onClick = { expandClock = !expandClock }) {
            Text(if (expandClock) "收起时钟排版与阴影参数 ▲" else "展开字号、纵坐标与阴影调参 ▼")
        }
        if (expandClock) {
            IntSliderRow("时钟字号", classicClock.fontSizeDp, 32..64, " dp", onFinished = onCommitClassicClock) {
                onPreviewClassicClock(classicClock.copy(fontSizeDp = it))
            }
            FloatSliderRow("无通知居中屏高占比", classicClock.centerYFraction, 0.20f..0.50f, "", 2, onFinished = onCommitClassicClock) {
                onPreviewClassicClock(classicClock.copy(centerYFraction = it))
            }
            IntSliderRow("时钟与日期间距", classicClock.dateGapDp, 4..32, " dp", onFinished = onCommitClassicClock) {
                onPreviewClassicClock(classicClock.copy(dateGapDp = it))
            }
            FloatSliderRow("数字阴影半径", classicClock.shadowRadiusPx, 0f..14f, " px", 1, onFinished = onCommitClassicClock) {
                onPreviewClassicClock(classicClock.copy(shadowRadiusPx = it))
            }
        }
    }

    StudioCard(title = "安卓 10 助手边角提示", subtitle = "亮屏锁屏与桌面左右下角弧线提示与四段回弹动画") {
        SwitchRow(
            title = "启用助手边角提示",
            summary = "进应用/抽屉/多任务/下拉/息屏时自动隐藏，尊重系统助理开关",
            checked = assistCorners.enabled,
            onCheckedChange = {
                onPreviewAssistCorners(assistCorners.copy(enabled = it))
                onCommitAssistCorners()
            },
        )
        TextButton(onClick = { expandAssist = !expandAssist }) {
            Text(if (expandAssist) "收起边角参数 ▲" else "展开显示位置与弧长参数 ▼")
        }
        if (expandAssist) {
            SwitchRow(
                title = "亮屏锁屏显示",
                summary = "锁屏底部左右角显示白色弧线提示",
                checked = assistCorners.showOnLockscreen,
                onCheckedChange = {
                    onPreviewAssistCorners(assistCorners.copy(showOnLockscreen = it))
                    onCommitAssistCorners()
                },
            )
            SwitchRow(
                title = "桌面显示并随导航条反色",
                summary = "普通桌面底部随深浅壁纸自动反色",
                checked = assistCorners.showOnHome,
                onCheckedChange = {
                    onPreviewAssistCorners(assistCorners.copy(showOnHome = it))
                    onCommitAssistCorners()
                },
            )
            FloatSliderRow("弧线长度", assistCorners.arcLengthDp, 20f..72f, " dp", 0, onFinished = onCommitAssistCorners) {
                onPreviewAssistCorners(assistCorners.copy(arcLengthDp = it))
            }
            FloatSliderRow("弧线粗细", assistCorners.strokeWidthDp, 1.5f..6.0f, " dp", 1, onFinished = onCommitAssistCorners) {
                onPreviewAssistCorners(assistCorners.copy(strokeWidthDp = it))
            }
        }
    }

    StudioCard(title = "全屏息屏壁纸 (Ambient AOD)", subtitle = "锁屏或黑屏抬手后最多显示指定秒数再转黑屏 Doze，提前亮屏自动取消") {
        SwitchRow(
            title = "启用全屏息屏壁纸",
            summary = "与 Powerhub 息屏壁纸开关双向同步",
            checked = ambientAod.enabled,
            onCheckedChange = {
                onPreviewAmbientAod(ambientAod.copy(enabled = it))
                onCommitAmbientAod()
            },
        )
        IntSliderRow(
            label = "息屏壁纸持续时长 (0=不自动熄屏)",
            value = if (ambientAod.timeoutMs <= 0) 0 else ambientAod.timeoutMs / 1000,
            range = 0..60,
            unit = " s",
            onFinished = onCommitAmbientAod,
            onChange = { sec ->
                val ms = when {
                    sec == 0 -> 0
                    sec < 3 -> 3000
                    else -> sec * 1000
                }
                onPreviewAmbientAod(ambientAod.copy(timeoutMs = ms))
            },
        )
        FloatSliderRow(
            label = "深色壁纸遮罩不透明度 (默认 0.90)",
            value = ambientAod.scrimAlpha,
            range = 0f..1f,
            unit = "",
            decimals = 2,
            onFinished = onCommitAmbientAod,
            onChange = { onPreviewAmbientAod(ambientAod.copy(scrimAlpha = it)) },
        )
        FloatSliderRow(
            label = "息屏面板亮度下限 (默认 0.025)",
            value = ambientAod.brightnessFloor,
            range = 0f..0.15f,
            unit = "",
            decimals = 3,
            onFinished = onCommitAmbientAod,
            onChange = { onPreviewAmbientAod(ambientAod.copy(brightnessFloor = it)) },
        )
        SwitchRow(
            title = "黑屏抬手重建息屏窗口",
            summary = "黑屏状态抬手触发可见 AOD 并重新计时",
            checked = ambientAod.pickupToAod,
            enabled = ambientAod.enabled,
            onCheckedChange = {
                onPreviewAmbientAod(ambientAod.copy(pickupToAod = it))
                onCommitAmbientAod()
            },
        )
    }
}

@Composable
private fun LockscreenPreviewStage(
    config: AuroraLockscreenContract.Config,
    glass: SystemGlassSpec,
    aodPreview: Boolean,
    prismTokenColor: Color,
    pulseNonce: Int,
    modifier: Modifier = Modifier,
) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(config.edgeLightEnabled, config.edgeLightStyle, pulseNonce) {
        if (!config.edgeLightEnabled) {
            phase = 0f
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            phase = (now - start) / 1_000_000_000f
        }
    }

    // Live clock refresh every 15s
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val edgeColor = when (config.edgeLightColorMode) {
        "prism_token" -> prismTokenColor
        "notification" -> Color(0xFF4FC3F7)
        "wallpaper" -> Color(0xFFCE93D8)
        else -> Color(config.edgeLightCustomColor)
    }

    val timeStr = remember(nowMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMillis))
    }
    val dateStr = remember(nowMillis) {
        SimpleDateFormat("M月d日 EEEE", Locale.getDefault()).format(Date(nowMillis))
    }
    val showSignature = config.hasVisibleSignature && (!aodPreview || config.signatureShowAod)
    val shape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .height(292.dp)
            .clip(shape)
            .background(
                if (aodPreview) {
                    Brush.verticalGradient(listOf(Color(0xFF050507), Color(0xFF000000)))
                } else {
                    Brush.linearGradient(
                        colors = listOf(
                            prismTokenColor.copy(alpha = 0.55f),
                            Color(0xFF1A2238),
                            Color(0xFF0E131F),
                        ),
                    )
                },
            )
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape),
    ) {
        // Depth wallpaper horizon silhouette (when depth is enabled and not in AOD)
        if (!aodPreview && config.clockDepthEnabled) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(prismTokenColor.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.62f),
                        radius = size.width * 0.55f,
                    ),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 0.5f, size.height * 0.62f),
                )
            }
        }

        // Animated Edge Light Preview Overlay
        if (config.edgeLightEnabled) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val breath = (0.35f + 0.65f * (0.5f + 0.5f * sin(phase * 2.4 * PI).toFloat()))
                val strokePx = when (config.edgeLightStyle) {
                    "wave" -> 9.dp.toPx()
                    "neon_arc" -> 7.dp.toPx()
                    "prism_ribbon" -> 10.dp.toPx()
                    else -> 6.dp.toPx()
                }
                val brush = when (config.edgeLightStyle) {
                    "prism_ribbon" -> Brush.sweepGradient(
                        listOf(
                            edgeColor.copy(alpha = breath),
                            Color(0xFF80DEEA).copy(alpha = breath * 0.85f),
                            Color(0xFFF48FB1).copy(alpha = breath * 0.85f),
                            edgeColor.copy(alpha = breath),
                        ),
                    )
                    else -> Brush.verticalGradient(
                        listOf(
                            edgeColor.copy(alpha = breath),
                            edgeColor.copy(alpha = breath * 0.45f),
                            edgeColor.copy(alpha = breath),
                        ),
                    )
                }
                drawRoundRect(
                    brush = brush,
                    cornerRadius = CornerRadius(28.dp.toPx(), 28.dp.toPx()),
                    style = Stroke(width = strokePx),
                )
            }
        }

        // Main Lockscreen Stack
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showSignature && config.signaturePosition == "above_clock") {
                SignaturePreviewBadge(
                    text = config.effectiveSignatureText,
                    style = config.signatureStyle,
                    aodPreview = aodPreview,
                    accentColor = prismTokenColor,
                )
                Spacer(Modifier.height(4.dp))
            }

            Text(
                text = dateStr,
                color = Color.White.copy(alpha = if (aodPreview) 0.55f else 0.86f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(2.dp))

            // Penguin / Dynamic Clock Preview (respects clockEnabled)
            val effectiveStyle = if (config.clockEnabled) config.clockStyle else "minimal"
            val fontFamily = when (config.clockFont) {
                "serif" -> FontFamily.Serif
                "mono" -> FontFamily.Monospace
                else -> FontFamily.SansSerif
            }
            val clockSize = when (effectiveStyle) {
                "bold" -> 58.sp
                "minimal" -> 42.sp
                "editorial" -> 52.sp
                else -> 50.sp
            }
            val clockWeight = when (effectiveStyle) {
                "bold" -> FontWeight.Black
                "minimal" -> FontWeight.Light
                else -> FontWeight.SemiBold
            }
            val glassClockTint = if (!aodPreview && config.clockEnabled && glass.enabled && glass.lock) {
                Color.White.copy(alpha = 0.78f)
            } else if (aodPreview) {
                Color.White.copy(alpha = 0.65f)
            } else {
                Color.White
            }

            if (effectiveStyle == "vertical") {
                val parts = timeStr.split(":")
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = parts.getOrElse(0) { "12" },
                        color = glassClockTint,
                        fontSize = 38.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 38.sp,
                    )
                    Text(
                        text = parts.getOrElse(1) { "00" },
                        color = glassClockTint.copy(alpha = 0.85f),
                        fontSize = 38.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 38.sp,
                    )
                }
            } else {
                Text(
                    text = timeStr,
                    color = glassClockTint,
                    fontSize = clockSize,
                    fontFamily = fontFamily,
                    fontWeight = clockWeight,
                    letterSpacing = if (config.clockFont == "condensed") (-2).sp else 0.sp,
                )
            }

            if (!aodPreview && config.clockEnabled && glass.enabled && glass.lock) {
                Text(
                    text = "液态玻璃字形 · blur ${glass.blurRadiusDp.roundToInt()}dp · 折射 ${glass.refraction}",
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 10.sp,
                )
            }

            Spacer(Modifier.height(8.dp))

            // 4-Slot Lockscreen Widgets Bar Preview
            if (config.widgetsEnabled) {
                val activeSlots = config.widgetSlots.filter { it != "none" }
                if (activeSlots.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        activeSlots.forEach { slotId ->
                            val capsuleShape = RoundedCornerShape(18.dp)
                            val bgColor = when {
                                aodPreview -> Color.Transparent
                                config.widgetsStyle == "glass_capsule" ->
                                    Color.White.copy(alpha = 0.16f)
                                config.widgetsStyle == "pill_outline" ->
                                    Color.Black.copy(alpha = 0.24f)
                                else -> Color.Transparent
                            }
                            val borderColor = when {
                                aodPreview -> Color.White.copy(alpha = 0.28f)
                                config.widgetsStyle == "glass_capsule" ->
                                    Color.White.copy(alpha = 0.34f)
                                config.widgetsStyle == "pill_outline" ->
                                    prismTokenColor.copy(alpha = 0.72f)
                                else -> Color.Transparent
                            }
                            Box(
                                modifier = Modifier
                                    .clip(capsuleShape)
                                    .background(bgColor)
                                    .border(1.dp, borderColor, capsuleShape)
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = "${widgetGlyph(slotId)} ${widgetShortSample(slotId)}",
                                    color = Color.White.copy(alpha = if (aodPreview) 0.55f else 0.92f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            if (showSignature && config.signaturePosition == "below_widgets") {
                Spacer(Modifier.height(8.dp))
                SignaturePreviewBadge(
                    text = config.effectiveSignatureText,
                    style = config.signatureStyle,
                    aodPreview = aodPreview,
                    accentColor = prismTokenColor,
                )
            }

            Spacer(Modifier.weight(1f))

            // Bottom Corner Shortcuts + Bottom Hint / Signature Preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShortcutBadgePreview(
                    shortcutId = config.shortcutLeft,
                    aodPreview = aodPreview,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (showSignature && config.signaturePosition == "bottom_hint") {
                        SignaturePreviewBadge(
                            text = config.effectiveSignatureText,
                            style = config.signatureStyle,
                            aodPreview = aodPreview,
                            accentColor = prismTokenColor,
                        )
                    } else {
                        Text(
                            text = if (config.longPressEdit) "长按锁屏空白区可编辑" else "长按编辑已关闭",
                            color = Color.White.copy(alpha = if (aodPreview) 0.3f else 0.58f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ShortcutBadgePreview(
                    shortcutId = config.shortcutRight,
                    aodPreview = aodPreview,
                )
            }
        }
    }
}

@Composable
private fun SignaturePreviewBadge(
    text: String,
    style: String,
    aodPreview: Boolean,
    accentColor: Color,
) {
    val pillShape = RoundedCornerShape(999.dp)
    val display = when (style) {
        "italic_quote" -> "“ $text ”"
        else -> text
    }
    val textColor = Color.White.copy(alpha = if (aodPreview) 0.62f else 0.92f)
    val bgModifier = when {
        aodPreview && style == "glass_pill" -> Modifier
            .clip(pillShape)
            .border(1.dp, Color.White.copy(alpha = 0.25f), pillShape)
            .padding(horizontal = 12.dp, vertical = 4.dp)
        !aodPreview && style == "glass_pill" -> Modifier
            .clip(pillShape)
            .background(Color.White.copy(alpha = 0.16f))
            .border(1.dp, Color.White.copy(alpha = 0.32f), pillShape)
            .padding(horizontal = 12.dp, vertical = 4.dp)
        else -> Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
    }

    Row(
        modifier = bgModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (style == "accent_dot") {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (aodPreview) Color.White.copy(alpha = 0.5f) else accentColor),
            )
        }
        Text(
            text = display,
            color = textColor,
            fontSize = 12.sp,
            fontStyle = if (style == "italic_quote") FontStyle.Italic else FontStyle.Normal,
            fontFamily = if (style == "italic_quote") FontFamily.Serif else FontFamily.SansSerif,
            fontWeight = if (style == "glass_pill") FontWeight.Medium else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ShortcutBadgePreview(
    shortcutId: String,
    aodPreview: Boolean,
) {
    if (shortcutId == "none") {
        Spacer(Modifier.size(34.dp))
        return
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (aodPreview) Color.Transparent else Color.White.copy(alpha = 0.18f))
            .border(
                1.dp,
                Color.White.copy(alpha = if (aodPreview) 0.24f else 0.34f),
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = shortcutGlyph(shortcutId),
            color = Color.White.copy(alpha = if (aodPreview) 0.5f else 0.95f),
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun ClockAndGlassPanel(
    config: AuroraLockscreenContract.Config,
    glass: SystemGlassSpec,
    onClockEnabled: (Boolean) -> Unit,
    onClockStyle: (String) -> Unit,
    onClockFont: (String) -> Unit,
    onClockDepth: (Boolean) -> Unit,
    onGlassToggle: ((SystemGlassSpec) -> SystemGlassSpec) -> Unit,
    onGlassPreview: ((SystemGlassSpec) -> SystemGlassSpec) -> Unit,
    onGlassCommit: () -> Unit,
    onResetAll: () -> Unit,
) {
    SectionCard(title = "Penguin / 灵动时钟") {
        ToggleRow("启用灵动时钟样式", "与系统设置「灵动时钟」卡片实时双向同步", config.clockEnabled, onClockEnabled)
        ToggleRow("景深壁纸层次", "主体前景遮挡时钟轮廓（AOD 熄屏自动回退）", config.clockDepthEnabled, onClockDepth)
        Text("时钟风格", style = MaterialTheme.typography.labelLarge)
        ChipRow(
            options = AuroraLockscreenContract.CLOCK_STYLES,
            selected = config.clockStyle,
            labelOf = ::clockStyleLabel,
            onSelect = onClockStyle,
        )
        Text("时钟字体", style = MaterialTheme.typography.labelLarge)
        ChipRow(
            options = AuroraLockscreenContract.CLOCK_FONTS,
            selected = config.clockFont,
            labelOf = ::clockFontLabel,
            onSelect = onClockFont,
        )
    }

    SectionCard(title = "锁屏液态玻璃光学参数") {
        ToggleRow(
            "锁屏时钟字形液态玻璃",
            "仅对时钟字形渲染折射高光，无多余背板",
            glass.enabled && glass.lock,
            { enabled -> onGlassToggle { it.copy(enabled = if (enabled) true else it.enabled, lock = enabled) } },
        )
        SliderRow(
            label = "后景高斯模糊",
            valueText = "${glass.blurRadiusDp.roundToInt()} dp",
            value = glass.blurRadiusDp,
            range = 0f..32f,
            enabled = glass.enabled && glass.lock,
            onValueChange = { v -> onGlassPreview { it.copy(blurRadiusDp = v.roundToInt().toFloat()) } },
            onValueChangeFinished = onGlassCommit,
        )
        SliderRow(
            label = "透镜折射强度",
            valueText = String.format(Locale.US, "%.2f", glass.refraction),
            value = glass.refraction,
            range = 0f..1f,
            enabled = glass.enabled && glass.lock,
            onValueChange = { v -> onGlassPreview { it.copy(refraction = (v * 100f).roundToInt() / 100f) } },
            onValueChangeFinished = onGlassCommit,
        )
        SliderRow(
            label = "光谱色散",
            valueText = String.format(Locale.US, "%.2f", glass.chromatic),
            value = glass.chromatic,
            range = 0f..0.30f,
            enabled = glass.enabled && glass.lock,
            onValueChange = { v -> onGlassPreview { it.copy(chromatic = (v * 100f).roundToInt() / 100f) } },
            onValueChangeFinished = onGlassCommit,
        )
        OutlinedButton(
            onClick = onResetAll,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("↺ 恢复全部锁屏默认配置")
        }
    }
}

@Composable
private fun WidgetsPanel(
    config: AuroraLockscreenContract.Config,
    onEnabled: (Boolean) -> Unit,
    onStyle: (String) -> Unit,
    onSlotsChanged: (List<String>) -> Unit,
) {
    SectionCard(title = "时钟下方 4 槽位小组件栏") {
        ToggleRow("启用锁屏小组件栏", "AOD 熄屏时自动降级为低功耗轮廓模式", config.widgetsEnabled, onEnabled)
        Text("胶囊样式", style = MaterialTheme.typography.labelLarge)
        ChipRow(
            options = AuroraLockscreenContract.WIDGET_STYLES,
            selected = config.widgetsStyle,
            labelOf = ::widgetStyleLabel,
            onSelect = onStyle,
        )
    }

    SectionCard(title = "4 槽位内容与排序") {
        val slots = config.widgetSlots
        slots.forEachIndexed { index, currentId ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "槽位 ${index + 1} · ${widgetLabel(currentId)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (index > 0) {
                                    val copy = slots.toMutableList()
                                    val tmp = copy[index - 1]
                                    copy[index - 1] = copy[index]
                                    copy[index] = tmp
                                    onSlotsChanged(copy)
                                }
                            },
                            enabled = index > 0,
                        ) { Text("↑") }
                        OutlinedButton(
                            onClick = {
                                if (index < slots.lastIndex) {
                                    val copy = slots.toMutableList()
                                    val tmp = copy[index + 1]
                                    copy[index + 1] = copy[index]
                                    copy[index] = tmp
                                    onSlotsChanged(copy)
                                }
                            },
                            enabled = index < slots.lastIndex,
                        ) { Text("↓") }
                    }
                }
                ChipRow(
                    options = AuroraLockscreenContract.WIDGET_SLOT_CATALOG,
                    selected = currentId,
                    labelOf = ::widgetLabel,
                    onSelect = { chosen ->
                        val copy = slots.toMutableList()
                        copy[index] = chosen
                        onSlotsChanged(copy)
                    },
                )
            }
        }
    }
}

@Composable
private fun SignaturePanel(
    config: AuroraLockscreenContract.Config,
    onEnabled: (Boolean) -> Unit,
    onTextChanged: (String) -> Unit,
    onStyle: (String) -> Unit,
    onPosition: (String) -> Unit,
    onShowAod: (Boolean) -> Unit,
) {
    val presets = listOf(
        "Stay curious.",
        "保持热爱，奔赴山海",
        "Less is more.",
        "AuroraAOSP · Prism",
    )

    SectionCard(title = "锁屏自定义签名") {
        ToggleRow("启用锁屏签名", "在锁屏展示个性短句、座右铭或失物联系信息", config.signatureEnabled, onEnabled)
        ToggleRow("AOD 息屏保持显示", "息屏时自动降级为低亮度单色并防烧屏微移", config.signatureShowAod, onShowAod)

        OutlinedTextField(
            value = config.signatureText,
            onValueChange = { input ->
                if (input.length <= AuroraLockscreenContract.MAX_SIGNATURE_LENGTH) {
                    onTextChanged(input)
                }
            },
            label = { Text("签名内容") },
            placeholder = { Text("输入锁屏个性签名（最多 ${AuroraLockscreenContract.MAX_SIGNATURE_LENGTH} 字）") },
            supportingText = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("支持最多两行展示")
                    Text("${config.signatureText.length} / ${AuroraLockscreenContract.MAX_SIGNATURE_LENGTH}")
                }
            },
            trailingIcon = {
                if (config.signatureText.isNotEmpty()) {
                    TextButton(onClick = { onTextChanged("") }) {
                        Text("清空")
                    }
                }
            },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )

        Text("灵感快捷填充", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEach { sample ->
                FilterChip(
                    selected = config.effectiveSignatureText == sample,
                    onClick = { onTextChanged(sample) },
                    label = { Text(sample) },
                )
            }
        }
    }

    SectionCard(title = "签名样式与位置") {
        Text("排版样式", style = MaterialTheme.typography.labelLarge)
        ChipRow(
            options = AuroraLockscreenContract.SIGNATURE_STYLES,
            selected = config.signatureStyle,
            labelOf = ::signatureStyleLabel,
            onSelect = onStyle,
        )
        Text("显示位置", style = MaterialTheme.typography.labelLarge)
        ChipRow(
            options = AuroraLockscreenContract.SIGNATURE_POSITIONS,
            selected = config.signaturePosition,
            labelOf = ::signaturePositionLabel,
            onSelect = onPosition,
        )
    }
}

@Composable
private fun ShortcutsPanel(
    config: AuroraLockscreenContract.Config,
    onLeftChanged: (String) -> Unit,
    onRightChanged: (String) -> Unit,
    onLongPressChanged: (Boolean) -> Unit,
) {
    SectionCard(title = "锁屏交互") {
        ToggleRow(
            "长按锁屏进入锁屏画廊",
            "长按锁屏空白区后直接拉起 org.auroraaosp.action.LOCKSCREEN_STUDIO",
            config.longPressEdit,
            onLongPressChanged,
        )
    }
    SectionCard(title = "左下角快捷方式") {
        ChipRow(
            options = AuroraLockscreenContract.SHORTCUT_CATALOG,
            selected = config.shortcutLeft,
            labelOf = ::shortcutLabel,
            onSelect = onLeftChanged,
        )
    }
    SectionCard(title = "右下角快捷方式") {
        ChipRow(
            options = AuroraLockscreenContract.SHORTCUT_CATALOG,
            selected = config.shortcutRight,
            labelOf = ::shortcutLabel,
            onSelect = onRightChanged,
        )
    }
}

@Composable
private fun EdgeLightPanel(
    config: AuroraLockscreenContract.Config,
    onEnabled: (Boolean) -> Unit,
    onStyle: (String) -> Unit,
    onColorMode: (String) -> Unit,
    onCustomColor: (Int) -> Unit,
    onSimulatePulse: () -> Unit,
) {
    val swatches = listOf(
        0xFF64B5F6.toInt(),
        0xFF81C784.toInt(),
        0xFFFFB74D.toInt(),
        0xFFF06292.toInt(),
        0xFFBA68C8.toInt(),
        0xFF4DD0E1.toInt(),
    )
    SectionCard(title = "AOD / 新通知边缘呼吸光效") {
        ToggleRow("启用边缘呼吸光效", "锁屏与熄屏收到新通知时在屏幕边缘亮起呼吸光带", config.edgeLightEnabled, onEnabled)
        Text("光效样式", style = MaterialTheme.typography.labelLarge)
        ChipRow(
            options = AuroraLockscreenContract.EDGE_LIGHT_STYLES,
            selected = config.edgeLightStyle,
            labelOf = ::edgeLightStyleLabel,
            onSelect = onStyle,
        )
        Text("配色来源", style = MaterialTheme.typography.labelLarge)
        ChipRow(
            options = AuroraLockscreenContract.EDGE_LIGHT_COLOR_MODES,
            selected = config.edgeLightColorMode,
            labelOf = ::edgeLightColorModeLabel,
            onSelect = onColorMode,
        )
        if (config.edgeLightColorMode == "custom") {
            Text("自定义光效颜色", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                swatches.forEach { argb ->
                    val selected = config.edgeLightCustomColor == argb
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                BorderStroke(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.4f),
                                ),
                                CircleShape,
                            )
                            .clickable { onCustomColor(argb) },
                    )
                }
            }
        }
        Button(
            onClick = onSimulatePulse,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(),
        ) {
            Text("✦ 模拟新通知边缘光效")
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                valueText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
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
private fun ChipRow(
    options: List<String>,
    selected: String,
    labelOf: (String) -> String,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(labelOf(option)) },
            )
        }
    }
}

private fun clockStyleLabel(id: String): String = when (id) {
    "minimal" -> "极简"
    "dynamic" -> "灵动"
    "bold" -> "大字"
    "editorial" -> "杂志衬线"
    "vertical" -> "双行竖排"
    else -> id
}

private fun clockFontLabel(id: String): String = when (id) {
    "system" -> "系统默认"
    "serif" -> "衬线体"
    "condensed" -> "紧缩体"
    "rounded" -> "圆体"
    "mono" -> "等宽体"
    else -> id
}

private fun widgetStyleLabel(id: String): String = when (id) {
    "glass_capsule" -> "液态玻璃胶囊"
    "pill_outline" -> "描边胶囊"
    "minimal_mono" -> "极简透明"
    else -> id
}

private fun signatureStyleLabel(id: String): String = when (id) {
    "minimal" -> "极简文字"
    "glass_pill" -> "液态玻璃胶囊"
    "italic_quote" -> "斜体引言"
    "accent_dot" -> "强调色圆点"
    else -> id
}

private fun signaturePositionLabel(id: String): String = when (id) {
    "below_widgets" -> "小组件下方"
    "above_clock" -> "时钟上方"
    "bottom_hint" -> "底部提示区"
    else -> id
}

private fun widgetLabel(id: String): String = when (id) {
    "weather" -> "天气"
    "battery" -> "电量"
    "media" -> "媒体"
    "torch" -> "手电筒"
    "wifi" -> "Wi-Fi"
    "bluetooth" -> "蓝牙"
    "dnd" -> "勿扰"
    "alarm" -> "闹钟"
    "calendar" -> "日程"
    "none" -> "留空"
    else -> id
}

private fun widgetGlyph(id: String): String = when (id) {
    "weather" -> "☀"
    "battery" -> "⚡"
    "media" -> "♪"
    "torch" -> "✦"
    "wifi" -> "⌁"
    "bluetooth" -> "◈"
    "dnd" -> "☾"
    "alarm" -> "◷"
    "calendar" -> "◫"
    else -> ""
}

private fun widgetShortSample(id: String): String = when (id) {
    "weather" -> "22°"
    "battery" -> "88%"
    "media" -> "播放中"
    "torch" -> "手电"
    "wifi" -> "5G"
    "bluetooth" -> "已连"
    "dnd" -> "勿扰"
    "alarm" -> "07:00"
    "calendar" -> "日程"
    else -> ""
}

private fun shortcutLabel(id: String): String = when (id) {
    "none" -> "无（原生）"
    "flashlight" -> "手电筒"
    "camera" -> "相机"
    "qr_scanner" -> "扫一扫"
    "wallet" -> "钱包"
    "dnd" -> "勿扰模式"
    "mute" -> "静音切换"
    "notes" -> "速记"
    "calculator" -> "计算器"
    else -> id
}

private fun shortcutGlyph(id: String): String = when (id) {
    "flashlight" -> "✦"
    "camera" -> "◎"
    "qr_scanner" -> "◫"
    "wallet" -> "◈"
    "dnd" -> "☾"
    "mute" -> "✕"
    "notes" -> "≡"
    "calculator" -> "⊞"
    else -> "·"
}

private fun edgeLightStyleLabel(id: String): String = when (id) {
    "pulse" -> "柔和呼吸"
    "wave" -> "流光波纹"
    "neon_arc" -> "霓虹光弧"
    "prism_ribbon" -> "Prism 彩虹带"
    else -> id
}

private fun edgeLightColorModeLabel(id: String): String = when (id) {
    "prism_token" -> "跟随 .prism Token"
    "notification" -> "跟随通知色"
    "wallpaper" -> "跟随壁纸取色"
    "custom" -> "自定义颜色"
    else -> id
}
