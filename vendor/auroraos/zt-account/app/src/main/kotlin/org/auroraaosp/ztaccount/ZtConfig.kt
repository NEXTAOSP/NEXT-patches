// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.ztaccount

import android.util.Base64
import org.json.JSONObject

data class ZtConfig(
    val networkId: Long,
    val nodeId: Long,
    val identity: ByteArray,
    val allowGlobal: Boolean,
) {
    fun networkHex(): String =
        java.lang.Long.toUnsignedString(networkId, 16).padStart(16, '0')

    fun nodeHex(): String =
        java.lang.Long.toUnsignedString(nodeId, 16).padStart(10, '0')

    fun toJson(): JSONObject = JSONObject()
        .put("network_id", networkHex())
        .put("node_id", nodeHex())
        .put("identity", Base64.encodeToString(identity, Base64.NO_WRAP))
        .put("allow_global", allowGlobal)

    fun toStoredJson(): String = toJson().toString()

    companion object {
        fun fromApi(obj: JSONObject): ZtConfig {
            val network = parseNetworkId(obj.optString("network_id"))
                ?: throw IllegalArgumentException("invalid network id")
            val node = parseNodeId(obj.optString("node_id"))
            val identity = Base64.decode(obj.optString("identity"), Base64.NO_WRAP)
            if (identity.size != 270) throw IllegalArgumentException("invalid identity")
            return ZtConfig(network, node, identity, obj.optBoolean("allow_global", false))
        }

        fun fromStored(text: String): ZtConfig = fromApi(JSONObject(text))

        fun parseNetworkId(value: String): Long? {
            if (!value.matches(Regex("[0-9a-fA-F]{16}"))) return null
            return try {
                java.lang.Long.parseUnsignedLong(value, 16)
            } catch (_: NumberFormatException) {
                null
            }
        }

        fun parseNodeId(value: String): Long {
            if (value.isBlank() || !value.matches(Regex("[0-9a-fA-F]{1,16}"))) return 0L
            return try {
                java.lang.Long.parseUnsignedLong(value, 16)
            } catch (_: NumberFormatException) {
                0L
            }
        }
    }
}
