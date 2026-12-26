// SPDX-License-Identifier: Apache-2.0
package org.prismengine.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.prismengine.bridge.PrismSystemBridge
import org.prismengine.runtime.SystemUdfpsSpec

/**
 * Interactive Prism Studio editor for custom UDFPS fingerprint icons and animations.
 * Writes directly to `/data/system/prism/active/udfps/` via [PrismSystemBridge] and broadcasts
 * `org.prismengine.action.THEME_CHANGED` for instant live reload in SystemUI.
 */
class UdfpsStudioActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                UdfpsStudioScreen(onClose = { finish() })
            }
        }
    }
}

private val PRESET_SWATCHES = listOf(
    "#FFFFFFFF",
    "#FF80D8FF",
    "#FF69F0AE",
    "#FFFFD740",
    "#FFFF8A80",
    "#FFEA80FC",
    "#FF00E5FF",
    "#FF1E1E24",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UdfpsStudioScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val bridge = remember(context) { PrismSystemBridge(context) }

    var spec by remember { mutableStateOf(bridge.readActiveUdfps()) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var previewMode by remember { mutableIntStateOf(0) } // 0=dark lock, 1=light lock, 2=AOD

    LaunchedEffect(spec.icon) {
        previewBitmap = withContext(Dispatchers.IO) {
            val file = bridge.resolveActiveUdfpsImage() ?: return@withContext null
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val savedName = bridge.saveCustomUdfpsImage(uri)
            if (savedName != null) {
                spec = spec.copy(
                    enabled = true,
                    icon = savedName,
                    tintMode = if (spec.tintMode == "system") "none" else spec.tintMode,
                )
                previewBitmap = bridge.resolveActiveUdfpsImage()?.let {
                    runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull()
                }
                val ok = bridge.writeActiveUdfps(spec)
                statusText = if (ok) "已导入并应用自定义指纹图片" else "图片已暂存，但写入配置失败"
            } else {
                statusText = "图片解码失败，请换一张 PNG/WebP/JPEG 图片"
            }
        }
    }

    var pulsePhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(spec.pulseEnabled) {
        if (!spec.pulseEnabled) {
            pulsePhase = 0f
            return@LaunchedEffect
        }
        val start = System.currentTimeMillis()
        while (true) {
            val elapsed = (System.currentTimeMillis() - start) / 1000.0
            pulsePhase = sin(elapsed * 2.2).toFloat()
            delay(33L)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("指纹图标工坊 · UDFPS Studio", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    TextButton(onClick = onClose) { Text("返回") }
                },
                actions = {
                    TextButton(onClick = {
                        val ok = bridge.clearActiveUdfps()
                        spec = SystemUdfpsSpec()
                        previewBitmap = null
                        statusText = if (ok) "已恢复系统/图标包默认指纹图标" else "恢复默认失败"
                    }) {
                        Text("重置")
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = { imagePicker.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("选择图片")
                    }
                    Button(
                        onClick = {
                            val ok = bridge.writeActiveUdfps(spec)
                            statusText = if (ok) "已应用到系统（锁屏即时生效）" else "应用失败，请检查 Prism 系统权限"
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("应用到系统")
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Live Preview Card
            val previewBg = when (previewMode) {
                1 -> Color(0xFFE8EEF5)
                2 -> Color(0xFF000000)
                else -> Color(0xFF12151C)
            }
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = previewBg),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("深色锁屏", "浅色锁屏", "息屏 AOD").forEachIndexed { idx, label ->
                            FilterChip(
                                selected = previewMode == idx,
                                onClick = { previewMode = idx },
                                label = { Text(label, fontSize = 12.sp) },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    UdfpsLivePreview(
                        spec = spec,
                        bitmap = previewBitmap,
                        isAod = previewMode == 2,
                        isLight = previewMode == 1,
                        pulsePhase = pulsePhase,
                        modifier = Modifier.size(160.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (previewBitmap != null) {
                            "当前图片：${spec.icon ?: "自定义"} · ${spec.sizeDp}dp"
                        } else {
                            "尚未选择自定义图片（点击下方「选择图片」导入）"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (previewMode == 1) Color(0xFF334155) else Color(0xFFCBD5E1),
                    )
                }
            }

            statusText?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            // General Switch
            UdfpsStudioCard("总开关与息屏") {
                UdfpsSwitchRow("启用 Prism 自定义指纹图标", spec.enabled) {
                    spec = spec.copy(enabled = it)
                }
                UdfpsSwitchRow("在息屏 AOD 上也显示自定义图标", spec.showOnAod) {
                    spec = spec.copy(showOnAod = it)
                }
                UdfpsSwitchRow("待机呼吸脉动动画", spec.pulseEnabled) {
                    spec = spec.copy(pulseEnabled = it)
                }
                UdfpsSwitchRow("多帧动画循环播放", spec.loopAnimation) {
                    spec = spec.copy(loopAnimation = it)
                }
            }

            // Size / Transform
            UdfpsStudioCard("尺寸、圆角与位置") {
                SliderRow("图标尺寸", spec.sizeDp.toFloat(), 32f..144f, "${spec.sizeDp} dp") {
                    spec = spec.copy(sizeDp = it.roundToInt())
                }
                SliderRow("圆角 / 圆形遮罩", spec.cornerRadiusDp, 0f..72f, "${spec.cornerRadiusDp.roundToInt()} dp") {
                    spec = spec.copy(cornerRadiusDp = it)
                }
                SliderRow("旋转角度", spec.rotationDeg, -180f..180f, "${spec.rotationDeg.roundToInt()}°") {
                    spec = spec.copy(rotationDeg = it)
                }
                SliderRow("水平偏移 X", spec.offsetXDp, -32f..32f, "${spec.offsetXDp.roundToInt()} dp") {
                    spec = spec.copy(offsetXDp = it)
                }
                SliderRow("垂直偏移 Y", spec.offsetYDp, -32f..32f, "${spec.offsetYDp.roundToInt()} dp") {
                    spec = spec.copy(offsetYDp = it)
                }
                Text("图片适配方式", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("fitCenter" to "适应", "centerCrop" to "裁切铺满", "fill" to "拉伸").forEach { (key, label) ->
                        FilterChip(
                            selected = spec.scaleType == key,
                            onClick = { spec = spec.copy(scaleType = key) },
                            label = { Text(label) },
                        )
                    }
                }
            }

            // Opacity & Tint
            UdfpsStudioCard("透明度与着色") {
                SliderRow("锁屏不透明度", spec.alpha * 100f, 5f..100f, "${(spec.alpha * 100).roundToInt()}%") {
                    spec = spec.copy(alpha = (it / 100f).coerceIn(0.05f, 1f))
                }
                SliderRow("AOD 不透明度", spec.aodAlpha * 100f, 0f..100f, "${(spec.aodAlpha * 100).roundToInt()}%") {
                    spec = spec.copy(aodAlpha = (it / 100f).coerceIn(0f, 1f))
                }
                Text("着色模式", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("none" to "保留原色", "system" to "跟随系统", "custom" to "自定义颜色").forEach { (mode, label) ->
                        FilterChip(
                            selected = spec.tintMode == mode,
                            onClick = { spec = spec.copy(tintMode = mode) },
                            label = { Text(label) },
                        )
                    }
                }
                if (spec.tintMode == "custom") {
                    ColorSwatchRow(selected = spec.tintColor) {
                        spec = spec.copy(tintColor = it)
                    }
                }
            }

            // Badge & Border
            UdfpsStudioCard("背景徽章与外环描边") {
                SliderRow("背景徽章不透明度", spec.backgroundAlpha * 100f, 0f..100f, "${(spec.backgroundAlpha * 100).roundToInt()}%") {
                    val alpha = (it / 100f).coerceIn(0f, 1f)
                    spec = spec.copy(
                        backgroundAlpha = alpha,
                        backgroundColor = spec.backgroundColor ?: if (alpha > 0f) "#FF1E1E24" else null,
                    )
                }
                if (spec.backgroundAlpha > 0f) {
                    ColorSwatchRow(selected = spec.backgroundColor) {
                        spec = spec.copy(backgroundColor = it)
                    }
                }
                SliderRow("外环描边宽度", spec.strokeWidthDp, 0f..6f, "${"%.1f".format(spec.strokeWidthDp)} dp") {
                    spec = spec.copy(
                        strokeWidthDp = it,
                        strokeColor = spec.strokeColor ?: if (it > 0f) "#FFFFFFFF" else null,
                    )
                }
                if (spec.strokeWidthDp > 0f) {
                    ColorSwatchRow(selected = spec.strokeColor) {
                        spec = spec.copy(strokeColor = it)
                    }
                }
                SliderRow("动画帧时长", spec.frameDurationMs.toFloat(), 16f..250f, "${spec.frameDurationMs} ms") {
                    spec = spec.copy(frameDurationMs = it.roundToInt())
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun UdfpsStudioCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun UdfpsSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(display, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun ColorSwatchRow(selected: String?, onPick: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PRESET_SWATCHES.forEach { hex ->
            val color = Color(AndroidColor.parseColor(hex))
            val isSelected = selected.equals(hex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray,
                        shape = CircleShape,
                    )
                    .clickable { onPick(hex) },
            )
        }
    }
}

@Composable
private fun UdfpsLivePreview(
    spec: SystemUdfpsSpec,
    bitmap: Bitmap?,
    isAod: Boolean,
    isLight: Boolean,
    pulsePhase: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    ComposeCanvas(modifier = modifier) {
        val canvas = drawContext.canvas.nativeCanvas
        val cx = size.width / 2f + spec.offsetXDp * density
        val cy = size.height / 2f + spec.offsetYDp * density
        val drawSize = (spec.sizeDp * density).coerceAtMost(min(size.width, size.height))
        val half = drawSize / 2f
        val rect = RectF(cx - half, cy - half, cx + half, cy + half)
        val radius = (spec.cornerRadiusDp * density).coerceAtMost(half)
        val effectiveAlpha = (if (isAod) spec.aodAlpha else spec.alpha).coerceIn(0f, 1f)
        val alphaInt = (effectiveAlpha * 255f).roundToInt().coerceIn(0, 255)
        val pulseScale = if (spec.pulseEnabled) 1f + 0.045f * pulsePhase else 1f

        // Subtle sensor guide ring
        val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * density
            color = if (isLight) 0x33000000 else 0x33FFFFFF
        }
        canvas.drawCircle(size.width / 2f, size.height / 2f, 34f * density, guidePaint)

        canvas.save()
        if (spec.rotationDeg != 0f) canvas.rotate(spec.rotationDeg, cx, cy)
        if (pulseScale != 1f) canvas.scale(pulseScale, pulseScale, cx, cy)

        spec.backgroundColor?.let { hex ->
            if (spec.backgroundAlpha > 0f) {
                runCatching { AndroidColor.parseColor(hex) }.getOrNull()?.let { color ->
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        this.color = color
                        alpha = (spec.backgroundAlpha * effectiveAlpha * 255f).roundToInt().coerceIn(0, 255)
                    }
                    canvas.drawRoundRect(rect, radius, radius, bgPaint)
                }
            }
        }

        if (bitmap != null) {
            if (radius > 0.5f) {
                val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
                canvas.save()
                canvas.clipPath(clip)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = alphaInt
                colorFilter = when (spec.tintMode) {
                    "none" -> null
                    "custom" -> spec.tintColor?.let { hex ->
                        runCatching { AndroidColor.parseColor(hex) }.getOrNull()?.let { c ->
                            PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN)
                        }
                    }
                    else -> PorterDuffColorFilter(
                        if (isLight) AndroidColor.BLACK else AndroidColor.WHITE,
                        PorterDuff.Mode.SRC_IN,
                    )
                }
            }
            val bw = bitmap.width.toFloat()
            val bh = bitmap.height.toFloat()
            when (spec.scaleType) {
                "fill" -> canvas.drawBitmap(bitmap, Rect(0, 0, bitmap.width, bitmap.height), rect, paint)
                "centerCrop" -> {
                    val scale = max(rect.width() / bw, rect.height() / bh)
                    val m = Matrix().apply {
                        setScale(scale, scale)
                        postTranslate(rect.centerX() - bw * scale / 2f, rect.centerY() - bh * scale / 2f)
                    }
                    canvas.drawBitmap(bitmap, m, paint)
                }
                else -> {
                    val scale = min(rect.width() / bw, rect.height() / bh)
                    val dw = bw * scale
                    val dh = bh * scale
                    val dst = RectF(
                        rect.centerX() - dw / 2f,
                        rect.centerY() - dh / 2f,
                        rect.centerX() + dw / 2f,
                        rect.centerY() + dh / 2f,
                    )
                    canvas.drawBitmap(bitmap, Rect(0, 0, bitmap.width, bitmap.height), dst, paint)
                }
            }
            if (radius > 0.5f) canvas.restore()
        } else {
            val phPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f * density
                color = if (isLight) 0xFF1E293B.toInt() else 0xFFE2E8F0.toInt()
                alpha = alphaInt
            }
            canvas.drawCircle(cx, cy, half * 0.55f, phPaint)
            canvas.drawCircle(cx, cy, half * 0.3f, phPaint)
        }

        spec.strokeColor?.let { hex ->
            if (spec.strokeWidthDp > 0f) {
                runCatching { AndroidColor.parseColor(hex) }.getOrNull()?.let { color ->
                    val sw = spec.strokeWidthDp * density
                    val inset = sw / 2f
                    val borderRect = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
                    val stPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = sw
                        this.color = color
                        alpha = alphaInt
                    }
                    canvas.drawRoundRect(
                        borderRect,
                        (radius - inset).coerceAtLeast(0f),
                        (radius - inset).coerceAtLeast(0f),
                        stPaint,
                    )
                }
            }
        }

        canvas.restore()
    }
}
