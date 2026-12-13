// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.account

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.auroraaosp.proxy.data.ZeroTierClient

/** Bridges the account server and the proxy app's system ZeroTier client. */
class ZeroTierAccountClient(private val zeroTier: ZeroTierClient) {

    suspend fun generateConfig(networkId: String): AccountZtConfig = withContext(Dispatchers.IO) {
        val clean = networkId.trim().lowercase()
        require(ZeroTierClient.isValidNetworkId(clean)) { "Network ID 必须是 16 位十六进制" }
        zeroTier.stop().getOrThrow()
        zeroTier.start(clean, false, "").getOrThrow()
        val deadline = System.currentTimeMillis() + 45_000
        while (System.currentTimeMillis() < deadline) {
            val status = zeroTier.getStatus(clean)
            if (status.stateCode == 4) error("ZeroTier 连接失败：${status.lastError}")
            if (status.nodeIdHex.isNotBlank()) {
                val identity = zeroTier.readIdentity().getOrNull()
                if (identity != null && identity.length == 270) {
                    return@withContext AccountZtConfig(clean, status.nodeIdHex, identity, false)
                }
            }
            delay(500)
        }
        error("等待 ZeroTier 节点身份超时")
    }

    suspend fun restore(config: AccountZtConfig) = withContext(Dispatchers.IO) {
        zeroTier.stop().getOrThrow()
        val nodeId = zeroTier.installIdentity(config.identity, true).getOrThrow()
        if (config.nodeId.isNotBlank() && nodeId != config.nodeId) {
            error("节点身份不匹配")
        }
        zeroTier.start(config.networkId, config.allowGlobal, nodeId).getOrThrow()
    }
}
