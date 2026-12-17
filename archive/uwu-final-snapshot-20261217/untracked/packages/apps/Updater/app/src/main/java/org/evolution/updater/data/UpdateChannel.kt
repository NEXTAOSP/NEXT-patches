/*
 * SPDX-FileCopyrightText: 2026 AuroraAOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.evolution.updater.data

import org.evolution.updater.deviceinfo.DeviceInfoUtils

enum class UpdateChannel(val storageValue: String) {
    STABLE("stable"),
    DEV("dev");

    companion object {
        val default: UpdateChannel
            get() = fromStorageValue(DeviceInfoUtils.defaultUpdateChannel)

        fun fromStorageValue(value: String?): UpdateChannel =
            entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) }
                ?: if (DeviceInfoUtils.defaultUpdateChannel == DEV.storageValue) DEV else STABLE
    }
}
