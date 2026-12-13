/*
 * Copyright (C) 2026 VoltageOS
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.uwuaosp.settingsext.attestation

import android.content.Context
import android.provider.Settings
import org.json.JSONObject

/**
 * VoltageOS-compatible per-app Build spoofing and Photos/Netflix spoof toggle store.
 * Persists to Settings.Secure key "aurora_app_spoof_config" consumed by
 * com.android.internal.util.AuroraAppSpoofHelper in frameworks/base.
 */
object AuroraAppSpoofConfig {
    const val SETTING_KEY = "aurora_app_spoof_config"

    data class DevicePreset(
        val id: String,
        val displayName: String,
        val props: Map<String, String>,
    )

    val PRESETS: List<DevicePreset> = listOf(
        DevicePreset(
            id = "rog8pro",
            displayName = "ROG Phone 8 Pro",
            props = mapOf(
                "BRAND" to "asus",
                "MANUFACTURER" to "asus",
                "MODEL" to "ASUS_AI2401_A",
                "DEVICE" to "AI2401",
                "PRODUCT" to "WW_AI2401",
            ),
        ),
        DevicePreset(
            id = "redmagic9pro",
            displayName = "RedMagic 9 Pro",
            props = mapOf(
                "BRAND" to "nubia",
                "MANUFACTURER" to "nubia",
                "MODEL" to "NX769J",
                "DEVICE" to "NX769J",
                "PRODUCT" to "NX769J",
            ),
        ),
        DevicePreset(
            id = "mi14ultra",
            displayName = "Xiaomi 14 Ultra",
            props = mapOf(
                "BRAND" to "Xiaomi",
                "MANUFACTURER" to "Xiaomi",
                "MODEL" to "24030PN60G",
                "DEVICE" to "aurora",
                "PRODUCT" to "aurora_global",
            ),
        ),
        DevicePreset(
            id = "s24ultra",
            displayName = "Galaxy S24 Ultra",
            props = mapOf(
                "BRAND" to "samsung",
                "MANUFACTURER" to "samsung",
                "MODEL" to "SM-S928B",
                "DEVICE" to "e3q",
                "PRODUCT" to "e3qxxx",
            ),
        ),
    )

    data class Config(
        val enabled: Boolean = false,
        val photosSpoof: Boolean = true,
        val netflixSpoof: Boolean = true,
        val games: Map<String, Map<String, String>> = emptyMap(),
    )

    fun load(context: Context): Config {
        val raw = Settings.Secure.getString(context.contentResolver, SETTING_KEY)
        if (raw.isNullOrBlank()) return Config()
        return runCatching {
            val root = JSONObject(raw)
            val gamesObj = root.optJSONObject("games") ?: root.optJSONObject("apps")
            val games = LinkedHashMap<String, Map<String, String>>()
            if (gamesObj != null) {
                val pkgIter = gamesObj.keys()
                while (pkgIter.hasNext()) {
                    val pkg = pkgIter.next().trim()
                    val entry = gamesObj.optJSONObject(pkg) ?: continue
                    val props = LinkedHashMap<String, String>()
                    val kIter = entry.keys()
                    while (kIter.hasNext()) {
                        val k = kIter.next()
                        val v = entry.optString(k, "").trim()
                        if (v.isNotEmpty()) props[k] = v
                    }
                    if (pkg.isNotEmpty() && props.isNotEmpty()) {
                        games[pkg] = props
                    }
                }
            }
            Config(
                enabled = root.optBoolean("enabled", false),
                photosSpoof = root.optBoolean("photos_spoof", true),
                netflixSpoof = root.optBoolean("netflix_spoof", true),
                games = games,
            )
        }.getOrDefault(Config())
    }

    fun save(context: Context, config: Config) {
        val gamesObj = JSONObject()
        config.games.toSortedMap().forEach { (pkg, props) ->
            val propObj = JSONObject()
            props.forEach { (k, v) -> propObj.put(k, v) }
            gamesObj.put(pkg, propObj)
        }
        val root = JSONObject().apply {
            put("enabled", config.enabled)
            put("photos_spoof", config.photosSpoof)
            put("netflix_spoof", config.netflixSpoof)
            put("games", gamesObj)
        }
        Settings.Secure.putString(context.contentResolver, SETTING_KEY, root.toString())
    }

    fun setPackagePreset(context: Context, packageName: String, preset: DevicePreset?) {
        val current = load(context)
        val updated = LinkedHashMap(current.games)
        if (preset == null) {
            updated.remove(packageName)
        } else {
            updated[packageName] = preset.props
        }
        save(context, current.copy(games = updated))
    }

    fun clearAllPackages(context: Context) {
        val current = load(context)
        save(context, current.copy(games = emptyMap()))
    }
}
