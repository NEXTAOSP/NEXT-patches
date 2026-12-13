// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/**
 * Account UI in the proxy app's Material3/Prism style. The server URL and TLS
 * fingerprint are preconfigured for the direct VPS deployment.
 */
@Composable
internal fun ZeroTierAccountPanel(
    state: ProxyUiState,
    onDetect: () -> Unit,
    onRegister: (String, String, String) -> Unit,
    onLogin: (String, String, String) -> Unit,
    onRestore: () -> Unit,
    onLogout: () -> Unit,
    onDeleteDevice: () -> Unit,
) {
    val account = state.account
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var networkId by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceContainerHigh, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "ZeroTier 账户",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = when {
                    account.bound && account.username.isNotBlank() -> "已登录 ${account.username}"
                    account.hasConfig -> "本机已保存网络配置"
                    else -> "未绑定账号"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
            )
            Text(
                text = "服务器 ${account.serverUrl}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            Text(
                text = "TLS 指纹 ${account.fingerprint.take(16)}…（已固定）",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = colors.onSurfaceVariant,
            )
            if (account.bound || account.deviceCount > 0) {
                Text(
                    text = "设备 ${account.deviceCount} / ${account.maxDevices}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
            }
            if (account.busy) {
                CircularProgressIndicator(modifier = Modifier.padding(top = 4.dp))
            }
        }

        if (!account.bound) {
            Card(
                colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "检测设备并恢复",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "先用 IMEI + 序列号查询服务器；已注册设备会直接恢复网络，未注册则创建账号或登录已有账号。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Button(
                        onClick = onDetect,
                        enabled = !account.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("检测并自动入网") }

                    Text(
                        "注册 / 登录",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("用户名") },
                        singleLine = true,
                        enabled = !account.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("密码") },
                        singleLine = true,
                        enabled = !account.busy,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = networkId,
                        onValueChange = { networkId = it.filter { ch -> ch.isDigit() || ch.lowercaseChar() in 'a'..'f' }.take(16) },
                        label = { Text("ZeroTier Network ID（16 位十六进制）") },
                        singleLine = true,
                        enabled = !account.busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onRegister(username.trim(), password, networkId) },
                            enabled = !account.busy,
                            modifier = Modifier.weight(1f),
                        ) { Text("注册并添加") }
                        Button(
                            onClick = { onLogin(username.trim(), password, networkId) },
                            enabled = !account.busy,
                            modifier = Modifier.weight(1f),
                        ) { Text("登录并恢复") }
                    }
                }
            }
        } else {
            Card(
                colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "账号已绑定",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "恢复会重新安装服务器保存的节点身份并加入网络；设备上限 10 台。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onRestore,
                            enabled = !account.busy && account.hasConfig,
                            modifier = Modifier.weight(1f),
                        ) { Text("恢复并入网") }
                        OutlinedButton(
                            onClick = onLogout,
                            enabled = !account.busy,
                            modifier = Modifier.weight(1f),
                        ) { Text("退出账号") }
                    }
                    OutlinedButton(
                        onClick = onDeleteDevice,
                        enabled = !account.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("删除本设备") }
                }
            }
        }

        if (account.message.isNotBlank()) {
            Text(
                text = account.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (account.message.contains("失败") || account.message.contains("需要") ||
                    account.message.contains("错误") || account.message.contains("无法") ||
                    account.message.contains("已注册")) colors.error else colors.onSurfaceVariant,
            )
        }
    }
}
