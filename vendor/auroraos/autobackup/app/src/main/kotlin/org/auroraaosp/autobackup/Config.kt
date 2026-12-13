// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup

import android.content.Context
import android.os.Build
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

data class BackupDirectory(val uri: String, val label: String)

data class BackupConfig(
    val host: String = "",
    val port: Int = 8787,
    val token: String = "",
    val tls: Boolean = false,
    val fingerprint: String = "",
    val deviceName: String = Build.MODEL.orEmpty(),
    val directories: List<BackupDirectory> = emptyList(),
    val intervalHours: Int = 24,
    val requireZeroTier: Boolean = true,
) {
    fun normalizedHostOrNull(): String? {
        var value = host.trim()
        value = value.removePrefix("http://").removePrefix("https://")
        if (value.contains('/') || value.contains('?') || value.contains('#')) return null
        if (value.startsWith("[") != value.endsWith("]")) return null
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length - 1)
        }
        if (value.isBlank() || value.any { it.isWhitespace() } || value.contains(']')) return null
        if (value.count { it == ':' } == 1 && !value.contains("::")) return null
        return value
    }

    fun urlHostOrNull(): String? {
        val value = normalizedHostOrNull() ?: return null
        return if (value.contains(':')) "[$value]" else value
    }

    fun baseUrlOrNull(): String? {
        val host = urlHostOrNull() ?: return null
        if (port !in 1..65535) return null
        val scheme = if (tls) "https" else "http"
        return "$scheme://$host:$port"
    }

    fun normalizedFingerprintOrNull(): String? {
        val value = fingerprint.trim().replace(":", "").replace(" ", "").lowercase()
        if (value.isEmpty()) return null
        return if (value.length == 64 && value.all { it in "0123456789abcdef" }) value else null
    }

    fun isConfigured(): Boolean =
        normalizedHostOrNull() != null && token.isNotBlank() && directories.isNotEmpty()

    fun isRunnable(): Boolean =
        isConfigured() && port in 1..65535 && deviceName.isNotBlank() &&
            (!tls || fingerprint.isBlank() || normalizedFingerprintOrNull() != null)

    fun tokenProblem(): String? {
        if (tls && fingerprint.isNotBlank() && normalizedFingerprintOrNull() == null) {
            return "fingerprint"
        }
        return null
    }

    companion object {
        val intervalOptions = listOf(1, 6, 12, 24, 72)

        fun parseHost(raw: String): String? {
            var value = raw.trim()
            value = value.removePrefix("http://").removePrefix("https://")
            if (value.startsWith("[") != value.endsWith("]")) return null
            if (value.startsWith("[") && value.endsWith("]")) {
                value = value.substring(1, value.length - 1)
            }
            if (value.isEmpty() || value.any { it.isWhitespace() } || value.contains(']')) return null
            if (value.contains('/') || value.contains('?') || value.contains('#')) return null
            if (value.count { it == ':' } == 1 && !value.contains("::")) return null
            return value
        }
    }
}

object ConfigStore {
    private const val PREFS = "aurora_backup"
    private const val KEY_CONFIG = "config"
    private const val KEY_TOKEN_CIPHER = "token_cipher"
    private const val VERSION = 1

    fun load(context: Context): BackupConfig {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CONFIG, null) ?: return BackupConfig()
        val token = SecretStore.decrypt(context, prefs.getString(KEY_TOKEN_CIPHER, "").orEmpty())
        return try {
            val json = JSONObject(raw)
            val directories = mutableListOf<BackupDirectory>()
            val array = json.optJSONArray("directories") ?: JSONArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val uri = item.optString("uri")
                if (uri.isBlank()) continue
                directories += BackupDirectory(uri, item.optString("label", uri))
            }
            BackupConfig(
                host = json.optString("host"),
                port = json.optInt("port", 8787),
                token = token,
                tls = json.optBoolean("tls", false),
                fingerprint = json.optString("fingerprint"),
                deviceName = json.optString("device", Build.MODEL.orEmpty()),
                directories = directories,
                intervalHours = json.optInt("interval_hours", 24),
                requireZeroTier = json.optBoolean("require_zerotier", true),
            )
        } catch (_: Exception) {
            BackupConfig()
        }
    }

    @Throws(IOException::class)
    fun save(context: Context, config: BackupConfig) {
        val host = config.normalizedHostOrNull() ?: throw IOException("invalid host")
        val cipher = SecretStore.encrypt(context, config.token)
            ?: throw IOException("cannot encrypt the access token")
        val json = JSONObject()
            .put("version", VERSION)
            .put("host", host)
            .put("port", config.port)
            .put("tls", config.tls)
            .put("fingerprint", config.fingerprint.trim())
            .put("device", config.deviceName.trim())
            .put("interval_hours", config.intervalHours)
            .put("require_zerotier", config.requireZeroTier)
            .put("directories", JSONArray().apply {
                config.directories.forEach { directory ->
                    put(JSONObject().put("uri", directory.uri).put("label", directory.label))
                }
            })
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.edit()
            .putString(KEY_CONFIG, json.toString())
            .putString(KEY_TOKEN_CIPHER, cipher)
            .commit()
        if (!saved) throw IOException("SharedPreferences commit failed")
    }
}
