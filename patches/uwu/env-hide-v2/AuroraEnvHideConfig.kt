/*
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.uwuaosp.settingsext.attestation

import android.content.Context
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

/**
 * Unified Secure Settings store for Aurora Environment Hide v2.
 * Supports Whitelist (default, zero-touch for games like Honor of Kings) and Blacklist modes,
 * plus per-capability bitmask toggles including optional mounts/statfs hiding (OFF by default).
 */
object AuroraEnvHideConfig {
    const val SETTING_KEY = "aurora_env_hide_config"

    const val MODE_WHITELIST = "whitelist"
    const val MODE_BLACKLIST = "blacklist"

    const val BIT_CMDLINE = 1 shl 0
    const val BIT_SELINUX_VINTF = 1 shl 1
    const val BIT_RRO_MAPS = 1 shl 2
    const val BIT_FACCESSAT_ENOENT = 1 shl 3
    const val BIT_PROPS = 1 shl 4
    const val BIT_MOUNTS_STATFS = 1 shl 5

    const val DEFAULT_MASK =
        BIT_CMDLINE or BIT_SELINUX_VINTF or BIT_RRO_MAPS or BIT_FACCESSAT_ENOENT or BIT_PROPS

    // Common high-risk anti-cheat games suggested for exclusion when switching to Blacklist mode.
    val DEFAULT_GAME_EXCLUSIONS = setOf(
        "com.tencent.tmgp.sgame",
        "com.tencent.tmgp.pubgmhd",
        "com.miHoYo.Yuanshen",
        "com.tencent.lolm",
    )

    data class Config(
        val enabled: Boolean = false,
        val mode: String = MODE_WHITELIST,
        val mask: Int = DEFAULT_MASK,
        val packages: Set<String> = emptySet(),
    ) {
        fun hasFlag(bit: Int): Boolean = (mask and bit) != 0
        fun withFlag(bit: Int, on: Boolean): Config =
            copy(mask = if (on) (mask or bit) else (mask and bit.inv()))
    }

    fun load(context: Context): Config {
        val raw = Settings.Secure.getString(context.contentResolver, SETTING_KEY)
        if (raw.isNullOrBlank()) return Config()
        return runCatching {
            val root = JSONObject(raw)
            val mode = when (root.optString("mode", MODE_WHITELIST)) {
                MODE_BLACKLIST -> MODE_BLACKLIST
                else -> MODE_WHITELIST
            }
            val arr = root.optJSONArray("packages")
            val pkgs = LinkedHashSet<String>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val pkg = arr.optString(i).trim()
                    if (pkg.isNotEmpty()) pkgs.add(pkg)
                }
            }
            Config(
                enabled = root.optBoolean("enabled", false),
                mode = mode,
                mask = root.optInt("mask", DEFAULT_MASK),
                packages = pkgs,
            )
        }.getOrDefault(Config())
    }

    fun save(context: Context, config: Config) {
        val root = JSONObject().apply {
            put("enabled", config.enabled)
            put("mode", config.mode)
            put("mask", config.mask)
            put("packages", JSONArray(config.packages.sorted()))
        }
        Settings.Secure.putString(context.contentResolver, SETTING_KEY, root.toString())
    }

    fun getPackages(context: Context): List<String> = load(context).packages.sorted()

    fun setPackages(context: Context, packages: Collection<String>) {
        val current = load(context)
        save(context, current.copy(packages = packages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()))
    }
}
