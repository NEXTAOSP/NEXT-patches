// SPDX-License-Identifier: Apache-2.0
package app.nectarlink.android.aurora

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import app.nectarlink.android.core.KeystoreKeyProtector
import org.auroraaosp.hardware.ztretention.IZeroTierRetention
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seals the NectarLink device key and pairing identifiers into the persist HAL.
 * File transfer history is not included.
 */
object DeviceIdentityArchive {
    private const val TAG = "AuroraIdentity"
    private const val VERSION = 0x41494e02
    private const val SALT = 16
    private const val NONCE = 12
    private const val HEADER = 4 + SALT + NONCE
    private const val ITERATIONS = 600_000
    private const val INSTANCE = "org.auroraaosp.hardware.ztretention.IZeroTierRetention/default"
    private const val PENDING_PEERS = "retained-peers.json"
    private const val ZT_IDENTITY_LENGTH = 270

    fun save(context: Context, passphrase: CharArray, ztSecret: String, ztNetworkId: String) {
        require(passphrase.size in 12..1024) { "passphrase must be 12–1024 characters" }
        val protector = KeystoreKeyProtector()
        val identityFile = File(coreDir(context), "identity.key")
        require(identityFile.isFile) { "no NectarLink device identity" }
        val wrapped = identityFile.readBytes()
        require(wrapped.size > 5 && wrapped.copyOfRange(0, 4).contentEquals("NLK1".toByteArray())) {
            "unrecognized identity.key"
        }
        val deviceKey = protector.unprotect(wrapped.copyOfRange(5, wrapped.size))
            .joinToString("") { "%02x".format(it) }
        require(deviceKey.length == 64) { "device key is not 32 bytes" }
        val body = JSONObject()
            .put("ztSecret", ztSecret)
            .put("ztNetworkId", ztNetworkId)
            .put("deviceKeyHex", deviceKey)
            .put("peers", DeviceConfigStore.peers(context))
            .put("prefs", DeviceConfigStore.prefs(context))
            .toString()
            .toByteArray(Charsets.UTF_8)
        retention().writeRecord(seal(body, passphrase))
        body.fill(0)
    }

    fun restore(context: Context, passphrase: CharArray) {
        require(passphrase.size in 12..1024) { "passphrase must be 12–1024 characters" }
        val record = retention().readRecord()
        if (record == null || record.isEmpty()) throw IllegalStateException("no retained identity")
        val json = JSONObject(String(unseal(record, passphrase), Charsets.UTF_8))
        restoreDeviceKey(context, json.optString("deviceKeyHex"))
        val prefs = json.optJSONObject("prefs") ?: JSONObject()
        val networkId = json.optString("ztNetworkId").ifEmpty { prefs.optString("ztNetworkId") }
        val autoConnect = prefs.optBoolean("ztAutoConnect", false)
        val stored = context.getSharedPreferences(ZeroTierSession.PREFERENCES, Context.MODE_PRIVATE)
        if (!stored.edit()
                .putString(ZeroTierSession.NETWORK, networkId)
                .putBoolean(ZeroTierSession.AUTO_CONNECT, autoConnect)
                .commit()
        ) {
            throw IllegalStateException("could not write ZeroTier preferences")
        }
        val peers = json.optJSONArray("peers") ?: JSONArray()
        writePendingPeers(context, peers)
        applyPendingPeers(context)
        restoreZeroTier(context, json.optString("ztSecret"), networkId, autoConnect)
    }

    fun applyPendingPeers(context: Context) {
        val pending = File(coreDir(context), PENDING_PEERS)
        val rows = when {
            pending.isFile -> JSONArray(pending.readText())
            else -> return
        }
        if (!DeviceConfigStore.restorePeers(context, rows)) return
        pending.delete()
    }

    fun restoreDeviceKey(context: Context, deviceKeyHex: String) {
        require(deviceKeyHex.length == 64) { "retained device key is missing" }
        val key = hexBytes(deviceKeyHex)
        try {
            val protector = KeystoreKeyProtector()
            val encoded = byteArrayOf(
                'N'.code.toByte(), 'L'.code.toByte(), 'K'.code.toByte(), '1'.code.toByte(), 2,
            ) + protector.protect(key)
            val dir = coreDir(context)
            dir.mkdirs()
            File(dir, "identity.key").writeBytes(encoded)
        } finally {
            key.fill(0)
        }
    }

    fun retention(): IZeroTierRetention {
        val binder = ZeroTierSession.serviceBinder(INSTANCE)
            ?: throw IllegalStateException("identity retention unavailable")
        return IZeroTierRetention.Stub.asInterface(binder)
    }

    private fun restoreZeroTier(
        context: Context,
        secret: String,
        networkId: String,
        autoConnect: Boolean,
    ) {
        val network = ZeroTierSession.parseNetworkId(networkId)
        val connect = autoConnect || ZeroTierSession.systemEnabled()
        if (secret.isNotEmpty()) {
            val bytes = secret.toByteArray(StandardCharsets.US_ASCII)
            require(bytes.size == ZT_IDENTITY_LENGTH) { "retained ZeroTier identity is invalid" }
            try {
                ZeroTierSession.restoreNode(bytes, network, connect)
            } finally {
                bytes.fill(0)
            }
            return
        }
        if (connect && network != 0L && !ZeroTierSession.start(context)) {
            throw IllegalStateException("ZeroTier start failed")
        }
    }

    private fun writePendingPeers(context: Context, peers: JSONArray) {
        val dir = coreDir(context)
        dir.mkdirs()
        File(dir, PENDING_PEERS).writeText(peers.toString())
    }

    private fun coreDir(context: Context) = File(context.noBackupFilesDir, "core")

    private fun seal(body: ByteArray, passphrase: CharArray): ByteArray {
        val salt = ByteArray(SALT)
        val nonce = ByteArray(NONCE)
        SecureRandom().nextBytes(salt)
        SecureRandom().nextBytes(nonce)
        val header = java.nio.ByteBuffer.allocate(HEADER).putInt(VERSION).put(salt).put(nonce).array()
        val spec = PBEKeySpec(passphrase, salt, ITERATIONS, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(header)
            header + cipher.doFinal(body)
        } finally {
            key.fill(0)
        }
    }

    private fun unseal(record: ByteArray, passphrase: CharArray): ByteArray {
        require(record.size > HEADER + 16) { "retained record is truncated" }
        val header = record.copyOfRange(0, HEADER)
        val version = java.nio.ByteBuffer.wrap(header).int
        require(version == VERSION) { "unsupported identity record" }
        val salt = header.copyOfRange(4, 4 + SALT)
        val nonce = header.copyOfRange(4 + SALT, HEADER)
        val spec = PBEKeySpec(passphrase, salt, ITERATIONS, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(header)
            cipher.doFinal(record, HEADER, record.size - HEADER)
        } finally {
            key.fill(0)
        }
    }

    internal fun hexBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0 && hex.matches(Regex("[0-9a-fA-F]+"))) { "invalid hex" }
        return hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}

internal object DeviceConfigStore {
    private const val TAG = "AuroraIdentity"

    fun peers(context: Context): JSONArray {
        val dbFile = File(File(context.noBackupFilesDir, "core"), "nectarlink.db")
        if (!dbFile.isFile) return JSONArray()
        val sqlite = SQLiteDatabase.openDatabase(
            dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY,
        )
        sqlite.use { database ->
            val rows = JSONArray()
            database.rawQuery(
                """SELECT hex(id), name, kind, os, os_ver, model, accent, paired_at, last_seen,
                          last_addrs, caps, power, wake_info, screen, install_id
                   FROM peers LIMIT 128""",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    rows.put(
                        JSONObject()
                            .put("id", cursor.getString(0))
                            .put("name", cursor.getString(1) ?: "")
                            .put("kind", cursor.getString(2) ?: "")
                            .put("os", cursor.getString(3) ?: "")
                            .put("os_ver", cursor.getString(4) ?: "")
                            .put("model", cursor.getString(5))
                            .put("accent", if (cursor.isNull(6)) JSONObject.NULL else cursor.getLong(6))
                            .put("paired_at", if (cursor.isNull(7)) 0 else cursor.getLong(7))
                            .put("last_seen", if (cursor.isNull(8)) JSONObject.NULL else cursor.getLong(8))
                            .put("last_addrs", cursor.getString(9) ?: "")
                            .put("caps", cursor.getString(10) ?: "")
                            .put("power", cursor.getString(11) ?: "basic")
                            .put("wake_info", cursor.getString(12) ?: "")
                            .put("screen", cursor.getString(13) ?: "")
                            .put("install_id", cursor.getString(14)),
                    )
                }
            }
            return rows
        }
    }

    fun prefs(context: Context): JSONObject {
        val network = context.getSharedPreferences(ZeroTierSession.PREFERENCES, Context.MODE_PRIVATE)
        return JSONObject()
            .put("ztNetworkId", network.getString(ZeroTierSession.NETWORK, "") ?: "")
            .put("ztAutoConnect", network.getBoolean(ZeroTierSession.AUTO_CONNECT, false))
    }

    fun restorePeers(context: Context, rows: JSONArray): Boolean {
        val dbFile = File(File(context.noBackupFilesDir, "core"), "nectarlink.db")
        if (!dbFile.isFile) return false
        val sqlite = SQLiteDatabase.openDatabase(
            dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE,
        )
        sqlite.use { database ->
            if (database.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='peers'", null)
                    .use { it.count == 0 }
            ) {
                return false
            }
            database.beginTransaction()
            try {
                for (index in 0 until minOf(rows.length(), 128)) {
                    val row = rows.getJSONObject(index)
                    val id = DeviceIdentityArchive.hexBytes(row.getString("id"))
                    require(id.size == 32) { "peer id is not 32 bytes" }
                    val values = ContentValues().apply {
                        put("id", id)
                        put("name", row.optString("name"))
                        put("kind", row.optString("kind"))
                        put("os", row.optString("os"))
                        put("os_ver", row.optString("os_ver"))
                        if (row.isNull("model")) putNull("model") else put("model", row.optString("model"))
                        if (row.isNull("accent")) putNull("accent") else put("accent", row.optLong("accent"))
                        put("paired_at", row.optLong("paired_at", System.currentTimeMillis()))
                        if (row.isNull("last_seen")) putNull("last_seen") else put("last_seen", row.optLong("last_seen"))
                        put("last_addrs", row.optString("last_addrs"))
                        put("caps", row.optString("caps"))
                        put("power", row.optString("power").ifEmpty { "basic" })
                        put("wake_info", row.optString("wake_info"))
                        put("screen", row.optString("screen"))
                        if (row.isNull("install_id") || !row.has("install_id")) {
                            putNull("install_id")
                        } else {
                            put("install_id", row.optString("install_id"))
                        }
                    }
                    if (database.insertWithOnConflict("peers", null, values, SQLiteDatabase.CONFLICT_REPLACE) < 0) {
                        throw IllegalStateException("could not restore peer ${row.optString("name")}")
                    }
                }
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
        }
        Log.i(TAG, "restored ${rows.length()} paired devices")
        return true
    }
}
