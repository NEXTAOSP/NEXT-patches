// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface

data class ZeroTierSubnet(val network: InetAddress, val prefixLength: Int)

data class ZeroTierStatus(
    val present: Boolean = false,
    val up: Boolean = false,
    val ipv4: List<String> = emptyList(),
    val ipv6: List<String> = emptyList(),
    val subnets: List<ZeroTierSubnet> = emptyList(),
    val target: InetAddress? = null,
    val diagnostic: String = "",
) {
    fun hasRoutableAddress(): Boolean = ipv4.isNotEmpty() || ipv6.isNotEmpty()

    fun containsTarget(): Boolean {
        val address = target ?: return false
        return subnets.any { subnet ->
            if (subnet.network.address.size != address.address.size) {
                false
            } else {
                matchesPrefix(address.address, subnet.network.address, subnet.prefixLength)
            }
        }
    }

    fun addressSummary(): String {
        val values = ipv4 + ipv6
        return if (values.isEmpty()) "" else values.joinToString(", ")
    }

    fun usable(): Boolean = present && up && hasRoutableAddress() && containsTarget()

    companion object {
        fun matchesPrefix(address: ByteArray, network: ByteArray, prefixLength: Int): Boolean {
            if (address.size != network.size) return false
            val fullBytes = prefixLength / 8
            val remainder = prefixLength % 8
            for (index in 0 until fullBytes) {
                if (address[index] != network[index]) return false
            }
            if (remainder == 0 || fullBytes >= address.size) return true
            val mask = (0xFF shl (8 - remainder)) and 0xFF
            return (address[fullBytes].toInt() and mask) == (network[fullBytes].toInt() and mask)
        }
    }
}

/** Reads the system daemon's TAP interface; it never creates a VPN. */
object ZeroTierNetwork {
    const val INTERFACE = "aurorazt0"
    private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val IPV6 = Regex("^[0-9a-fA-F:]+$")

    fun parseNumericAddress(raw: String): InetAddress? {
        var value = raw.trim()
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length - 1)
        }
        value = value.substringBefore('%')
        if (!IPV4.matches(value) && !(value.contains(':') && IPV6.matches(value))) return null
        return runCatching { InetAddress.getByName(value) }.getOrNull()
    }

    fun inspect(host: String): ZeroTierStatus {
        val target = parseNumericAddress(host)
        val nic = try {
            NetworkInterface.getByName(INTERFACE)
        } catch (error: Exception) {
            return ZeroTierStatus(target = target, diagnostic = error.message ?: "interface lookup failed")
        } ?: return ZeroTierStatus(target = target, diagnostic = "missing")

        val ipv4 = mutableListOf<String>()
        val ipv6 = mutableListOf<String>()
        val subnets = mutableListOf<ZeroTierSubnet>()
        try {
            for (interfaceAddress in nic.interfaceAddresses) {
                val address = interfaceAddress.address ?: continue
                if (address.isLoopbackAddress || address.isLinkLocalAddress || address.isAnyLocalAddress) {
                    continue
                }
                val prefix = interfaceAddress.networkPrefixLength.toInt()
                val hostAddress = address.hostAddress?.substringBefore('%') ?: continue
                when (address) {
                    is Inet4Address -> {
                        ipv4 += "$hostAddress/$prefix"
                        subnets += ZeroTierSubnet(address, prefix)
                    }
                    is Inet6Address -> {
                        ipv6 += "$hostAddress/$prefix"
                        subnets += ZeroTierSubnet(address, prefix)
                    }
                }
            }
            val up = nic.isUp
            return ZeroTierStatus(
                present = true,
                up = up,
                ipv4 = ipv4,
                ipv6 = ipv6,
                subnets = subnets,
                target = target,
                diagnostic = if (!up) "down" else if (ipv4.isEmpty() && ipv6.isEmpty()) "no_address" else "",
            )
        } catch (error: Exception) {
            return ZeroTierStatus(
                present = true,
                target = target,
                diagnostic = error.message ?: "interface inspection failed",
            )
        }
    }
}
