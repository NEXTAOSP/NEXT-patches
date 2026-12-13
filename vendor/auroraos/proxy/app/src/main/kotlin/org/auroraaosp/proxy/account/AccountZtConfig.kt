// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.account

import android.util.Base64
import java.nio.charset.StandardCharsets
import org.json.JSONObject

/** ZeroTier network identity as returned by the account server. */
data class AccountZtConfig(
    val networkId: String,
    val nodeId: String,
    val identity: String,
    val allowGlobal: Boolean,
) {
    fun toApiJson(): JSONObject = JSONObject()
        .put("network_id", networkId)
        .put("node_id", nodeId)
        .put("identity", Base64.encodeToString(identity.toByteArray(StandardCharsets.US_ASCII), Base64.NO_WRAP))
        .put("allow_global", allowGlobal)

    fun toStoredJson(): String = toApiJson().toString()

    companion object {
        private val NETWORK = Regex("^[0-9a-fA-F]{16}$")
        private val NODE = Regex("^[0-9a-fA-F]{1,16}$")

        fun fromApi(value: JSONObject): AccountZtConfig {
            val network = value.optString("network_id").trim().lowercase()
            require(NETWORK.matches(network)) { "invalid network id" }
            val node = value.optString("node_id").trim().lowercase()
            require(node.isEmpty() || NODE.matches(node)) { "invalid node id" }
            val identity = String(
                Base64.decode(value.optString("identity"), Base64.NO_WRAP),
                StandardCharsets.US_ASCII,
            )
            require(identity.length == 270) { "invalid identity" }
            return AccountZtConfig(network, node, identity, value.optBoolean("allow_global", false))
        }

        fun fromStored(text: String): AccountZtConfig = fromApi(JSONObject(text))
    }
}
