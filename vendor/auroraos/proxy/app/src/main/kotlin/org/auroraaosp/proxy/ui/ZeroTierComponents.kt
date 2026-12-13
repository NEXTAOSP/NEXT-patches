// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.auroraaosp.proxy.model.ZeroTierNetworkItem

@Composable
internal fun ZeroTierPanel(
    state: ProxyUiState,
    onToggleActive: () -> Unit,
    onConnectNetwork: (ZeroTierNetworkItem) -> Unit,
    onDisconnect: () -> Unit,
    onAddNetworkClick: () -> Unit,
    onDeleteNetwork: (String) -> Unit,
    onToggleAllowGlobal: (String, Boolean) -> Unit,
    onProbeRoute: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onBackupIdentity: () -> Unit,
    onRestoreIdentityClick: () -> Unit,
    onToggleAutoBypass: (Boolean) -> Unit,
    onToggleAutoBoot: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val zt = state.zeroTierStatus
    val cfg = state.zeroTier
    val heroBg by animateColorAsState(
        if (zt.isOnline) colors.tertiaryContainer
        else if (zt.isActive) colors.secondaryContainer
        else colors.surfaceContainerHigh
    )
    val heroFg by animateColorAsState(
        if (zt.isOnline) colors.onTertiaryContainer
        else if (zt.isActive) colors.onSecondaryContainer
        else colors.onSurface
    )

    var probeIp by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Hero status card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(heroBg)
                .clickable(enabled = !state.busy, onClick = onToggleActive)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = if (!zt.serviceAvailable) "ZeroTier 系统服务未就绪" else "ZeroTier · ${zt.stateLabel}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = heroFg,
                    )
                    Text(
                        text = when {
                            !zt.serviceAvailable -> zt.diagnostic.ifBlank { "等待 aurora_zerotier_system 启动" }
                            zt.activeNetworkId.isNotBlank() -> "网络 ${zt.activeNetworkId} · 系统 TAP (aurorazt0)"
                            else -> "请先在下方添加 16 位 ZeroTier Network ID"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = heroFg.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (zt.isOnline) colors.tertiary else colors.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (zt.isActive) "■" else "▶",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (zt.isOnline) colors.onTertiary else colors.onSurface,
                    )
                }
            }

            if (zt.nodeIdHex.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface.copy(alpha = 0.55f))
                        .clickable { onCopyText("ZeroTier Node ID", zt.nodeIdHex) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("节点 ID (Node ID)", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    Text(
                        text = "${zt.nodeIdHex}  ⎘",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                    )
                }
            }
        }

        // 2. Virtual NIC (aurorazt0) live telemetry
        if (zt.interfaceUp || zt.ipv4Addresses.isNotEmpty() || zt.ipv6Addresses.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainerLow)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("虚拟网卡 aurorazt0（无 VPN 接口）", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                zt.ipv4Addresses.forEach { ip ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onCopyText("ZeroTier IPv4", ip.substringBefore('/')) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("IPv4", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Text("$ip  ⎘", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = colors.primary)
                    }
                }
                zt.ipv6Addresses.forEach { ip ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onCopyText("ZeroTier IPv6", ip.substringBefore('/')) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("IPv6", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Text("$ip  ⎘", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = colors.primary)
                    }
                }
                if (zt.macAddress.isNotBlank() || zt.mtu > 0) {
                    Text(
                        text = "MAC ${zt.macAddress.ifBlank { "-" }} · MTU ${zt.mtu}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (zt.bypassCidrs.isNotEmpty() && cfg.autoBypassInProxy) {
                    Text(
                        text = "已自动绕行代理网段：${zt.bypassCidrs.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.tertiary,
                    )
                }
            }
        }

        // 3. Saved Networks list + Add button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("已保存的 ZeroTier 网络 (${cfg.networks.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Button(
                onClick = onAddNetworkClick,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) { Text("＋ 添加网络") }
        }

        if (cfg.networks.isEmpty()) {
            Text(
                text = "暂无保存的网络。点击右上角「添加网络」输入 16 位 ZeroTier Network ID，与透明代理可同时运行。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cfg.networks.forEach { item ->
                    val isSelected = item.networkId == cfg.activeNetworkId
                    val isConnected = isSelected && zt.isActive
                    val bg = if (isSelected) colors.primaryContainer.copy(alpha = 0.7f) else colors.surfaceContainerLow
                    val border = if (isSelected) BorderStroke(1.5.dp, colors.primary) else BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.5f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(bg)
                            .border(border, RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.name.ifBlank { "ZeroTier 网络" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.networkId,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            if (isConnected) {
                                OutlinedButton(
                                    onClick = onDisconnect,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) { Text("断开") }
                            } else {
                                FilledTonalButton(
                                    onClick = { onConnectNetwork(item) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) { Text("连接") }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilterChip(
                                    selected = item.allowGlobal,
                                    onClick = { onToggleAllowGlobal(item.networkId, !item.allowGlobal) },
                                    label = { Text(if (item.allowGlobal) "允许全局路由 ✓" else "仅私网路由") },
                                )
                            }
                            TextButton(
                                onClick = { onDeleteNetwork(item.networkId) },
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                            ) { Text("删除") }
                        }
                    }
                }
            }
        }

        // 4. Route & reachability probe
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceContainerLow)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("路由与对端连通性检测", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = probeIp,
                    onValueChange = { probeIp = it },
                    placeholder = { Text("输入对端 ZeroTier IP，如 10.147.20.1") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                )
                FilledTonalButton(
                    onClick = { if (probeIp.isNotBlank()) onProbeRoute(probeIp) },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("检测") }
            }
            if (state.zeroTierProbeResult.isNotBlank()) {
                Text(state.zeroTierProbeResult, style = MaterialTheme.typography.bodySmall, color = colors.primary)
            }
        }

        // 5. Proxy coexistence & Boot switches + Identity Backup/Restore
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceContainerLow)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("联动与节点身份管理", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("自动绕行 ZeroTier 网段", style = MaterialTheme.typography.bodyMedium)
                    Text("启动透明代理时自动放行 aurorazt0 所在子网", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Switch(checked = cfg.autoBypassInProxy, onCheckedChange = onToggleAutoBypass)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("开机自动连接 ZeroTier", style = MaterialTheme.typography.bodyMedium)
                    Text("系统启动后自动加入上次选中的网络", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Switch(checked = cfg.autoConnectOnBoot, onCheckedChange = onToggleAutoBoot)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onBackupIdentity,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("复制身份密钥") }
                FilledTonalButton(
                    onClick = onRestoreIdentityClick,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("导入/恢复身份") }
            }
        }
    }
}
