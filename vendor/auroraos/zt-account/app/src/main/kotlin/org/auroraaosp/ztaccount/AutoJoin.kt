// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.ztaccount

import android.content.Context

/** Boot/service restore path. It never prompts; a changed device key is auto-rebound by the server. */
object AutoJoin {
    enum class Result { ONLINE, UNREGISTERED, RETRY, DISABLED, NO_PAIRING }

    fun run(context: Context): Result {
        val prefs = Prefs(context)
        if (!prefs.autoJoin) return Result.DISABLED

        val saved = prefs.config
        if (saved != null) {
            if (!ZeroTierBridge.serviceAvailable()) return Result.RETRY
            try {
                ZeroTierBridge.restore(saved)
                prefs.lastStatus = "online"
                return Result.ONLINE
            } catch (failure: ZeroTierException) {
                if (failure.message == "identity") {
                    prefs.clearConfig()
                } else {
                    return Result.RETRY
                }
            }
        }

        if (!prefs.hasPairing) return Result.NO_PAIRING
        val ids = DeviceIds.read(context)
        val publicKey = DeviceKey.publicKeyBase64()
        val api = ApiClient(context, prefs)
        val result = try {
            api.lookup(ids, publicKey)
        } catch (_: Exception) {
            return Result.RETRY
        }
        return when (result.optString("status")) {
            "registered" -> {
                val config = ZtConfig.fromApi(result.getJSONObject("zerotier"))
                prefs.saveConfig(config)
                result.optJSONObject("device")?.optString("id")?.takeIf { it.isNotBlank() }?.let {
                    prefs.saveDeviceId(it)
                }
                runCatching { ZeroTierBridge.restore(config) }
                    .onFailure { return Result.RETRY }
                prefs.lastStatus = "online"
                Result.ONLINE
            }
            // The server answered. Even an unregistered/reauth response is a
            // successful reachability result, so the next attempt is 3 hours out.
            else -> {
                prefs.lastStatus = "unregistered"
                Result.UNREGISTERED
            }
        }
    }
}
