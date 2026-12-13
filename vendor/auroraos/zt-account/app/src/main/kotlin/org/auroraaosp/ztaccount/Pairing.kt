// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.ztaccount

data class PairingInfo(val serverUrl: String, val fingerprint: String)

object Pairing {
    const val PREFIX = "AURORA-ZT-ACCOUNT-1"

    fun parse(value: String): PairingInfo? {
        val parts = value.trim().split("|", limit = 3)
        if (parts.size != 3 || parts[0] != PREFIX) return null
        return try {
            PairingInfo(
                serverUrl = Prefs.normalizeServerUrl(parts[1]),
                fingerprint = Prefs.normalizeFingerprint(parts[2]),
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun format(serverUrl: String, fingerprint: String): String {
        return "$PREFIX|${Prefs.normalizeServerUrl(serverUrl)}|${Prefs.normalizeFingerprint(fingerprint)}"
    }
}
