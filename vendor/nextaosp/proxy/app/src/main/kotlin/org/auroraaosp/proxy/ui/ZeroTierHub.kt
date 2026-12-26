// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.auroraaosp.proxy.account.AccountApiClient
import org.auroraaosp.proxy.account.AccountApiException
import org.auroraaosp.proxy.account.AccountDeviceIds
import org.auroraaosp.proxy.account.AccountDeviceKey
import org.auroraaosp.proxy.account.AccountIdsException
import org.auroraaosp.proxy.account.AccountStore
import org.auroraaosp.proxy.account.AccountZtConfig
import org.auroraaosp.proxy.account.ZeroTierAccountClient
import org.auroraaosp.proxy.data.ZeroTierClient
import org.auroraaosp.proxy.data.ZeroTierSettingsStore
import org.auroraaosp.proxy.model.ZeroTierAccountState
import org.auroraaosp.proxy.model.ZeroTierNetworkItem
import org.auroraaosp.proxy.model.ZeroTierRuntimeStatus
import org.auroraaosp.proxy.model.ZeroTierSettings
import org.auroraaosp.proxy.service.ZeroTierJoinScheduler

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "已复制 $label", Toast.LENGTH_SHORT).show()
}

@Composable
internal fun ZeroTierTabScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember { ZeroTierClient() }
    val store = remember { ZeroTierSettingsStore(context) }

    var settings by remember { mutableStateOf(store.load()) }
    var status by remember { mutableStateOf(ZeroTierRuntimeStatus()) }
    var busy by remember { mutableStateOf(false) }
    var probeIp by rememberSaveable { mutableStateOf("") }
    var probeResult by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var restoreInput by remember { mutableStateOf("") }

    LaunchedEffect(settings.activeNetworkId) {
        while (true) {
            status = client.getStatus(settings.activeNetworkId)
            delay(2_000)
        }
    }

    fun connect(item: ZeroTierNetworkItem) {
        scope.launch {
            busy = true
            val next = settings.copy(activeNetworkId = item.networkId)
            store.save(next)
            settings = next
            val res = client.start(item.networkId, item.allowGlobal)
            res.onFailure { Toast.makeText(context, it.message ?: "启动失败", Toast.LENGTH_LONG).show() }
            status = client.getStatus(item.networkId)
            busy = false
        }
    }

    fun disconnect() {
        scope.launch {
            busy = true
            client.stop().onFailure { Toast.makeText(context, it.message ?: "断开失败", Toast.LENGTH_LONG).show() }
            status = client.getStatus(settings.activeNetworkId)
            busy = false
        }
    }

    val colors = MaterialTheme.colorScheme
    val heroBg by animateColorAsState(
        when {
            status.isOnline -> colors.tertiaryContainer
            status.isActive -> colors.secondaryContainer
            else -> colors.surfaceContainerHigh
        },
        label = "ztHeroBg",
    )
    val heroFg by animateColorAsState(
        when {
            status.isOnline -> colors.onTertiaryContainer
            status.isActive -> colors.onSecondaryContainer
            else -> colors.onSurface
        },
        label = "ztHeroFg",
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "zt_hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(heroBg)
                    .clickable(enabled = !busy) {
                        if (status.isActive) {
                            disconnect()
                        } else {
                            val active = settings.networks.firstOrNull { it.networkId == settings.activeNetworkId }
                                ?: settings.networks.firstOrNull()
                            if (active != null) connect(active) else showAddDialog = true
                        }
                    }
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
                            text = if (!status.serviceAvailable) "ZeroTier 系统服务未就绪" else "ZeroTier · ${status.stateLabel}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = heroFg,
                        )
                        Text(
                            text = when {
                                !status.serviceAvailable -> status.diagnostic.ifBlank { "等待 aurora_zerotier_system 启动" }
                                status.activeNetworkId.isNotBlank() -> "网络 ${status.activeNetworkId} · 系统 TAP (aurorazt0)"
                                else -> "请先添加 16 位 ZeroTier Network ID"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = heroFg.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (status.isOnline) colors.tertiary else colors.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (status.isActive) "■" else "▶",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (status.isOnline) colors.onTertiary else colors.onSurface,
                        )
                    }
                }
                if (status.nodeIdHex.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface.copy(alpha = 0.55f))
                            .clickable { copyToClipboard(context, "ZeroTier Node ID", status.nodeIdHex) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("节点 ID", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        Text(
                            text = "${status.nodeIdHex}  ⎘",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                        )
                    }
                }
            }
        }

        if (status.interfaceUp || status.ipv4Addresses.isNotEmpty() || status.ipv6Addresses.isNotEmpty()) {
            item(key = "zt_nic") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("虚拟网卡 aurorazt0（无 VPN 占用）", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        status.ipv4Addresses.forEach { ip ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { copyToClipboard(context, "ZeroTier IPv4", ip.substringBefore('/')) },
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("IPv4", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                Text("$ip  ⎘", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = colors.primary)
                            }
                        }
                        status.ipv6Addresses.forEach { ip ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { copyToClipboard(context, "ZeroTier IPv6", ip.substringBefore('/')) },
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("IPv6", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                Text("$ip  ⎘", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = colors.primary)
                            }
                        }
                        if (status.macAddress.isNotBlank() || status.mtu > 0) {
                            Text(
                                text = "MAC ${status.macAddress.ifBlank { "-" }} · MTU ${status.mtu}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        item(key = "zt_networks_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("已保存的网络 (${settings.networks.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) { Text("＋ 添加网络") }
            }
        }

        if (settings.networks.isEmpty()) {
            item(key = "zt_networks_empty") {
                Text(
                    text = "暂无保存的网络。可点击「添加网络」手动输入 16 位 Network ID，或在「账户恢复」页自动同步。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        } else {
            items(settings.networks.size, key = { "zt_net_${settings.networks[it].networkId}" }) { idx ->
                val item = settings.networks[idx]
                val isSelected = item.networkId == settings.activeNetworkId
                val isConnected = isSelected && status.isActive
                val bg = if (isSelected) colors.primaryContainer.copy(alpha = 0.6f) else colors.surfaceContainerLow
                val border = if (isSelected) BorderStroke(1.5.dp, colors.primary) else BorderStroke(0.5.dp, colors.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(bg)
                        .border(border, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                onClick = { disconnect() },
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) { Text("断开") }
                        } else {
                            FilledTonalButton(
                                onClick = { connect(item) },
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) { Text("连接") }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("允许公网路由", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            Switch(
                                checked = item.allowGlobal,
                                onCheckedChange = { checked ->
                                    val updated = settings.networks.map {
                                        if (it.networkId == item.networkId) it.copy(allowGlobal = checked) else it
                                    }
                                    settings = settings.copy(networks = updated)
                                    store.save(settings)
                                },
                            )
                        }
                        TextButton(onClick = {
                            settings = store.removeNetwork(item.networkId)
                        }) { Text("删除") }
                    }
                }
            }
        }

        item(key = "zt_tools") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("开机与后台省电自动重连", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("失败 2 分钟重试，在线后每 3 小时核验一次", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        Switch(
                            checked = settings.autoConnectOnBoot,
                            onCheckedChange = { checked ->
                                settings = settings.copy(autoConnectOnBoot = checked)
                                store.save(settings)
                                if (checked) ZeroTierJoinScheduler.schedule(context) else ZeroTierJoinScheduler.cancel(context)
                            },
                        )
                    }

                    Text("路由与连通性探测", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = probeIp,
                            onValueChange = { probeIp = it },
                            label = { Text("目标 ZeroTier IP") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    probeResult = "探测中…"
                                    probeResult = client.checkRouteAndReachability(probeIp)
                                        .getOrElse { it.message ?: "探测失败" }
                                }
                            },
                            enabled = probeIp.isNotBlank() && !busy,
                        ) { Text("测试") }
                    }
                    if (probeResult.isNotBlank()) {
                        Text(probeResult, style = MaterialTheme.typography.bodySmall, color = colors.primary)
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    client.readIdentity().onSuccess { id ->
                                        copyToClipboard(context, "ZeroTier 节点私钥", id)
                                    }.onFailure {
                                        Toast.makeText(context, it.message ?: "读取失败", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("导出身份") }
                        OutlinedButton(
                            onClick = {
                                restoreInput = ""
                                showRestoreDialog = true
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("导入身份") }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var nwid by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("添加 ZeroTier 网络") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nwid,
                        onValueChange = { nwid = it.filter { ch -> ch.isDigit() || ch.lowercaseChar() in 'a'..'f' }.take(16) },
                        label = { Text("16 位 Network ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("备注名称（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!ZeroTierClient.isValidNetworkId(nwid)) {
                            Toast.makeText(context, "请输入 16 位十六进制 Network ID", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        settings = store.upsertNetwork(nwid, name)
                        showAddDialog = false
                        connect(ZeroTierNetworkItem(nwid.lowercase(), name))
                    },
                ) { Text("保存并连接") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("取消") }
            },
        )
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text("导入 ZeroTier 节点身份") },
            text = {
                OutlinedTextField(
                    value = restoreInput,
                    onValueChange = { restoreInput = it },
                    label = { Text("270 字符 identity.secret") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            client.stop()
                            client.installIdentity(restoreInput, true)
                                .onSuccess { nodeId ->
                                    Toast.makeText(context, "已恢复节点 $nodeId", Toast.LENGTH_LONG).show()
                                    showRestoreDialog = false
                                }
                                .onFailure {
                                    Toast.makeText(context, it.message ?: "导入失败", Toast.LENGTH_LONG).show()
                                }
                        }
                    },
                ) { Text("安装身份") }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
internal fun ZeroTierAccountTabScreen(
    onRequestPhonePermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accountStore = remember { AccountStore(context) }
    val settingsStore = remember { ZeroTierSettingsStore(context) }
    val ztClient = remember { ZeroTierClient() }
    val ztAccountClient = remember { ZeroTierAccountClient(ztClient) }

    var state by remember { mutableStateOf(accountStore.snapshot()) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var networkId by rememberSaveable { mutableStateOf("") }

    fun describeError(t: Throwable): String = when (t) {
        is AccountIdsException -> when (t.message) {
            "permission" -> {
                onRequestPhonePermission()
                "缺少读取设备标识权限，请授予电话权限后重试"
            }
            "imei" -> "无法读取设备 IMEI"
            "serial" -> "无法读取设备序列号"
            else -> "读取设备标识失败"
        }
        is AccountApiException -> when (t.code) {
            "invalid_credentials" -> "用户名或密码错误"
            "username_taken" -> "用户名已被占用"
            "device_conflict" -> "该设备已绑定到其他账号"
            "device_limit_reached" -> "账号设备数已达上限（10 台）"
            "reauth_required" -> "本机密钥已变化，请输入账号密码重新绑定"
            else -> "服务器错误：${t.code}"
        }
        else -> t.message ?: "操作失败"
    }

    suspend fun applyAndRestore(cfg: AccountZtConfig) {
        accountStore.saveConfig(cfg)
        settingsStore.upsertNetwork(cfg.networkId, "账户同步", cfg.allowGlobal)
        ztAccountClient.restore(cfg)
        ZeroTierJoinScheduler.schedule(context)
    }

    val colors = MaterialTheme.colorScheme
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "acc_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceContainerHigh, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("ZeroTier 账户自动恢复", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = when {
                        state.bound && state.username.isNotBlank() -> "已登录：${state.username}"
                        state.hasConfig -> "本机已保存加密 ZeroTier 配置"
                        else -> "未绑定账号"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("服务器：${state.serverUrl}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Text(
                    "TLS 指纹：${state.fingerprint.take(16)}…（已固定）",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = colors.onSurfaceVariant,
                )
                if (state.bound || state.deviceCount > 0) {
                    Text("设备数：${state.deviceCount} / ${state.maxDevices}", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                }
                if (state.busy) CircularProgressIndicator(modifier = Modifier.padding(top = 4.dp))
            }
        }

        if (!state.bound) {
            item(key = "acc_unbound") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("自动检测与恢复", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "使用 IMEI + 序列号向服务器加密查询；已注册设备会自动下发节点身份并入网，清数据重刷也无需重填。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    state = state.copy(busy = true, message = "正在向服务器查询…")
                                    val msg = runCatching {
                                        withContext(Dispatchers.IO) {
                                            val ids = AccountDeviceIds.read(context)
                                            val pub = AccountDeviceKey.publicKeyBase64()
                                            val res = AccountApiClient(context, accountStore).lookup(ids, pub)
                                            when (val st = res.optString("status")) {
                                                "registered" -> {
                                                    val cfg = AccountZtConfig.fromApi(res.getJSONObject("zerotier"))
                                                    val devId = res.optString("device_id", "")
                                                    if (devId.isNotBlank()) accountStore.saveDeviceId(devId)
                                                    applyAndRestore(cfg)
                                                    "检测到已注册设备，已自动恢复网络 ${cfg.networkId}"
                                                }
                                                "reauth_required" -> "设备已注册但本机密钥已变，请在下方输入账号密码重新绑定"
                                                "unregistered" -> "该设备尚未注册，请在下方注册新账号或登录已有账号"
                                                else -> "未知状态：$st"
                                            }
                                        }
                                    }.getOrElse { describeError(it) }
                                    state = accountStore.snapshot(msg)
                                }
                            },
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("检测并自动入网") }

                        Spacer(Modifier.height(4.dp))
                        Text("注册 / 登录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("用户名") },
                            singleLine = true,
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("密码") },
                            singleLine = true,
                            enabled = !state.busy,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = networkId,
                            onValueChange = { networkId = it.filter { ch -> ch.isDigit() || ch.lowercaseChar() in 'a'..'f' }.take(16) },
                            label = { Text("ZeroTier Network ID（16 位十六进制）") },
                            singleLine = true,
                            enabled = !state.busy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        state = state.copy(busy = true, message = "正在生成节点身份并注册…")
                                        val msg = runCatching {
                                            withContext(Dispatchers.IO) {
                                                val ids = AccountDeviceIds.read(context)
                                                val pub = AccountDeviceKey.publicKeyBase64()
                                                val cfg = ztAccountClient.generateConfig(networkId)
                                                val res = AccountApiClient(context, accountStore).register(
                                                    username.trim(),
                                                    password,
                                                    ids,
                                                    Build.MODEL.orEmpty().ifBlank { "NEXTAOSP" },
                                                    pub,
                                                    cfg,
                                                )
                                                accountStore.saveSession(
                                                    res.optString("session"),
                                                    username.trim(),
                                                    res.optInt("device_count", 1),
                                                    res.optInt("max_devices", 10),
                                                    res.optString("device_id"),
                                                )
                                                applyAndRestore(cfg)
                                                "注册成功，节点 ${cfg.nodeId} 已入网 ${cfg.networkId}"
                                            }
                                        }.getOrElse { describeError(it) }
                                        state = accountStore.snapshot(msg)
                                    }
                                },
                                enabled = !state.busy && username.isNotBlank() && password.isNotBlank() && networkId.length == 16,
                                modifier = Modifier.weight(1f),
                            ) { Text("注册并添加") }

                            Button(
                                onClick = {
                                    scope.launch {
                                        state = state.copy(busy = true, message = "正在登录…")
                                        val msg = runCatching {
                                            withContext(Dispatchers.IO) {
                                                val ids = AccountDeviceIds.read(context)
                                                val pub = AccountDeviceKey.publicKeyBase64()
                                                val api = AccountApiClient(context, accountStore)
                                                val res = api.login(username.trim(), password, ids, pub)
                                                val sess = res.optString("session")
                                                val count = res.optInt("device_count", 0)
                                                val max = res.optInt("max_devices", 10)
                                                val ztObj = res.optJSONObject("zerotier")
                                                if (ztObj != null) {
                                                    val cfg = AccountZtConfig.fromApi(ztObj)
                                                    accountStore.saveSession(sess, username.trim(), count, max, res.optString("device_id"))
                                                    applyAndRestore(cfg)
                                                    "登录成功，已恢复网络 ${cfg.networkId}"
                                                } else if (ZeroTierClient.isValidNetworkId(networkId)) {
                                                    val cfg = ztAccountClient.generateConfig(networkId)
                                                    val addRes = api.addDevice(
                                                        sess,
                                                        ids,
                                                        Build.MODEL.orEmpty().ifBlank { "NEXTAOSP" },
                                                        pub,
                                                        cfg,
                                                    )
                                                    accountStore.saveSession(
                                                        sess,
                                                        username.trim(),
                                                        addRes.optInt("device_count", count + 1),
                                                        addRes.optInt("max_devices", max),
                                                        addRes.optString("device_id"),
                                                    )
                                                    applyAndRestore(cfg)
                                                    "登录成功并已绑定新设备到 ${cfg.networkId}"
                                                } else {
                                                    accountStore.saveSession(sess, username.trim(), count, max, "")
                                                    "登录成功，但该设备尚未绑定；请填写 16 位 Network ID 后重试"
                                                }
                                            }
                                        }.getOrElse { describeError(it) }
                                        state = accountStore.snapshot(msg)
                                    }
                                },
                                enabled = !state.busy && username.isNotBlank() && password.isNotBlank(),
                                modifier = Modifier.weight(1f),
                            ) { Text("登录并恢复") }
                        }
                    }
                }
            }
        } else {
            item(key = "acc_bound") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("账号已绑定", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("恢复会重新安装保存的节点身份并加入网络。", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val cfg = accountStore.config ?: return@launch
                                        state = state.copy(busy = true, message = "正在恢复节点…")
                                        val msg = runCatching {
                                            applyAndRestore(cfg)
                                            "已恢复并加入网络 ${cfg.networkId}"
                                        }.getOrElse { describeError(it) }
                                        state = accountStore.snapshot(msg)
                                    }
                                },
                                enabled = !state.busy && state.hasConfig,
                                modifier = Modifier.weight(1f),
                            ) { Text("恢复并入网") }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        state = state.copy(busy = true, message = "正在退出…")
                                        withContext(Dispatchers.IO) {
                                            val sess = accountStore.session
                                            if (sess.isNotBlank()) runCatching { AccountApiClient(context, accountStore).logout(sess) }
                                            accountStore.clearSession()
                                        }
                                        state = accountStore.snapshot("已退出账号（本地 ZeroTier 配置保留）")
                                    }
                                },
                                enabled = !state.busy,
                                modifier = Modifier.weight(1f),
                            ) { Text("退出账号") }
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    state = state.copy(busy = true, message = "正在删除服务器设备记录…")
                                    val msg = runCatching {
                                        withContext(Dispatchers.IO) {
                                            val sess = accountStore.session
                                            val devId = accountStore.deviceId
                                            if (sess.isNotBlank() && devId.isNotBlank()) {
                                                AccountApiClient(context, accountStore).deleteDevice(sess, devId)
                                            }
                                            accountStore.clearSessionAndConfig()
                                            "已删除服务器设备记录并清除本地配置"
                                        }
                                    }.getOrElse { describeError(it) }
                                    state = accountStore.snapshot(msg)
                                }
                            },
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("删除本设备") }
                    }
                }
            }
        }

        if (state.message.isNotBlank()) {
            item(key = "acc_msg") {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.message.contains("失败") || state.message.contains("错误") ||
                        state.message.contains("无法") || state.message.contains("缺少")) colors.error else colors.primary,
                )
            }
        }
    }
}
