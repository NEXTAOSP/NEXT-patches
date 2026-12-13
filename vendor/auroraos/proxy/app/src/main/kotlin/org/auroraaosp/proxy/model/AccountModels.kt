// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.model

data class ZeroTierAccountState(
    val serverUrl: String = "",
    val fingerprint: String = "",
    val username: String = "",
    val deviceCount: Int = 0,
    val maxDevices: Int = 10,
    val bound: Boolean = false,
    val hasConfig: Boolean = false,
    val busy: Boolean = false,
    val message: String = "",
)
