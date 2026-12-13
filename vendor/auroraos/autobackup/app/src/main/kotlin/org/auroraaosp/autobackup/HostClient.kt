// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup

import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import org.json.JSONArray
import org.json.JSONObject

class HostException(
    val status: Int,
    val code: String,
    message: String,
    val received: Long = -1,
    val paths: List<String> = emptyList(),
) : IOException(message)

data class HostInfo(
    val protocol: Int,
    val name: String,
    val version: String,
    val quotaBytes: Long,
    val usedBytes: Long,
    val maxFileBytes: Long,
    val maxFiles: Int,
    val retentionRuns: Int,
) {
    val freeBytes: Long get() = (quotaBytes - usedBytes).coerceAtLeast(0)
}

data class CommitFile(
    val path: String,
    val size: Long,
    val mtime: Long,
    val key: String? = null,
    val sha256: String? = null,
)

data class ManifestFile(val path: String, val size: Long, val mtime: Long, val sha256: String)

data class BackupManifest(val runId: String, val files: List<ManifestFile>)

/**
 * Minimal HTTP(S) client for the aurora-backup-host protocol. It always
 * connects directly (never through an HTTP proxy) so the kernel can route the
 * request through aurorazt0.
 */
class HostClient(private val config: BackupConfig) {
    private val baseUrl: String = config.baseUrlOrNull()
        ?: throw IllegalArgumentException("host, port or TLS settings are invalid")
    private val expectedFingerprint: ByteArray? = config.normalizedFingerprintOrNull()?.let { hexToBytes(it) }
    private val pinnedFactory: javax.net.ssl.SSLSocketFactory? by lazy {
        expectedFingerprint?.let { fingerprint ->
            SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(PinnedTrustManager(fingerprint)), SecureRandom())
            }.socketFactory
        }
    }

    init {
        if (config.tls && config.fingerprint.isNotBlank() && expectedFingerprint == null) {
            throw IllegalArgumentException("certificate fingerprint is invalid")
        }
    }

    fun info(): HostInfo = withRetry {
        val payload = JSONObject(request("GET", "/v1/info", null, null).toString(Charsets.UTF_8))
        HostInfo(
            protocol = payload.optInt("protocol", 0),
            name = payload.optString("name", "aurora-backup-host"),
            version = payload.optString("version", ""),
            quotaBytes = payload.optLong("quota_bytes", 0),
            usedBytes = payload.optLong("used_bytes", 0),
            maxFileBytes = payload.optLong("max_file_bytes", 4L shl 30),
            maxFiles = payload.optInt("max_files", 200_000),
            retentionRuns = payload.optInt("retention_runs", 10),
        )
    }

    fun createRun(runId: String, source: String, label: String, device: String, started: Long) {
        val body = JSONObject()
            .put("source", source)
            .put("label", label)
            .put("device", device)
            .put("started", started)
            .toString()
            .toByteArray(Charsets.UTF_8)
        withRetry {
            request("PUT", "/v1/runs/$runId", body, "application/json")
        }
    }

    fun stagedOffset(runId: String, key: String): Long = withRetry {
        val payload = JSONObject(request("GET", "/v1/runs/$runId/files/$key", null, null).toString(Charsets.UTF_8))
        payload.optLong("received", 0L)
    }

    fun uploadChunk(runId: String, key: String, offset: Long, total: Long, data: ByteArray, length: Int): Long {
        val body = if (length == data.size) data else data.copyOf(length)
        val path = "/v1/runs/$runId/files/$key?offset=$offset&total=$total"
        return try {
            val payload = JSONObject(
                request("PUT", path, body, "application/octet-stream").toString(Charsets.UTF_8),
            )
            payload.optLong("received", offset + length)
        } catch (error: HostException) {
            if (error.code == "offset_mismatch" && error.received >= 0) {
                throw OffsetMismatchException(error.received)
            }
            throw error
        }
    }

    fun deleteStaged(runId: String, key: String) {
        withRetry { request("DELETE", "/v1/runs/$runId/files/$key", null, null) }
    }

    fun abortRun(runId: String) {
        withRetry { request("DELETE", "/v1/runs/$runId", null, null) }
    }

    fun commit(runId: String, files: List<CommitFile>): BackupManifest {
        val array = JSONArray()
        for (file in files) {
            val item = JSONObject()
                .put("path", file.path)
                .put("size", file.size)
                .put("mtime", file.mtime)
            if (file.key != null) {
                item.put("key", file.key)
            } else {
                item.put("sha256", file.sha256)
            }
            array.put(item)
        }
        val body = JSONObject().put("files", array).toString().toByteArray(Charsets.UTF_8)
        val payload = JSONObject(
            request("POST", "/v1/runs/$runId/commit", body, "application/json").toString(Charsets.UTF_8),
        )
        val result = mutableListOf<ManifestFile>()
        val resultFiles = payload.optJSONArray("files") ?: JSONArray()
        for (index in 0 until resultFiles.length()) {
            val item = resultFiles.optJSONObject(index) ?: continue
            result += ManifestFile(
                path = item.optString("path"),
                size = item.optLong("size"),
                mtime = item.optLong("mtime"),
                sha256 = item.optString("sha256"),
            )
        }
        return BackupManifest(payload.optString("run_id", runId), result)
    }

    private fun request(method: String, path: String, body: ByteArray?, contentType: String?): ByteArray {
        val connection = URL(baseUrl + path).openConnection(Proxy.NO_PROXY) as? HttpURLConnection
            ?: throw IOException("unsupported URL")
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 120_000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer ${config.token}")
            connection.setRequestProperty("User-Agent", "AuroraBackup/1.0")
            if (connection is HttpsURLConnection && pinnedFactory != null) {
                connection.sslSocketFactory = pinnedFactory
                connection.hostnameVerifier = HostnameVerifier { _, _ -> true }
            }
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.use { readAll(it, MAX_RESPONSE) } ?: ByteArray(0)
            if (status !in 200..299) {
                throw parseError(status, payload)
            }
            return payload
        } catch (error: HostException) {
            throw error
        } catch (error: OffsetMismatchException) {
            throw error
        } catch (error: IOException) {
            throw error
        }
    }

    private fun parseError(status: Int, payload: ByteArray): HostException {
        val text = payload.toString(Charsets.UTF_8)
        val json = runCatching { JSONObject(text) }.getOrNull()
        val code = json?.optString("error").takeUnless { it.isNullOrBlank() } ?: "http_$status"
        val message = json?.optString("message").takeUnless { it.isNullOrBlank() }
            ?: text.take(300).ifBlank { "HTTP $status" }
        val received = json?.optLong("received", -1L) ?: -1L
        val paths = mutableListOf<String>()
        val array = json?.optJSONArray("paths")
        if (array != null) {
            for (index in 0 until array.length()) {
                val path = array.optString(index)
                if (path.isNotBlank()) paths += path
            }
        }
        return HostException(status, code, message, received, paths)
    }

    private fun <T> withRetry(block: () -> T): T {
        var last: Exception? = null
        for (attempt in 0 until 3) {
            try {
                return block()
            } catch (error: OffsetMismatchException) {
                throw error
            } catch (error: HostException) {
                if (error.status in 400..499) throw error
                last = error
            } catch (error: IOException) {
                last = error
            }
            if (attempt < 2) {
                try {
                    Thread.sleep(1_000L shl attempt)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("interrupted", interrupted)
                }
            }
        }
        throw last ?: IOException("request failed")
    }

    private class PinnedTrustManager(fingerprint: ByteArray) : X509TrustManager {
        private val expected = fingerprint.copyOf()

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            throw CertificateException("client certificates are not accepted")
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            if (chain.isNullOrEmpty()) throw CertificateException("server sent no certificate")
            chain[0].checkValidity()
            val actual = MessageDigest.getInstance("SHA-256").digest(chain[0].encoded)
            if (!MessageDigest.isEqual(actual, expected)) {
                throw CertificateException("certificate fingerprint does not match")
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    companion object {
        private const val MAX_RESPONSE = 64L shl 20

        private fun readAll(stream: java.io.InputStream, limit: Long): ByteArray {
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(chunk)
                if (read < 0) break
                total += read
                if (total > limit) throw IOException("server response is too large")
                buffer.write(chunk, 0, read)
            }
            return buffer.toByteArray()
        }

        private fun hexToBytes(value: String): ByteArray {
            val output = ByteArray(value.length / 2)
            for (index in output.indices) {
                output[index] = value.substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
            return output
        }
    }
}

class OffsetMismatchException(val received: Long) : IOException("staged size differs")
