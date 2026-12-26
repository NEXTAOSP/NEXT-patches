/*
 * Copyright (C) 2026 NEXTAOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.auroraaosp.proxy.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.auroraaosp.proxy.ActiveVpnInfo
import org.auroraaosp.proxy.AppEntry
import org.auroraaosp.proxy.InstallSourceRule
import org.auroraaosp.proxy.InstallerApp
import org.auroraaosp.proxy.ProxyPolicyStore
import org.auroraaosp.proxy.ProxyRouteMode
import org.auroraaosp.proxy.service.ZeroTierJoinScheduler

private enum class ProxyMainTab(val title: String) {
    PROXY("代理与防火墙"),
    ZEROTIER("ZeroTier"),
    ACCOUNT("账户恢复"),
}

private enum class AppFilter(val title: String) {
    ALL("全部"),
    CONFIGURED("已配置"),
    VPN_HIDDEN("VPN 隐藏"),
    FIREWALL("防火墙受限"),
}

class ProxyActivity : ComponentActivity() {
    private var targetUidState = mutableIntStateOf(-1)
    private var initialTabState = mutableStateOf(ProxyMainTab.PROXY)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
        ZeroTierJoinScheduler.ensureScheduled(this)

        setContent {
            val dark = isSystemInDarkTheme()
            SideEffect {
                window.insetsController?.let { controller ->
                    val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    controller.setSystemBarsAppearance(if (dark) 0 else lightMask, lightMask)
                }
            }
            val colors = if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            MaterialTheme(colorScheme = colors) {
                ProxyControlScreen(
                    targetUid = targetUidState.intValue,
                    requestedTab = initialTabState.value,
                    onRequestPhonePermission = {
                        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
                            requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 1001)
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        targetUidState.intValue = intent?.getIntExtra(Intent.EXTRA_UID, -1) ?: -1
        when (intent?.action) {
            "org.auroraaosp.proxy.ACTION_ZEROTIER" -> initialTabState.value = ProxyMainTab.ZEROTIER
            "org.auroraaosp.proxy.ACTION_ACCOUNT" -> initialTabState.value = ProxyMainTab.ACCOUNT
            else -> if (targetUidState.intValue > 0) initialTabState.value = ProxyMainTab.PROXY
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProxyControlScreen(
    targetUid: Int,
    requestedTab: ProxyMainTab,
    onRequestPhonePermission: () -> Unit,
) {
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(requestedTab) }
    LaunchedEffect(requestedTab) {
        activeTab = requestedTab
    }
    var overrideEnabled by remember { mutableStateOf(ProxyPolicyStore.isOverrideEnabled(context)) }
    var defaultRestrictNew by remember {
        mutableStateOf(ProxyPolicyStore.getDefaultRestrictNewApps(context))
    }
    var cleartextPolicy by remember {
        mutableIntStateOf(ProxyPolicyStore.getCleartextPolicy(context))
    }
    var activeVpn by remember { mutableStateOf(ActiveVpnInfo(active = false)) }
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(AppFilter.ALL) }
    var showSystemApps by remember { mutableStateOf(false) }
    var showGlobalSettings by remember { mutableStateOf(false) }
    var expandedPkg by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var installAutoEnabled by remember {
        mutableStateOf(ProxyPolicyStore.isInstallAutoEnabled(context))
    }
    var installRules by remember { mutableStateOf(ProxyPolicyStore.loadInstallRules(context)) }
    var showSourcePicker by remember { mutableStateOf(false) }
    var installerApps by remember { mutableStateOf<List<InstallerApp>>(emptyList()) }
    var sourceQuery by remember { mutableStateOf("") }

    val listState = rememberLazyListState()

    LaunchedEffect(reloadNonce) {
        val vpn = withContext(Dispatchers.IO) { ProxyPolicyStore.getActiveVpnInfo(context) }
        val loaded = withContext(Dispatchers.IO) { ProxyPolicyStore.loadApps(context, vpn) }
        activeVpn = vpn
        apps = loaded
    }

    LaunchedEffect(showSourcePicker) {
        if (showSourcePicker && installerApps.isEmpty()) {
            installerApps = withContext(Dispatchers.IO) {
                ProxyPolicyStore.loadInstallerApps(context)
            }
        }
    }

    LaunchedEffect(targetUid, apps) {
        if (targetUid > 0 && apps.isNotEmpty()) {
            val match = apps.firstOrNull { it.uid == targetUid }
            if (match != null) {
                if (match.isSystem) showSystemApps = true
                expandedPkg = match.packageName
            }
        }
    }

    val filteredApps = remember(apps, searchQuery, selectedFilter, showSystemApps) {
        val q = searchQuery.trim().lowercase()
        apps.filter { app ->
            if (!showSystemApps && app.isSystem &&
                app.routeMode == ProxyRouteMode.FOLLOW_VPN &&
                !app.vpnHidden &&
                !app.firewall.isRestricted
            ) {
                return@filter false
            }
            if (q.isNotEmpty() &&
                !app.label.lowercase().contains(q) &&
                !app.packageName.lowercase().contains(q)
            ) {
                return@filter false
            }
            when (selectedFilter) {
                AppFilter.ALL -> true
                AppFilter.CONFIGURED ->
                    app.routeMode != ProxyRouteMode.FOLLOW_VPN || app.vpnHidden || app.firewall.isRestricted
                AppFilter.VPN_HIDDEN -> app.vpnHidden
                AppFilter.FIREWALL -> app.firewall.isRestricted
            }
        }
    }

    LaunchedEffect(targetUid, filteredApps) {
        if (targetUid > 0) {
            val idx = filteredApps.indexOfFirst { it.uid == targetUid }
            if (idx >= 0) {
                listState.animateScrollToItem(idx + 2)
            }
        }
    }

    fun updateInstallRules(transform: (List<InstallSourceRule>) -> List<InstallSourceRule>) {
        val updated = transform(installRules)
        installRules = updated
        ProxyPolicyStore.saveInstallRules(context, updated)
    }

    fun installSourceLabel(sourcePackage: String): String =
        apps.firstOrNull { it.packageName == sourcePackage }?.label
            ?: installerApps.firstOrNull { it.packageName == sourcePackage }?.label
            ?: sourcePackage

    val forceProxyCount = apps.count { it.routeMode == ProxyRouteMode.FORCE_PROXY }
    val forceDirectCount = apps.count { it.routeMode == ProxyRouteMode.FORCE_DIRECT }
    val vpnHiddenCount = apps.count { it.vpnHidden }
    val firewallBlockedCount = apps.count { it.firewall.isRestricted }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("NEXTAOSP 网络中心") },
                    actions = {
                        if (activeTab == ProxyMainTab.PROXY) {
                            AssistChip(
                                onClick = { showGlobalSettings = !showGlobalSettings },
                                label = { Text(if (showGlobalSettings) "收起全局" else "全局安全") },
                            )
                            Spacer(Modifier.padding(end = 8.dp))
                        }
                    },
                )
                PrimaryTabRow(selectedTabIndex = activeTab.ordinal) {
                    ProxyMainTab.entries.forEach { tab ->
                        Tab(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            text = { Text(tab.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        when (activeTab) {
            ProxyMainTab.ZEROTIER -> ZeroTierTabScreen(modifier = Modifier.padding(padding))
            ProxyMainTab.ACCOUNT -> ZeroTierAccountTabScreen(
                onRequestPhonePermission = onRequestPhonePermission,
                modifier = Modifier.padding(padding),
            )
            ProxyMainTab.PROXY -> LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header_status") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (overrideEnabled && activeVpn.active) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "系统级透明代理接管",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (activeVpn.active) {
                                        val name = activeVpn.appLabel ?: activeVpn.packageName ?: "外部 VPN"
                                        val iface = activeVpn.interfaceName?.let { " ($it)" }.orEmpty()
                                        "当前活跃 VPN：$name$iface · 切换分流立即生效"
                                    } else {
                                        "未检测到活跃 VPN，请先开启 FlClash / sing-box 等客户端"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Switch(
                                checked = overrideEnabled,
                                onCheckedChange = { checked ->
                                    overrideEnabled = checked
                                    ProxyPolicyStore.setOverrideEnabled(context, checked)
                                },
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "强制代理 $forceProxyCount · 强制直连 $forceDirectCount · VPN 隐藏 $vpnHiddenCount · 防火墙受限 $firewallBlockedCount",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            if (showGlobalSettings) {
                item(key = "global_security") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "全局网络安全（VoltageOS 防火墙）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("新安装应用默认禁止联网", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = defaultRestrictNew,
                                    onCheckedChange = { checked ->
                                        defaultRestrictNew = checked
                                        ProxyPolicyStore.setDefaultRestrictNewApps(context, checked)
                                    },
                                )
                            }
                            Text("全局明文流量限制", style = MaterialTheme.typography.bodySmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(-1 to "关闭", 1 to "仅记录", 2 to "阻断非 TLS").forEach { (value, label) ->
                                    FilterChip(
                                        selected = cleartextPolicy == value,
                                        onClick = {
                                            cleartextPolicy = value
                                            ProxyPolicyStore.setCleartextPolicy(context, value)
                                        },
                                        label = { Text(label) },
                                    )
                                }
                            }

                            HorizontalDivider()

                            Text(
                                text = "按安装来源自动配置新应用",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("启用安装来源规则", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = installAutoEnabled,
                                    onCheckedChange = { checked ->
                                        installAutoEnabled = checked
                                        ProxyPolicyStore.setInstallAutoEnabled(context, checked)
                                    },
                                )
                            }
                            Text(
                                text = "仅对之后新安装的应用生效；应用更新和已安装应用不会被追溯修改。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            installRules.forEach { rule ->
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = installSourceLabel(rule.sourcePackage),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = rule.sourcePackage,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                updateInstallRules { rules ->
                                                    rules.filterNot {
                                                        it.sourcePackage == rule.sourcePackage
                                                    }
                                                }
                                            },
                                        ) {
                                            Text("移除")
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("隐藏 VPN", style = MaterialTheme.typography.bodySmall)
                                        Switch(
                                            checked = rule.hideVpn,
                                            onCheckedChange = { checked ->
                                                updateInstallRules { rules ->
                                                    rules.map {
                                                        if (it.sourcePackage == rule.sourcePackage) {
                                                            it.copy(hideVpn = checked)
                                                        } else {
                                                            it
                                                        }
                                                    }
                                                }
                                            },
                                        )
                                    }
                                    Text("代理分流", style = MaterialTheme.typography.labelSmall)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(
                                            ProxyRouteMode.FOLLOW_VPN to "跟随 VPN",
                                            ProxyRouteMode.FORCE_PROXY to "强制代理",
                                            ProxyRouteMode.FORCE_DIRECT to "强制直连",
                                        ).forEach { (mode, label) ->
                                            FilterChip(
                                                selected = rule.routeMode == mode,
                                                onClick = {
                                                    updateInstallRules { rules ->
                                                        rules.map {
                                                            if (it.sourcePackage == rule.sourcePackage) {
                                                                it.copy(routeMode = mode)
                                                            } else {
                                                                it
                                                            }
                                                        }
                                                    }
                                                },
                                                label = { Text(label) },
                                            )
                                        }
                                    }
                                }
                            }
                            OutlinedButton(onClick = { showSourcePicker = true }) {
                                Text("添加安装来源")
                            }
                        }
                    }
                }
            }

            item(key = "search_and_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("搜索应用名称或包名") },
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AppFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { selectedFilter = filter },
                                label = { Text(filter.title) },
                            )
                        }
                        FilterChip(
                            selected = showSystemApps,
                            onClick = { showSystemApps = !showSystemApps },
                            label = { Text("系统应用") },
                        )
                    }
                }
            }

            items(items = filteredApps, key = { it.packageName }) { app ->
                val expanded = expandedPkg == app.packageName
                AppPolicyCard(
                    app = app,
                    expanded = expanded,
                    onToggleExpand = {
                        expandedPkg = if (expanded) null else app.packageName
                    },
                    onRouteModeChanged = { newMode ->
                        ProxyPolicyStore.setAppRouteMode(context, app.packageName, newMode)
                        apps = apps.map {
                            if (it.packageName == app.packageName) it.copy(routeMode = newMode) else it
                        }
                    },
                    onVpnHideChanged = { hidden ->
                        ProxyPolicyStore.setAppVpnHidden(context, app.packageName, hidden)
                        apps = apps.map {
                            if (it.packageName == app.packageName) it.copy(vpnHidden = hidden) else it
                        }
                    },
                    onRestartApp = {
                        val ok = ProxyPolicyStore.forceStopApp(context, app.packageName)
                        Toast.makeText(
                            context,
                            if (ok) "已停止 ${app.label}，下次启动网卡层 VPN 隐藏生效" else "停止失败",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    onFirewallBitChanged = { bit, enabled ->
                        ProxyPolicyStore.updateFirewallBit(context, app.uid, bit, enabled)
                        reloadNonce++
                    },
                )
            }
        }
        }
    }

    if (showSourcePicker) {
        val filteredInstallers = installerApps.filter { candidate ->
            val q = sourceQuery.trim().lowercase()
            q.isEmpty() ||
                candidate.label.lowercase().contains(q) ||
                candidate.packageName.lowercase().contains(q)
        }
        AlertDialog(
            onDismissRequest = {
                showSourcePicker = false
                sourceQuery = ""
            },
            title = { Text("选择安装来源") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sourceQuery,
                        onValueChange = { sourceQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("搜索来源应用") },
                    )
                    if (filteredInstallers.isEmpty()) {
                        Text("没有匹配的应用", style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                            items(filteredInstallers, key = { it.packageName }) { candidate ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (installRules.none {
                                                    it.sourcePackage == candidate.packageName
                                                }) {
                                                updateInstallRules { rules ->
                                                    rules + InstallSourceRule(
                                                        sourcePackage = candidate.packageName,
                                                        hideVpn = true,
                                                        routeMode = ProxyRouteMode.FOLLOW_VPN,
                                                    )
                                                }
                                            }
                                            showSourcePicker = false
                                            sourceQuery = ""
                                        }
                                        .padding(vertical = 8.dp),
                                ) {
                                    Text(
                                        text = candidate.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = candidate.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSourcePicker = false
                        sourceQuery = ""
                    },
                ) { Text("关闭") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppPolicyCard(
    app: AppEntry,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRouteModeChanged: (ProxyRouteMode) -> Unit,
    onVpnHideChanged: (Boolean) -> Unit,
    onRestartApp: () -> Unit,
    onFirewallBitChanged: (Int, Boolean) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${app.packageName} · UID ${app.uid}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            val badges = buildList {
                if (app.isProtectedDirect) add("系统保护·直连")
                when (app.routeMode) {
                    ProxyRouteMode.FORCE_PROXY -> add("强制代理")
                    ProxyRouteMode.FORCE_DIRECT -> add("强制直连")
                    ProxyRouteMode.FOLLOW_VPN -> Unit
                }
                if (app.vpnHidden) add("VPN 隐藏")
                if (app.firewall.rejectAll) add("已禁网")
                else if (app.firewall.isVpnOnly) add("仅限 VPN")
                else if (app.firewall.isRestricted) add("部分限网")
            }
            if (badges.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = badges.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (expanded) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))

                Text("代理分流（切换立即生效）", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                if (app.isProtectedDirect) {
                    Text(
                        text = "VPN 客户端自身或 ZeroTier 互联组件已由系统保护，始终直连以防回环。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ProxyRouteMode.FOLLOW_VPN to "跟随 VPN",
                            ProxyRouteMode.FORCE_PROXY to "强制代理",
                            ProxyRouteMode.FORCE_DIRECT to "强制直连",
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = app.routeMode == mode,
                                onClick = { onRouteModeChanged(mode) },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("逐应用 VPN 隐藏", style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = "隐藏 TRANSPORT_VPN / tun0 接口与路由（框架层立即生效）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = app.vpnHidden,
                        onCheckedChange = onVpnHideChanged,
                    )
                }
                if (app.vpnHidden) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(onClick = onRestartApp) {
                        Text("停止应用（使底层网卡隐藏立即生效）")
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("系统防火墙（VoltageOS）", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = !app.firewall.rejectAll,
                        onClick = {
                            onFirewallBitChanged(
                                ProxyPolicyStore.POLICY_REJECT_ALL,
                                !app.firewall.rejectAll,
                            )
                        },
                        label = { Text(if (app.firewall.rejectAll) "联网：已禁" else "联网：允许") },
                    )
                    FilterChip(
                        selected = !app.firewall.rejectWifi,
                        onClick = {
                            onFirewallBitChanged(
                                ProxyPolicyStore.POLICY_REJECT_WIFI,
                                !app.firewall.rejectWifi,
                            )
                        },
                        label = { Text(if (app.firewall.rejectWifi) "Wi-Fi：禁" else "Wi-Fi") },
                    )
                    FilterChip(
                        selected = !app.firewall.rejectCellular,
                        onClick = {
                            onFirewallBitChanged(
                                ProxyPolicyStore.POLICY_REJECT_CELLULAR,
                                !app.firewall.rejectCellular,
                            )
                        },
                        label = { Text(if (app.firewall.rejectCellular) "流量：禁" else "流量") },
                    )
                    FilterChip(
                        selected = !app.firewall.rejectVpn,
                        onClick = {
                            onFirewallBitChanged(
                                ProxyPolicyStore.POLICY_REJECT_VPN,
                                !app.firewall.rejectVpn,
                            )
                        },
                        label = { Text(if (app.firewall.rejectVpn) "VPN：禁" else "VPN") },
                    )
                    FilterChip(
                        selected = !app.firewall.rejectMeteredBackground,
                        onClick = {
                            onFirewallBitChanged(
                                ProxyPolicyStore.POLICY_REJECT_METERED_BACKGROUND,
                                !app.firewall.rejectMeteredBackground,
                            )
                        },
                        label = { Text(if (app.firewall.rejectMeteredBackground) "后台：禁" else "后台") },
                    )
                }
            }
        }
    }
}
