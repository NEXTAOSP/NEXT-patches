// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.account

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

class AccountApiException(val code: String) : IOException(code)

/**
 * HTTPS client. Certificate pinning is the root of trust for the server keys;
 * every sensitive request and response is then encrypted with protocol v1.
 */
class AccountApiClient(@Suppress("UNUSED_PARAMETER") context: android.content.Context, private val prefs: AccountStore) {
    private var cachedKeys: AccountCrypto.Keys? = null

    fun lookup(ids: AccountDeviceIds.Ids, publicKey: String): JSONObject = rpc(
        "lookup",
        JSONObject()
            .put("imei", ids.imei)
            .put("serial", ids.serial)
            .put("device_public_key", publicKey),
    )

    fun register(
        username: String,
        password: String,
        ids: AccountDeviceIds.Ids,
        deviceName: String,
        publicKey: String,
        config: AccountZtConfig,
    ): JSONObject = rpc(
        "register",
        JSONObject()
            .put("username", username)
            .put("password", password)
            .put("imei", ids.imei)
            .put("serial", ids.serial)
            .put("device_name", deviceName)
            .put("device_public_key", publicKey)
            .put("zerotier", config.toApiJson()),
    )

    fun login(
        username: String,
        password: String,
        ids: AccountDeviceIds.Ids,
        publicKey: String,
    ): JSONObject = rpc(
        "login",
        JSONObject()
            .put("username", username)
            .put("password", password)
            .put("imei", ids.imei)
            .put("serial", ids.serial)
            .put("device_public_key", publicKey),
    )

    fun addDevice(
        session: String,
        ids: AccountDeviceIds.Ids,
        deviceName: String,
        publicKey: String,
        config: AccountZtConfig,
    ): JSONObject = rpc(
        "add_device",
        JSONObject()
            .put("imei", ids.imei)
            .put("serial", ids.serial)
            .put("device_name", deviceName)
            .put("device_public_key", publicKey)
            .put("zerotier", config.toApiJson()),
        session,
    )

    fun dashboard(session: String): JSONObject = rpc("dashboard", JSONObject(), session)

    fun logout(session: String) {
        rpc("logout", JSONObject(), session)
    }

    fun deleteDevice(session: String, deviceId: String) {
        rpc("delete_device", JSONObject().put("device_id", deviceId), session)
    }

    private fun rpc(op: String, fields: JSONObject?, session: String = ""): JSONObject {
        val serverKeys = keys()
        val clientPublicKey = AccountDeviceKey.publicKeyBase64()
        val payload = JSONObject()
            .put("op", op)
            .put("ts", System.currentTimeMillis() / 1000)
            .put("nonce", AccountCrypto.randomHex(16))
        if (session.isNotBlank()) payload.put("session", session)
        if (fields != null) {
            for (key in fields.keys()) payload.put(key, fields.get(key))
        }
        val envelope = AccountCrypto.sealRequest(
            payload.toString().toByteArray(StandardCharsets.UTF_8),
            serverKeys.envelope,
            clientPublicKey,
        )
        val response = request(
            "POST",
            "/api/v1/rpc",
            envelope.toJson().toString().toByteArray(StandardCharsets.UTF_8),
        )
        val sealed = AccountCrypto.Envelope.fromJson(
            JSONObject(String(response, StandardCharsets.UTF_8)),
        )
        val plaintext = try {
            AccountCrypto.openResponse(sealed, serverKeys.signing, AccountDeviceKey.privateKey())
        } catch (failure: Exception) {
            Log.w("AuroraZTAccount", "open response failed: ${failure.javaClass.name}: ${failure.message}")
            throw failure
        }
        val decoded = JSONObject(String(plaintext, StandardCharsets.UTF_8))
        if (!decoded.optBoolean("ok", false)) {
            throw AccountApiException(decoded.optString("error", "request_failed"))
        }
        return decoded.optJSONObject("result") ?: JSONObject()
    }

    private fun keys(): AccountCrypto.Keys {
        cachedKeys?.let { return it }
        val response = request("GET", "/api/v1/keys", null)
        val payload = JSONObject(String(response, StandardCharsets.UTF_8))
        val envelope = AccountCrypto.parsePublicKey(payload.optString("envelope_key"))
        val signing = AccountCrypto.parsePublicKey(payload.optString("signing_key"))
        val advertised = payload.optString("tls_fingerprint", "")
        val expected = prefs.fingerprint
        if (expected.isNotBlank() && advertised.isNotBlank() && !advertised.equals(expected, ignoreCase = true)) {
            throw AccountApiException("tls_mismatch")
        }
        return AccountCrypto.Keys(envelope, signing, advertised).also { cachedKeys = it }
    }

    private fun request(method: String, path: String, body: ByteArray?): ByteArray {
        val base = prefs.serverUrl
        if (base.isBlank()) throw AccountApiException("no_server")
        val connection = (URL(base + path).openConnection(Proxy.NO_PROXY) as? HttpsURLConnection)
            ?: throw AccountApiException("https_required")
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "AuroraZTAccount/1.0")
            val pin = prefs.fingerprintBytes()
            if (pin != null) {
                connection.sslSocketFactory = AccountTls.pinnedSocketFactory(pin)
                connection.hostnameVerifier = HostnameVerifier { _, _ -> true }
            }
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.use { readLimited(it) } ?: ByteArray(0)
            if (status !in 200..299) throw AccountApiException("http_$status")
            return payload
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_RESPONSE) throw AccountApiException("too_large")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    companion object {
        private const val MAX_RESPONSE = 512 * 1024
    }
}
