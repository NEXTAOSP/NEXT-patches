// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.auroraaosp.proxy.model.TrafficSample

@Composable
internal fun DashboardHeroCard(
    state: ProxyUiState,
    onToggle: () -> Unit,
) {
    val running = state.status.isRunning
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (running) colors.primaryContainer else colors.surfaceContainerHigh
    )
    val content by animateColorAsState(
        if (running) colors.onPrimaryContainer else colors.onSurface
    )
    val activeProfile = state.profiles.find { it.id == state.activeProfileId }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(container)
            .clickable(enabled = !state.busy, onClick = onToggle)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = when {
                        state.busy -> "正在切换状态…"
                        running -> "系统透明代理运行中"
                        !state.status.daemonReachable -> "守护进程未连接"
                        else -> "点击启动系统透明代理"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = content,
                )
                Text(
                    text = if (running) {
                        "已运行 ${formatDuration(state.status.coreUptimeSec)} · ${activeProfile?.name ?: "未选择配置"}"
                    } else {
                        activeProfile?.let { "当前配置：${it.name}（${it.proxyCount} 节点）" }
                            ?: "请先在「配置」页导入订阅或 YAML"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = content.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (running) colors.primary else colors.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (state.busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = if (running) colors.onPrimary else colors.primary,
                    )
                } else {
                    Text(
                        text = if (running) "●" else "▶",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (running) colors.onPrimary else colors.onSurface,
                    )
                }
            }
        }

        // Stealth & TPROXY status pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusChip(
                text = "无 VPN 接口 · 无 tun0",
                highlighted = running && !state.status.stealth.usesVpnService,
            )
            StatusChip(
                text = if (state.status.routingActive) {
                    "TPROXY 表 ${state.status.routeTable}"
                } else {
                    "fwmark 0x10000000"
                },
                highlighted = state.status.routingActive,
            )
        }

        if (state.status.lastError.isNotBlank()) {
            Text(
                text = state.status.lastError,
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StatusChip(text: String, highlighted: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlighted) colors.primary.copy(alpha = 0.16f) else colors.surface.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = if (highlighted) colors.primary else colors.onSurfaceVariant,
        )
    }
}

@Composable
internal fun TrafficSpeedChartCard(
    samples: List<TrafficSample>,
    totalUp: Long,
    totalDown: Long,
    memoryBytes: Long,
) {
    val colors = MaterialTheme.colorScheme
    val latest = samples.lastOrNull() ?: TrafficSample(0L, 0L)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SpeedStat("↓ 下载速率", "${formatBytes(latest.downBytesPerSec)}/s", "累计 ${formatBytes(totalDown)}", colors.primary)
            SpeedStat("↑ 上传速率", "${formatBytes(latest.upBytesPerSec)}/s", "累计 ${formatBytes(totalUp)}", colors.tertiary)
            SpeedStat("核心内存", formatBytes(memoryBytes), "Mihomo", colors.secondary)
        }
        val downColor = colors.primary
        val upColor = colors.tertiary
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceContainerLow),
        ) {
            if (samples.size < 2) return@Canvas
            val maxVal = samples.maxOf { maxOf(it.downBytesPerSec, it.upBytesPerSec) }.coerceAtLeast(1024L).toFloat()
            val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
            val padY = 8.dp.toPx()
            val usableH = (size.height - padY * 2).coerceAtLeast(1f)

            fun buildPath(selector: (TrafficSample) -> Long): Pair<Path, Path> {
                val line = Path()
                val fill = Path()
                samples.forEachIndexed { i, s ->
                    val x = i * stepX
                    val y = size.height - padY - (selector(s).toFloat() / maxVal) * usableH
                    if (i == 0) {
                        line.moveTo(x, y)
                        fill.moveTo(x, size.height)
                        fill.lineTo(x, y)
                    } else {
                        line.lineTo(x, y)
                        fill.lineTo(x, y)
                    }
                }
                fill.lineTo(size.width, size.height)
                fill.close()
                return line to fill
            }

            val (downLine, downFill) = buildPath { it.downBytesPerSec }
            val (upLine, _) = buildPath { it.upBytesPerSec }

            drawPath(
                path = downFill,
                brush = Brush.verticalGradient(listOf(downColor.copy(alpha = 0.25f), Color.Transparent)),
            )
            drawPath(downLine, color = downColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
            drawPath(upLine, color = upColor.copy(alpha = 0.85f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            drawLine(
                color = colors.outlineVariant.copy(alpha = 0.35f),
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 1f,
            )
        }
    }
}

@Composable
private fun SpeedStat(label: String, value: String, sub: String, tint: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = tint)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun OutboundModeCard(
    currentMode: String,
    onSelectMode: (String) -> Unit,
) {
    val modes = listOf("rule" to "规则分流", "global" to "全局代理", "direct" to "全局直连")
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        modes.forEach { (key, title) ->
            val selected = currentMode == key
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
                    .clickable { onSelectMode(key) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}

internal fun formatDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return when {
        h > 0 -> String.format("%d:%02d:%02d", h, m, s)
        else -> String.format("%02d:%02d", m, s)
    }
}
