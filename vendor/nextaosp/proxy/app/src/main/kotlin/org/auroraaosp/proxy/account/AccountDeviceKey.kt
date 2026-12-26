// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.account

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey

/** Non-exportable RSA key used to receive ZeroTier secrets from the server. */
object AccountDeviceKey {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "aurora_proxy_zt_account_device_v1"

    @Synchronized
    private fun keyStore(): KeyStore =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }

    @Synchronized
    private fun ensureKey(): PrivateKey {
        val store = keyStore()
        (store.getKey(ALIAS, null) as? PrivateKey)?.let { return it }
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KEYSTORE)
        generator.initialize(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_DECRYPT)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                .setBlockModes(KeyProperties.BLOCK_MODE_ECB)
                .setKeySize(2048)
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return generator.generateKeyPair().private
    }

    fun privateKey(): PrivateKey = ensureKey()

    fun publicKeyBase64(): String {
        ensureKey()
        val certificate = keyStore().getCertificate(ALIAS)
            ?: throw IllegalStateException("device key has no certificate")
        return Base64.encodeToString(certificate.publicKey.encoded, Base64.NO_WRAP)
    }
}
