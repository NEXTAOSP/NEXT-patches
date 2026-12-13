// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.ztaccount

import android.content.Context
import android.os.Build
import java.net.URI

/** Local state. Secrets are wrapped by [SecretStore] before touching SharedPreferences. */
class Prefs(context: Context) {
    private val appContext = context.applicationContext
    private val sp = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var serverUrl: String
        get() = sp.getString(KEY_SERVER, "").orEmpty().ifBlank { DEFAULT_SERVER_URL }
        set(value) {
            sp.edit().putString(KEY_SERVER, normalizeServerUrl(value)).apply()
        }

    var fingerprint: String
        get() = sp.getString(KEY_FINGERPRINT, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_FINGERPRINT, normalizeFingerprint(value)).apply()
        }

    var deviceName: String
        get() = sp.getString(KEY_DEVICE_NAME, "").orEmpty().ifBlank { Build.MODEL.orEmpty() }
        set(value) {
            sp.edit().putString(KEY_DEVICE_NAME, value.trim().take(48)).apply()
        }

    var autoJoin: Boolean
        get() = sp.getBoolean(KEY_AUTO_JOIN, true)
        set(value) {
            sp.edit().putBoolean(KEY_AUTO_JOIN, value).apply()
        }

    var lastStatus: String
        get() = sp.getString(KEY_LAST_STATUS, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_LAST_STATUS, value.take(200)).apply()
        }

    val hasPairing: Boolean
        get() = serverUrl.isNotBlank()

    val session: String
        get() {
            val encrypted = sp.getString(KEY_SESSION, null) ?: return ""
            return SecretStore.decrypt(appContext, encrypted)
        }

    val accountName: String
        get() = sp.getString(KEY_ACCOUNT, "").orEmpty()

    val deviceCount: Int
        get() = sp.getInt(KEY_DEVICE_COUNT, 0)

    val maxDevices: Int
        get() = sp.getInt(KEY_MAX_DEVICES, 10)

    val deviceId: String
        get() = sp.getString(KEY_DEVICE_ID, "").orEmpty()

    val config: ZtConfig?
        get() {
            val encrypted = sp.getString(KEY_CONFIG, null) ?: return null
            val json = SecretStore.decrypt(appContext, encrypted)
            if (json.isBlank()) return null
            return runCatching { ZtConfig.fromStored(json) }.getOrNull()
        }

    fun savePairing(serverUrl: String, fingerprint: String, deviceName: String) {
        val normalizedServer = normalizeServerUrl(serverUrl)
        sp.edit()
            .putString(KEY_SERVER, normalizedServer)
            .putString(KEY_FINGERPRINT, normalizeFingerprint(fingerprint))
            .putString(KEY_DEVICE_NAME, deviceName.trim().take(48).ifBlank { Build.MODEL.orEmpty() })
            .apply()
    }

    fun saveSession(token: String, username: String, count: Int, max: Int, deviceId: String) {
        val editor = sp.edit()
            .putString(KEY_ACCOUNT, username)
            .putInt(KEY_DEVICE_COUNT, count)
            .putInt(KEY_MAX_DEVICES, max)
            .putString(KEY_DEVICE_ID, deviceId)
        if (token.isNotBlank()) {
            val encrypted = SecretStore.encrypt(appContext, token)
                ?: throw IllegalStateException("cannot store session")
            editor.putString(KEY_SESSION, encrypted)
        }
        editor.apply()
    }

    fun saveConfig(config: ZtConfig) {
        val encrypted = SecretStore.encrypt(appContext, config.toStoredJson())
            ?: throw IllegalStateException("cannot store configuration")
        sp.edit().putString(KEY_CONFIG, encrypted).apply()
    }

    fun saveDeviceId(deviceId: String) {
        sp.edit().putString(KEY_DEVICE_ID, deviceId).apply()
    }

    fun clearSession() {
        sp.edit()
            .remove(KEY_SESSION)
            .remove(KEY_ACCOUNT)
            .remove(KEY_DEVICE_COUNT)
            .remove(KEY_MAX_DEVICES)
            .remove(KEY_DEVICE_ID)
            .apply()
    }

    fun clearConfig() {
        sp.edit().remove(KEY_CONFIG).apply()
    }

    fun clearAccountAndConfig() {
        sp.edit()
            .remove(KEY_SESSION)
            .remove(KEY_ACCOUNT)
            .remove(KEY_DEVICE_COUNT)
            .remove(KEY_MAX_DEVICES)
            .remove(KEY_DEVICE_ID)
            .remove(KEY_CONFIG)
            .apply()
    }

    fun fingerprintBytes(): ByteArray? {
        val normalized = normalizeFingerprint(fingerprint)
        if (normalized.isEmpty()) return null
        return ByteArray(normalized.length / 2) { index ->
            normalized.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    companion object {
        const val DEFAULT_SERVER_URL = "https://rong.yill.fyi/aurorazt"

        private const val FILE = "aurora_zt_account"
        private const val KEY_SERVER = "server_url"
        private const val KEY_FINGERPRINT = "tls_fingerprint"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_AUTO_JOIN = "auto_join"
        private const val KEY_SESSION = "session"
        private const val KEY_CONFIG = "zt_config"
        private const val KEY_ACCOUNT = "account"
        private const val KEY_DEVICE_COUNT = "device_count"
        private const val KEY_MAX_DEVICES = "max_devices"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_LAST_STATUS = "last_status"

        fun normalizeServerUrl(value: String): String {
            val uri = try {
                URI(value.trim())
            } catch (failure: Exception) {
                throw IllegalArgumentException("invalid server URL", failure)
            }
            require(uri.scheme.equals("https", ignoreCase = true)) { "HTTPS is required" }
            val host = uri.host
            require(!host.isNullOrBlank()) { "host is required" }
            require(uri.userInfo == null && uri.query == null && uri.fragment == null) {
                "unsupported server URL"
            }
            val path = uri.path.orEmpty().trimEnd('/')
            require(path.isEmpty() || path == "/" || path.matches(Regex("/[A-Za-z0-9._~/-]+"))) {
                "invalid server path"
            }
            require(!path.split('/').any { it == ".." || it == "." }) { "invalid server path" }
            val port = if (uri.port == -1) 443 else uri.port
            require(port in 1..65535) { "invalid port" }
            val bareHost = host.removePrefix("[").removeSuffix("]")
            val renderedHost = if (bareHost.contains(":")) "[$bareHost]" else bareHost
            val renderedPath = path.trimEnd('/')
            return buildString {
                append("https://")
                append(renderedHost)
                if (port != 443) append(":$port")
                append(renderedPath)
            }
        }

        fun normalizeFingerprint(value: String): String {
            val cleaned = value.replace(":", "").replace(" ", "").trim().lowercase()
            if (cleaned.isEmpty()) return ""
            require(cleaned.matches(Regex("[0-9a-f]{64}"))) { "invalid fingerprint" }
            return cleaned
        }
    }
}
