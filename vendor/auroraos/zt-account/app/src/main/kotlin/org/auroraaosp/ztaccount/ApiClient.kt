// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.ztaccount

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

class ApiException(val code: String) : IOException(code)

/**
 * HTTPS client. Certificate pinning is the root of trust for the server keys;
 * every sensitive request and response is then encrypted with protocol v1.
 */
class ApiClient(@Suppress("UNUSED_PARAMETER") context: android.content.Context, private val prefs: Prefs) {
    private var cachedKeys: Crypto.Keys? = null

    fun lookup(ids: DeviceIds.Ids, publicKey: String): JSONObject = rpc(
        "lookup",
        JSONObject()
            .put("imei", ids.imei)
            .put("serial", ids.serial)
            .put("device_public_key", publicKey),
    )

    fun register(
        username: String,
        password: String,
        ids: DeviceIds.Ids,
        deviceName: String,
        publicKey: String,
        config: ZtConfig,
    ): JSONObject = rpc(
        "register",
        JSONObject()
            .put("username", username)
            .put("password", password)
            .put("imei", ids.imei)
            .put("serial", ids.serial)
            .put("device_name", deviceName)
            .put("device_public_key", publicKey)
            .put("zerotier", config.toJson()),
    )

    fun login(
        username: String,
        password: String,
        ids: DeviceIds.Ids,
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
        ids: DeviceIds.Ids,
        deviceName: String,
        publicKey: String,
        config: ZtConfig,
    ): JSONObject = rpc(
        "add_device",
        JSONObject()
            .put("imei", ids.imei)
            .put("serial", ids.serial)
            .put("device_name", deviceName)
            .put("device_public_key", publicKey)
            .put("zerotier", config.toJson()),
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
        val clientPublicKey = DeviceKey.publicKeyBase64()
        val payload = JSONObject()
            .put("op", op)
            .put("ts", System.currentTimeMillis() / 1000)
            .put("nonce", Crypto.randomHex(16))
        if (session.isNotBlank()) payload.put("session", session)
        if (fields != null) {
            for (key in fields.keys()) payload.put(key, fields.get(key))
        }
        val envelope = Crypto.sealRequest(
            payload.toString().toByteArray(StandardCharsets.UTF_8),
            serverKeys.envelope,
            clientPublicKey,
        )
        val response = request(
            "POST",
            "/api/v1/rpc",
            envelope.toJson().toString().toByteArray(StandardCharsets.UTF_8),
        )
        val sealed = Crypto.Envelope.fromJson(
            JSONObject(String(response, StandardCharsets.UTF_8)),
        )
        val plaintext = try {
            Crypto.openResponse(sealed, serverKeys.signing, DeviceKey.privateKey())
        } catch (failure: Exception) {
            Log.w("AuroraZTAccount", "open response failed: ${failure.javaClass.name}: ${failure.message}")
            throw failure
        }
        val decoded = JSONObject(String(plaintext, StandardCharsets.UTF_8))
        if (!decoded.optBoolean("ok", false)) {
            throw ApiException(decoded.optString("error", "request_failed"))
        }
        return decoded.optJSONObject("result") ?: JSONObject()
    }

    private fun keys(): Crypto.Keys {
        cachedKeys?.let { return it }
        val response = request("GET", "/api/v1/keys", null)
        val payload = JSONObject(String(response, StandardCharsets.UTF_8))
        val envelope = Crypto.parsePublicKey(payload.optString("envelope_key"))
        val signing = Crypto.parsePublicKey(payload.optString("signing_key"))
        val advertised = payload.optString("tls_fingerprint", "")
        val expected = prefs.fingerprint
        if (expected.isNotBlank() && advertised.isNotBlank() && !advertised.equals(expected, ignoreCase = true)) {
            throw ApiException("tls_mismatch")
        }
        return Crypto.Keys(envelope, signing, advertised).also { cachedKeys = it }
    }

    private fun request(method: String, path: String, body: ByteArray?): ByteArray {
        val base = prefs.serverUrl
        if (base.isBlank()) throw ApiException("no_server")
        val connection = (URL(base + path).openConnection(Proxy.NO_PROXY) as? HttpsURLConnection)
            ?: throw ApiException("https_required")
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
                connection.sslSocketFactory = Tls.pinnedSocketFactory(pin)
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
            if (status !in 200..299) throw ApiException("http_$status")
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
            if (total > MAX_RESPONSE) throw ApiException("too_large")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    companion object {
        private const val MAX_RESPONSE = 512 * 1024
    }
}
