// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.account

import android.content.Context
import org.auroraaosp.proxy.model.ZeroTierAccountState

/** Account secrets are wrapped by Android Keystore before entering SharedPreferences. */
class AccountStore(context: Context) {
    private val appContext = context.applicationContext
    private val sp = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    val serverUrl: String
        get() = sp.getString(KEY_SERVER, "").orEmpty().ifBlank { DEFAULT_SERVER_URL }

    val fingerprint: String
        get() = sp.getString(KEY_FINGERPRINT, "").orEmpty().ifBlank { DEFAULT_FINGERPRINT }

    val session: String
        get() {
            val encrypted = sp.getString(KEY_SESSION, null) ?: return ""
            return AccountSecretStore.decrypt(appContext, encrypted)
        }

    val username: String
        get() = sp.getString(KEY_USERNAME, "").orEmpty()

    val deviceCount: Int
        get() = sp.getInt(KEY_DEVICE_COUNT, 0)

    val maxDevices: Int
        get() = sp.getInt(KEY_MAX_DEVICES, 10)

    val deviceId: String
        get() = sp.getString(KEY_DEVICE_ID, "").orEmpty()

    val config: AccountZtConfig?
        get() {
            val encrypted = sp.getString(KEY_CONFIG, null) ?: return null
            val json = AccountSecretStore.decrypt(appContext, encrypted)
            if (json.isBlank()) return null
            return runCatching { AccountZtConfig.fromStored(json) }.getOrNull()
        }

    fun snapshot(message: String = ""): ZeroTierAccountState = ZeroTierAccountState(
        serverUrl = serverUrl,
        fingerprint = fingerprint,
        username = username,
        deviceCount = deviceCount,
        maxDevices = maxDevices,
        bound = session.isNotBlank(),
        hasConfig = config != null,
        message = message,
    )

    fun saveSession(token: String, username: String, count: Int, max: Int, deviceId: String) {
        val editor = sp.edit()
            .putString(KEY_USERNAME, username)
            .putInt(KEY_DEVICE_COUNT, count)
            .putInt(KEY_MAX_DEVICES, max)
            .putString(KEY_DEVICE_ID, deviceId)
        if (token.isNotBlank()) {
            val encrypted = AccountSecretStore.encrypt(appContext, token)
                ?: throw IllegalStateException("cannot store session")
            editor.putString(KEY_SESSION, encrypted)
        }
        editor.apply()
    }

    fun saveConfig(config: AccountZtConfig) {
        val encrypted = AccountSecretStore.encrypt(appContext, config.toStoredJson())
            ?: throw IllegalStateException("cannot store configuration")
        sp.edit().putString(KEY_CONFIG, encrypted).apply()
    }

    fun saveDeviceId(deviceId: String) {
        sp.edit().putString(KEY_DEVICE_ID, deviceId).apply()
    }

    fun clearSession() {
        sp.edit()
            .remove(KEY_SESSION)
            .remove(KEY_USERNAME)
            .remove(KEY_DEVICE_COUNT)
            .remove(KEY_MAX_DEVICES)
            .remove(KEY_DEVICE_ID)
            .apply()
    }

    fun clearConfig() {
        sp.edit().remove(KEY_CONFIG).apply()
    }

    fun clearSessionAndConfig() {
        sp.edit()
            .remove(KEY_SESSION)
            .remove(KEY_USERNAME)
            .remove(KEY_DEVICE_COUNT)
            .remove(KEY_MAX_DEVICES)
            .remove(KEY_DEVICE_ID)
            .remove(KEY_CONFIG)
            .apply()
    }

    fun fingerprintBytes(): ByteArray? {
        val normalized = fingerprint.replace(":", "").trim().lowercase()
        if (!normalized.matches(Regex("[0-9a-f]{64}"))) return null
        return ByteArray(32) { index ->
            normalized.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    companion object {
        const val DEFAULT_SERVER_URL = "https://103.11.76.29/aurorazt"
        const val DEFAULT_FINGERPRINT =
            "343491e1639c781b9fcc047fd3c673f7c6ca359c44ffb59f63afd210bebbb432"

        private const val FILE = "aurora_proxy_account"
        private const val KEY_SERVER = "server_url"
        private const val KEY_FINGERPRINT = "fingerprint"
        private const val KEY_SESSION = "session"
        private const val KEY_CONFIG = "zt_config"
        private const val KEY_USERNAME = "username"
        private const val KEY_DEVICE_COUNT = "device_count"
        private const val KEY_MAX_DEVICES = "max_devices"
        private const val KEY_DEVICE_ID = "device_id"
    }
}
