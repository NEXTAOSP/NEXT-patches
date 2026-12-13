// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.auroraaosp.proxy.model.ConnectionItem
import org.auroraaosp.proxy.model.InstalledAppInfo
import org.auroraaosp.proxy.model.LogLine
import org.auroraaosp.proxy.model.ZeroTierNetworkItem

@Composable
internal fun AppsAndTrafficBoard(
    state: ProxyUiState,
    onSetAppPolicyMode: (String) -> Unit,
    onSetAppAction: (String, String?) -> Unit,
    onApplyAppPolicy: () -> Unit,
    onCloseConnection: (String) -> Unit,
    onCloseAllConnections: () -> Unit,
    onClearLogs: () -> Unit,
    onToggleZeroTier: () -> Unit,
    onConnectZeroTier: (ZeroTierNetworkItem) -> Unit,
    onDisconnectZeroTier: () -> Unit,
    onAddZeroTierClick: () -> Unit,
    onDeleteZeroTier: (String) -> Unit,
    onToggleZeroTierAllowGlobal: (String, Boolean) -> Unit,
    onProbeZeroTier: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onBackupZeroTierIdentity: () -> Unit,
    onRestoreZeroTierIdentityClick: () -> Unit,
    onToggleZeroTierAutoBypass: (Boolean) -> Unit,
    onToggleZeroTierAutoBoot: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var tab by remember { mutableIntStateOf(0) } // 0 = 分应用, 1 = ZeroTier, 2 = 连接, 3 = 日志

    Column(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Sub-tab segmented pills
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                0 to "分应用 (${state.appPolicy.packageActions.size})",
                1 to if (state.zeroTierStatus.isOnline) "ZeroTier ●" else "ZeroTier",
                2 to "连接 (${state.connections.size})",
                3 to "日志 (${state.logs.size})",
            ).forEach { (idx, label) ->
                val selected = tab == idx
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
                        .clickable { tab = idx }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    )
                }
            }
        }

        when (tab) {
            0 -> PerAppProxyPanel(
                state = state,
                onSetMode = onSetAppPolicyMode,
                onSetAction = onSetAppAction,
                onApply = onApplyAppPolicy,
            )
            1 -> ZeroTierPanel(
                state = state,
                onToggleActive = onToggleZeroTier,
                onConnectNetwork = onConnectZeroTier,
                onDisconnect = onDisconnectZeroTier,
                onAddNetworkClick = onAddZeroTierClick,
                onDeleteNetwork = onDeleteZeroTier,
                onToggleAllowGlobal = onToggleZeroTierAllowGlobal,
                onProbeRoute = onProbeZeroTier,
                onCopyText = onCopyText,
                onBackupIdentity = onBackupZeroTierIdentity,
                onRestoreIdentityClick = onRestoreZeroTierIdentityClick,
                onToggleAutoBypass = onToggleZeroTierAutoBypass,
                onToggleAutoBoot = onToggleZeroTierAutoBoot,
            )
            2 -> ConnectionsPanel(
                connections = state.connections,
                totalUp = state.totalUpload,
                totalDown = state.totalDownload,
                onClose = onCloseConnection,
                onCloseAll = onCloseAllConnections,
            )
            3 -> LogsPanel(
                logs = state.logs,
                onClear = onClearLogs,
            )
        }
    }
}

@Composable
private fun PerAppProxyPanel(
    state: ProxyUiState,
    onSetMode: (String) -> Unit,
    onSetAction: (String, String?) -> Unit,
    onApply: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var search by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Mode switcher: Blacklist (default-proxy) vs Whitelist (default-direct)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val isDefaultProxy = state.appPolicy.mode == "default-proxy"
            ModeToggleChip(
                title = "黑名单模式（默认全部代理）",
                selected = isDefaultProxy,
                modifier = Modifier.weight(1f),
                onClick = { onSetMode("default-proxy") },
            )
            ModeToggleChip(
                title = "白名单模式（仅选中代理）",
                selected = !isDefaultProxy,
                modifier = Modifier.weight(1f),
                onClick = { onSetMode("default-direct") },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("搜索应用名或包名…") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            )
            FilterChip(
                selected = showSystem,
                onClick = { showSystem = !showSystem },
                label = { Text("系统应用") },
            )
        }

        Button(
            onClick = onApply,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text(if (state.status.isRunning) "立即刷新生效分应用透明路由" else "保存分应用策略")
        }

        val filtered = remember(state.installedApps, search, showSystem, state.appPolicy) {
            state.installedApps.filter { app ->
                (showSystem || !app.isSystem || state.appPolicy.packageActions.containsKey(app.packageName)) &&
                    (search.isBlank() || app.label.contains(search, ignoreCase = true) || app.packageName.contains(search, ignoreCase = true))
            }.take(120)
        }

        if (state.loadingApps) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filtered.forEach { app ->
                    PerAppRow(
                        app = app,
                        defaultMode = state.appPolicy.mode,
                        explicitAction = state.appPolicy.packageActions[app.packageName],
                        onSetAction = { act -> onSetAction(app.packageName, act) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeToggleChip(title: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.secondaryContainer else colors.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PerAppRow(
    app: InstalledAppInfo,
    defaultMode: String,
    explicitAction: String?,
    onSetAction: (String?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val effective = explicitAction ?: if (defaultMode == "default-proxy") "proxy" else "direct"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${app.packageName} · UID ${app.uid}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (app.isExempt) {
                Text("系统豁免直连", style = MaterialTheme.typography.labelSmall, color = colors.primary)
            }
        }
        if (app.sharedPackages.isNotEmpty()) {
            Text(
                text = "共享 UID：${app.sharedPackages.joinToString(", ")}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!app.isExempt) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("proxy" to "代理", "direct" to "直连", "block" to "阻断").forEach { (act, title) ->
                    val isSelected = effective == act
                    val isExplicit = explicitAction == act
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    isSelected && act == "block" -> colors.errorContainer
                                    isSelected && act == "proxy" -> colors.primaryContainer
                                    isSelected -> colors.secondaryContainer
                                    else -> colors.surfaceContainerHighest.copy(alpha = 0.5f)
                                }
                            )
                            .clickable {
                                val defaultAct = if (defaultMode == "default-proxy") "proxy" else "direct"
                                onSetAction(if (act == defaultAct) null else act)
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = if (isExplicit) "$title*" else title,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isSelected && act == "block" -> colors.onErrorContainer
                                isSelected && act == "proxy" -> colors.onPrimaryContainer
                                isSelected -> colors.onSecondaryContainer
                                else -> colors.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionsPanel(
    connections: List<ConnectionItem>,
    totalUp: Long,
    totalDown: Long,
    onClose: (String) -> Unit,
    onCloseAll: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var search by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "累计 ↑ ${formatBytes(totalUp)}  ↓ ${formatBytes(totalDown)}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            TextButton(
                onClick = onCloseAll,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
            ) { Text("断开全部") }
        }
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("按域名、IP、规则、节点或进程筛选…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )
        val filtered = remember(connections, search) {
            connections.filter { c ->
                search.isBlank() ||
                    c.host.contains(search, ignoreCase = true) ||
                    c.rule.contains(search, ignoreCase = true) ||
                    c.chains.any { it.contains(search, ignoreCase = true) } ||
                    c.process.contains(search, ignoreCase = true)
            }.take(100)
        }
        if (filtered.isEmpty()) {
            Text("暂无活跃连接", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filtered.forEach { c ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceContainerLow)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${c.host}:${c.destinationPort}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { onClose(c.id) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Text("断开") }
                        }
                        Text(
                            text = "${c.network.uppercase()} · ${c.rule}(${c.rulePayload}) -> ${c.chains.reversed().joinToString(" -> ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = buildString {
                                if (c.process.isNotBlank()) append("${c.process} · ")
                                append("↑ ${formatBytes(c.upload)}  ↓ ${formatBytes(c.download)}")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LogsPanel(
    logs: List<LogLine>,
    onClear: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var levelFilter by remember { mutableStateOf("all") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("all", "info", "warning", "error", "debug").forEach { lvl ->
                    FilterChip(
                        selected = levelFilter == lvl,
                        onClick = { levelFilter = lvl },
                        label = { Text(lvl.uppercase()) },
                    )
                }
            }
            TextButton(onClick = onClear) { Text("清空") }
        }
        val filtered = remember(logs, levelFilter) {
            logs.asReversed().filter { levelFilter == "all" || it.level.equals(levelFilter, ignoreCase = true) }.take(120)
        }
        if (filtered.isEmpty()) {
            Text("暂无日志输出", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceContainerLowest)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                filtered.forEach { entry ->
                    val tint = when (entry.level.lowercase()) {
                        "error" -> colors.error
                        "warning" -> Color(0xFFEF6C00)
                        "debug" -> colors.onSurfaceVariant
                        else -> colors.onSurface
                    }
                    Text(
                        text = "[${entry.level.uppercase()}] ${entry.payload}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = tint,
                    )
                }
            }
        }
    }
}
