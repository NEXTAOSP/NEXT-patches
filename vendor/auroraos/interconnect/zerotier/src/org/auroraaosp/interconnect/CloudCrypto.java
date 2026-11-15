// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Versioned, authenticated envelopes for vault objects. */
final class CloudCrypto {
    private static final byte VERSION = 1;
    private static final byte REUSABLE_CHUNK = 2;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int HEADER_BYTES = 1 + NONCE_BYTES;
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private final SecureRandom mRandom = new SecureRandom();
    private final SecretKey mKey;

    CloudCrypto(byte[] recoveryKey) {
        if (recoveryKey.length != 32) {
            throw new IllegalArgumentException("Expected a 32-byte recovery key");
        }
        mKey = new SecretKeySpec(recoveryKey, "AES");
    }

    byte[] encryptChunk(byte[] plaintext) throws GeneralSecurityException {
        // Derive a separate AES key for each content identifier. Identical blocks can be retried
        // without re-uploading them. The identifier is keyed and does not expose a plaintext hash.
        final byte[] id = mac("chunk identifier", plaintext);
        final Cipher cipher = chunkCipher(Cipher.ENCRYPT_MODE, id);
        final byte[] payload = cipher.doFinal(plaintext);
        return ByteBuffer.allocate(1 + id.length + payload.length)
                .put(REUSABLE_CHUNK).put(id).put(payload).array();
    }

    private byte[] mac(String domain, byte[] data) throws GeneralSecurityException {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(mKey.getEncoded(), "HmacSHA256"));
        mac.update(("Aurora vault/v2/" + domain + "\0").getBytes(StandardCharsets.UTF_8));
        return mac.doFinal(data);
    }

    private Cipher chunkCipher(int mode, byte[] id) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(mac("chunk encryption", id), "AES"),
                new GCMParameterSpec(TAG_BITS, new byte[NONCE_BYTES]));
        cipher.updateAAD(id);
        return cipher;
    }

    byte[] encrypt(String purpose, byte[] plaintext) throws GeneralSecurityException {
        final byte[] nonce = new byte[NONCE_BYTES];
        mRandom.nextBytes(nonce);
        final byte[] payload = cipher(Cipher.ENCRYPT_MODE, nonce, purpose).doFinal(plaintext);
        return ByteBuffer.allocate(HEADER_BYTES + payload.length)
                .put(VERSION).put(nonce).put(payload).array();
    }

    byte[] decrypt(String purpose, byte[] envelope) throws GeneralSecurityException {
        if ("chunk".equals(purpose) && envelope.length >= 49 && envelope[0] == REUSABLE_CHUNK) {
            final byte[] id = Arrays.copyOfRange(envelope, 1, 33);
            final byte[] plaintext = chunkCipher(Cipher.DECRYPT_MODE, id)
                    .doFinal(envelope, 33, envelope.length - 33);
            if (!MessageDigest.isEqual(id, mac("chunk identifier", plaintext))) {
                throw new GeneralSecurityException("Backup block identifier mismatch");
            }
            return plaintext;
        }
        if (envelope.length < HEADER_BYTES + TAG_BITS / Byte.SIZE || envelope[0] != VERSION) {
            throw new GeneralSecurityException("Unsupported or incomplete backup envelope");
        }
        final byte[] nonce = Arrays.copyOfRange(envelope, 1, HEADER_BYTES);
        return cipher(Cipher.DECRYPT_MODE, nonce, purpose)
                .doFinal(envelope, HEADER_BYTES, envelope.length - HEADER_BYTES);
    }

    private Cipher cipher(int mode, byte[] nonce, String purpose) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, mKey, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(("Aurora vault/v1/" + purpose).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    static String digest(byte[] data) throws GeneralSecurityException {
        final byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
        final char[] result = new char[hash.length * 2];
        for (int i = 0; i < hash.length; i++) {
            result[i * 2] = HEX[(hash[i] & 0xff) >>> 4];
            result[i * 2 + 1] = HEX[hash[i] & 0xf];
        }
        return new String(result);
    }
}
