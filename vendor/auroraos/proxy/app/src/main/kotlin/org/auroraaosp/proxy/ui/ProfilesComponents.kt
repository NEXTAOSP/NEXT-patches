// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.auroraaosp.proxy.model.ProfileItem

@Composable
internal fun ProfilesBoard(
    profiles: List<ProfileItem>,
    activeProfileId: String,
    onSelect: (String) -> Unit,
    onRefresh: (String) -> Unit,
    onEdit: (ProfileItem) -> Unit,
    onDelete: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    if (profiles.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("尚未导入任何订阅或配置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("点击下方「添加订阅链接」、「从剪贴板导入」或「导入本地 YAML」开始使用。", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        profiles.forEach { item ->
            val selected = item.id == activeProfileId
            val bg = if (selected) colors.primaryContainer else colors.surfaceContainerLow
            val fg = if (selected) colors.onPrimaryContainer else colors.onSurface
            val border = if (selected) BorderStroke(1.5.dp, colors.primary) else BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.5f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(bg)
                    .border(border, RoundedCornerShape(18.dp))
                    .clickable { onSelect(item.id) }
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = buildList {
                            if (item.proxyCount > 0) add("${item.proxyCount} 节点")
                            if (item.groupCount > 0) add("${item.groupCount} 策略组")
                            if (item.ruleCount > 0) add("${item.ruleCount} 规则")
                            if (item.lastUpdatedMs > 0L) add("更新于 ${formatDate(item.lastUpdatedMs)}")
                        }.joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = fg.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.primary)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text("当前使用", style = MaterialTheme.typography.labelSmall, color = colors.onPrimary)
                        }
                    }
                }

                // Subscription traffic bar & expiry (FlClash style)
                if (item.totalBytes > 0L) {
                    val used = (item.uploadBytes + item.downloadBytes).coerceAtLeast(0L)
                    val ratio = (used.toDouble() / item.totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )
                    val expireText = if (item.expireEpochSec > 0L) {
                        "到期 ${formatDate(item.expireEpochSec * 1000L)}"
                    } else "长期有效"
                    Text(
                        text = "已用 ${formatBytes(used)} / ${formatBytes(item.totalBytes)} · $expireText",
                        style = MaterialTheme.typography.labelSmall,
                        color = fg.copy(alpha = 0.8f),
                    )
                }

                // Action row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (item.url.isNotBlank()) {
                        FilledTonalButton(
                            onClick = { onRefresh(item.id) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) { Text("更新订阅") }
                    }
                    OutlinedButton(
                        onClick = { onEdit(item) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) { Text("编辑 YAML") }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { onDelete(item.id) },
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    ) { Text("删除") }
                }
            }
        }
    }
}

private fun formatDate(ms: Long): String {
    val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    return fmt.format(Date(ms))
}
