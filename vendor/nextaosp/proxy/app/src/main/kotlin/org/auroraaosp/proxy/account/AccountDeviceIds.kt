// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.account

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.TelephonyManager

class AccountIdsException(message: String) : Exception(message)

/** Reads IMEI and serial. Values never leave the process except inside the encrypted envelope. */
object AccountDeviceIds {
    data class Ids(
        val imei: String,
        val serial: String,
        val imeiMasked: String,
        val serialMasked: String,
    )

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_PRIVILEGED_PHONE_STATE) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    fun read(context: Context): Ids {
        if (!hasPermission(context)) throw AccountIdsException("permission")
        val telephony = context.getSystemService(TelephonyManager::class.java)
            ?: throw AccountIdsException("imei")

        val imei = runCatching { telephony.imei }.getOrNull()
            ?: runCatching { telephony.deviceId }.getOrNull()
            ?: throw AccountIdsException("imei")
        val normalizedImei = imei.trim()
        if (!normalizedImei.matches(Regex("[0-9]{14,17}"))) {
            throw AccountIdsException("imei")
        }

        val serial = sequenceOf(
            runCatching { Build.getSerial() }.getOrNull(),
            systemProperty("ro.serialno"),
            Build.SERIAL,
        ).firstOrNull { !it.isNullOrBlank() && !it.equals("unknown", ignoreCase = true) }.orEmpty()
        val normalizedSerial = serial.trim().uppercase()
        if (normalizedSerial.isBlank() ||
            normalizedSerial.equals("UNKNOWN", ignoreCase = true) ||
            normalizedSerial.length > 64 ||
            normalizedSerial.any { it.code < 0x21 || it.code > 0x7e }
        ) {
            throw AccountIdsException("serial")
        }

        return Ids(
            imei = normalizedImei,
            serial = normalizedSerial,
            imeiMasked = normalizedImei.takeLast(4),
            serialMasked = normalizedSerial.takeLast(4),
        )
    }

    private fun systemProperty(key: String): String? = try {
        val properties = Class.forName("android.os.SystemProperties")
        properties.getMethod("get", String::class.java).invoke(null, key) as? String
    } catch (_: Exception) {
        null
    }
}
