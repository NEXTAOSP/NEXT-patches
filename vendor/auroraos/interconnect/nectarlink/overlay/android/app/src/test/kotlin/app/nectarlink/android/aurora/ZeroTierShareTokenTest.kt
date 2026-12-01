// SPDX-License-Identifier: Apache-2.0
package app.nectarlink.android.aurora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeroTierShareTokenTest {
    private val identity =
        "fedcba9876:0:" + "ab".repeat(64) + ":" + "cd".repeat(64)
    private val network = "8056c2e21c000001"

    @Test
    fun roundTripKeepsNetworkAndIdentity() {
        val token = ZeroTierShareToken.encode(network, identity)
        val share = ZeroTierShareToken.decode(token)
        assertEquals(network, share.networkId)
        assertEquals(identity, share.identity)
        assertEquals("fedcba9876", share.nodeId())
        assertTrue(token.startsWith("AURORAZT1:"))
        assertTrue(ZeroTierShareToken.looksLike("  " + token.lowercase() + "\n"))
    }

    @Test
    fun checksumRejectsAFlippedDigit() {
        val token = ZeroTierShareToken.encode(network, identity)
        val broken = token.substring(0, token.length - 1) +
            if (token.last() == '0') '1' else '0'
        try {
            ZeroTierShareToken.decode(broken)
            throw AssertionError("expected checksum mismatch")
        } catch (error: IllegalArgumentException) {
            assertTrue(error.message!!.contains("checksum"))
        }
    }

    @Test
    fun rejectsABareNetworkId() {
        try {
            ZeroTierShareToken.decode(network)
            throw AssertionError("expected parse failure")
        } catch (_: IllegalArgumentException) {
        }
    }
}
