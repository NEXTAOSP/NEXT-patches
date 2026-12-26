// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.model

import org.json.JSONArray
import org.json.JSONObject

data class ZeroTierNetworkItem(
    val networkId: String,
    val name: String = "",
    val allowGlobal: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("network_id", networkId)
        put("name", name)
        put("allow_global", allowGlobal)
    }

    companion object {
        fun fromJson(o: JSONObject): ZeroTierNetworkItem = ZeroTierNetworkItem(
            networkId = o.optString("network_id", "").lowercase(),
            name = o.optString("name", ""),
            allowGlobal = o.optBoolean("allow_global", false),
        )
    }
}

data class ZeroTierSettings(
    val networks: List<ZeroTierNetworkItem> = emptyList(),
    val activeNetworkId: String = "",
    val autoConnectOnBoot: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("active_network_id", activeNetworkId)
        put("auto_connect_on_boot", autoConnectOnBoot)
        put("networks", JSONArray().apply { networks.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(o: JSONObject?): ZeroTierSettings {
            if (o == null) return ZeroTierSettings()
            val arr = o.optJSONArray("networks") ?: JSONArray()
            val list = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let {
                        val item = ZeroTierNetworkItem.fromJson(it)
                        if (item.networkId.length == 16) add(item)
                    }
                }
            }
            return ZeroTierSettings(
                networks = list,
                activeNetworkId = o.optString("active_network_id", list.firstOrNull()?.networkId.orEmpty()),
                autoConnectOnBoot = o.optBoolean("auto_connect_on_boot", true),
            )
        }
    }
}

data class ZeroTierRuntimeStatus(
    val serviceAvailable: Boolean = false,
    val stateCode: Int = 0, // 0=IDLE, 1=CONNECTING, 2=ONLINE, 3=RETRYING, 4=FAILED
    val lastError: Int = 0,
    val nodeIdHex: String = "",
    val activeNetworkId: String = "",
    val interfaceUp: Boolean = false,
    val ipv4Addresses: List<String> = emptyList(),
    val ipv6Addresses: List<String> = emptyList(),
    val macAddress: String = "",
    val mtu: Int = 0,
    val bypassCidrs: List<String> = emptyList(),
    val diagnostic: String = "",
) {
    val isOnline: Boolean get() = stateCode == 2
    val isActive: Boolean get() = stateCode == 1 || stateCode == 2 || stateCode == 3
    val stateLabel: String
        get() = when (stateCode) {
            1 -> "正在连接"
            2 -> "已在线"
            3 -> "重试中"
            4 -> "连接失败 (错误码 $lastError)"
            else -> "未连接"
        }
}
