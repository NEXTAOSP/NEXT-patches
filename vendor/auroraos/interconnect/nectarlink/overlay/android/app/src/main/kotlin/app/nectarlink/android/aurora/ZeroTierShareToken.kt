// SPDX-License-Identifier: Apache-2.0
package app.nectarlink.android.aurora

import java.util.zip.CRC32
import java.util.Locale

/**
 * Offline ZeroTier node share. The string is the already-authorized node
 * identity plus network ID. Anyone who has it can join that network without
 * asking the controller again. It is not a passphrase and is not stored in
 * persist HAL.
 *
 * Format: `AURORAZT1:<16-hex-nwid>:<270-char-identity>:<8-hex-crc32>`
 */
object ZeroTierShareToken {
    const val PREFIX = "AURORAZT1"
    private val identityPattern =
        Regex("^[0-9a-f]{10}:0:[0-9a-f]{128}:[0-9a-f]{128}$")
    private val networkPattern = Regex("^[0-9a-f]{16}$")
    private val tokenPattern = Regex(
        "^$PREFIX:([0-9a-f]{16}):([0-9a-f]{10}:0:[0-9a-f]{128}:[0-9a-f]{128}):([0-9a-f]{8})$",
        RegexOption.IGNORE_CASE,
    )

    data class Share(val networkId: String, val identity: String) {
        fun nodeId(): String = identity.substring(0, 10)
    }

    fun encode(networkId: String, identity: String): String {
        val share = parseParts(networkId, identity)
        return "$PREFIX:${share.networkId}:${share.identity}:${checksum(share)}"
    }

    fun decode(text: String): Share {
        val match = tokenPattern.matchEntire(text.trim())
            ?: throw IllegalArgumentException("not an Aurora ZeroTier share")
        val share = parseParts(match.groupValues[1], match.groupValues[2])
        val crc = match.groupValues[3].lowercase(Locale.ROOT)
        if (crc != checksum(share)) {
            throw IllegalArgumentException("share checksum mismatch")
        }
        return share
    }

    fun looksLike(text: String): Boolean =
        text.trim().startsWith("$PREFIX:", ignoreCase = true)

    private fun parseParts(networkId: String, identity: String): Share {
        val network = networkId.trim().lowercase(Locale.ROOT)
        val secret = identity.trim().lowercase(Locale.ROOT)
        require(networkPattern.matches(network) && network != "0000000000000000") {
            "network ID must be 16 hex digits"
        }
        require(identityPattern.matches(secret)) { "ZeroTier identity is invalid" }
        return Share(network, secret)
    }

    internal fun checksum(share: Share): String {
        val crc = CRC32()
        crc.update("${share.networkId}:${share.identity}".toByteArray(Charsets.US_ASCII))
        return "%08x".format(crc.value)
    }
}
