// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.account

import android.util.Base64
import android.util.Log
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** Protocol v1 envelopes shared with the Go server and the web page. */
object AccountCrypto {
    const val PROTOCOL = 1
    // Android Keystore does not reliably support OAEP with SHA-256/MGF1-SHA-256
    // on all devices. PKCS#1 v1.5 wraps only a random 256-bit AES key; the
    // payload is still AES-GCM and every response is RSA-signed.
    const val ALG = "RSA-PKCS1v15+A256GCM"
    private const val RESPONSE_AAD = "aurora-zt-account-response-v1"
    private const val RSA_TRANSFORMATION = "RSA/ECB/PKCS1Padding"
    private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val TAG = "AuroraZTAccount"

    private val random = SecureRandom()

    data class Keys(val envelope: PublicKey, val signing: PublicKey, val tlsFingerprint: String)

    data class Envelope(
        val v: Int,
        val alg: String,
        val clientKey: String,
        val wrappedKey: String,
        val iv: String,
        val ciphertext: String,
        val signature: String,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("v", v)
            .put("alg", alg)
            .put("client_key", clientKey)
            .put("wrapped_key", wrappedKey)
            .put("iv", iv)
            .put("ciphertext", ciphertext)
            .put("signature", signature)

        companion object {
            fun fromJson(value: JSONObject): Envelope = Envelope(
                v = value.optInt("v", 0),
                alg = value.optString("alg", ""),
                clientKey = value.optString("client_key", ""),
                wrappedKey = value.optString("wrapped_key", ""),
                iv = value.optString("iv", ""),
                ciphertext = value.optString("ciphertext", ""),
                signature = value.optString("signature", ""),
            )
        }
    }

    fun parsePublicKey(encoded: String): PublicKey {
        val der = Base64.decode(encoded, Base64.NO_WRAP)
        return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
    }

    fun sealRequest(payload: ByteArray, serverEnvelope: PublicKey, clientPublicBase64: String): Envelope {
        val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val aad = requestAad(clientPublicBase64)
        val aesCipher = Cipher.getInstance(AES_TRANSFORMATION)
        aesCipher.init(Cipher.ENCRYPT_MODE, aes, GCMParameterSpec(GCM_TAG_BITS, iv))
        aesCipher.updateAAD(aad)
        val ciphertext = aesCipher.doFinal(payload)

        val rsa = Cipher.getInstance(RSA_TRANSFORMATION)
        rsa.init(Cipher.ENCRYPT_MODE, serverEnvelope)
        val wrapped = rsa.doFinal(aes.encoded)

        return Envelope(
            v = PROTOCOL,
            alg = ALG,
            clientKey = clientPublicBase64,
            wrappedKey = b64(wrapped),
            iv = b64(iv),
            ciphertext = b64(ciphertext),
            signature = "",
        )
    }

    fun openResponse(envelope: Envelope, serverSigning: PublicKey, clientPrivate: PrivateKey): ByteArray {
        if (envelope.v != PROTOCOL || envelope.signature.isBlank()) {
            throw IllegalArgumentException("bad_envelope")
        }
        val canonical = "${envelope.v}|${envelope.wrappedKey}|${envelope.iv}|${envelope.ciphertext}"
        try {
            val verifier = Signature.getInstance("SHA256withRSA")
            verifier.initVerify(serverSigning)
            verifier.update(canonical.toByteArray(StandardCharsets.UTF_8))
            if (!verifier.verify(unb64(envelope.signature))) {
                throw SecurityException("bad_signature")
            }
        } catch (failure: SecurityException) {
            throw failure
        } catch (failure: GeneralSecurityException) {
            Log.w(TAG, "response signature check failed: ${failure.javaClass.name}: ${failure.message}")
            throw SecurityException("bad_signature")
        }

        try {
            val rsa = Cipher.getInstance(RSA_TRANSFORMATION)
            rsa.init(Cipher.DECRYPT_MODE, clientPrivate)
            val aesKey = rsa.doFinal(unb64(envelope.wrappedKey))
            val aesCipher = Cipher.getInstance(AES_TRANSFORMATION)
            aesCipher.init(
                Cipher.DECRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(aesKey, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, unb64(envelope.iv)),
            )
            aesCipher.updateAAD(RESPONSE_AAD.toByteArray(StandardCharsets.UTF_8))
            return aesCipher.doFinal(unb64(envelope.ciphertext))
        } catch (failure: GeneralSecurityException) {
            Log.w(TAG, "response decrypt failed: ${failure.javaClass.name}: ${failure.message}")
            throw IllegalArgumentException("bad_envelope")
        }
    }

    fun randomHex(bytes: Int = 16): String {
        val data = ByteArray(bytes)
        random.nextBytes(data)
        return data.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    fun b64(value: ByteArray): String = Base64.encodeToString(value, Base64.NO_WRAP)

    fun unb64(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)

    private fun requestAad(clientPublicBase64: String): ByteArray =
        "v=$PROTOCOL|alg=$ALG|client_key=$clientPublicBase64".toByteArray(StandardCharsets.UTF_8)
}
