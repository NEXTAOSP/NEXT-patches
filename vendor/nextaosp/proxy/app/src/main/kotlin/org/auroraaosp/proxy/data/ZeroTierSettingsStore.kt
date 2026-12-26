// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.data

import android.content.Context
import org.auroraaosp.proxy.model.ZeroTierNetworkItem
import org.auroraaosp.proxy.model.ZeroTierSettings
import org.json.JSONObject

class ZeroTierSettingsStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ZeroTierSettings {
        val raw = sp.getString(KEY_SETTINGS, null) ?: return ZeroTierSettings()
        return runCatching { ZeroTierSettings.fromJson(JSONObject(raw)) }
            .getOrDefault(ZeroTierSettings())
    }

    fun save(settings: ZeroTierSettings) {
        sp.edit().putString(KEY_SETTINGS, settings.toJson().toString()).apply()
    }

    fun upsertNetwork(networkId: String, name: String = "", allowGlobal: Boolean = false): ZeroTierSettings {
        val clean = networkId.trim().lowercase()
        val cur = load()
        val updated = cur.networks.filterNot { it.networkId == clean } +
            ZeroTierNetworkItem(clean, name.trim(), allowGlobal)
        val next = cur.copy(networks = updated, activeNetworkId = clean)
        save(next)
        return next
    }

    fun removeNetwork(networkId: String): ZeroTierSettings {
        val cur = load()
        val updated = cur.networks.filterNot { it.networkId == networkId }
        val active = if (cur.activeNetworkId == networkId) updated.firstOrNull()?.networkId.orEmpty() else cur.activeNetworkId
        val next = cur.copy(networks = updated, activeNetworkId = active)
        save(next)
        return next
    }

    companion object {
        private const val PREFS_NAME = "aurora_zerotier_settings"
        private const val KEY_SETTINGS = "settings_json"
    }
}
