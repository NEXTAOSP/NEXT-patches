// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Passphrase-encrypted record for ZeroTier identity retention across a data wipe. */
final class RetainedZeroTierIdentity {
    private static final int VERSION = 0x415a5401;
    private static final int SALT_BYTES = 16;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BYTES = 16;
    private static final int HEADER_BYTES = Integer.BYTES + SALT_BYTES + NONCE_BYTES;
    private static final int ITERATIONS = 600_000;
    private static final int SECRET_BYTES = 270;
    private static final int NETWORK_BYTES = 16;
    private static final int FINGERPRINT_BYTES = 64;

    record Identity(String secret, String networkId, String vaultFingerprint) {
        Identity {
            if (secret == null || !secret.matches("[0-9a-f]{10}:0:[0-9a-f]{128}:[0-9a-f]{128}")
                    || networkId == null || !networkId.matches("[0-9a-f]{16}")
                    || networkId.equals("0000000000000000")
                    || vaultFingerprint == null
                    || !vaultFingerprint.matches("(?:[0-9a-f]{64})?")) {
                throw new IllegalArgumentException("Invalid retained ZeroTier identity");
            }
        }

        String publicIdentity() {
            return secret.substring(0, secret.lastIndexOf(':'));
        }

        String nodeId() {
            return secret.substring(0, 10);
        }

        @Override public String toString() {
            return "ZeroTier identity " + nodeId();
        }
    }

    static byte[] seal(Identity identity, char[] passphrase) throws GeneralSecurityException {
        final byte[] salt = new byte[SALT_BYTES];
        final byte[] nonce = new byte[NONCE_BYTES];
        final SecureRandom random = new SecureRandom();
        random.nextBytes(salt);
        random.nextBytes(nonce);
        final byte[] header = ByteBuffer.allocate(HEADER_BYTES)
                .putInt(VERSION).put(salt).put(nonce).array();
        final byte[] secret = identity.secret().getBytes(StandardCharsets.US_ASCII);
        final byte[] body = ByteBuffer.allocate(SECRET_BYTES + NETWORK_BYTES
                        + identity.vaultFingerprint().length())
                .put(secret).put(identity.networkId().getBytes(StandardCharsets.US_ASCII))
                .put(identity.vaultFingerprint().getBytes(StandardCharsets.US_ASCII)).array();
        Arrays.fill(secret, (byte) 0);
        try {
            final byte[] sealed = cipher(Cipher.ENCRYPT_MODE, passphrase, salt, nonce, header)
                    .doFinal(body);
            return ByteBuffer.allocate(header.length + sealed.length).put(header).put(sealed).array();
        } finally {
            Arrays.fill(body, (byte) 0);
        }
    }

    static Identity open(byte[] record, char[] passphrase)
            throws IOException, GeneralSecurityException {
        final int minimum = HEADER_BYTES + TAG_BYTES + SECRET_BYTES + NETWORK_BYTES;
        if (record.length != minimum && record.length != minimum + FINGERPRINT_BYTES) {
            throw new IOException("Invalid retained ZeroTier record size");
        }
        final ByteBuffer input = ByteBuffer.wrap(record);
        if (input.getInt() != VERSION) throw new IOException("Unknown retained ZeroTier format");
        final byte[] salt = new byte[SALT_BYTES];
        final byte[] nonce = new byte[NONCE_BYTES];
        input.get(salt).get(nonce);
        final byte[] body = cipher(Cipher.DECRYPT_MODE, passphrase, salt, nonce,
                Arrays.copyOf(record, HEADER_BYTES)).doFinal(record, HEADER_BYTES, input.remaining());
        try {
            return new Identity(
                    new String(body, 0, SECRET_BYTES, StandardCharsets.US_ASCII),
                    new String(body, SECRET_BYTES, NETWORK_BYTES, StandardCharsets.US_ASCII),
                    new String(body, SECRET_BYTES + NETWORK_BYTES,
                            body.length - SECRET_BYTES - NETWORK_BYTES, StandardCharsets.US_ASCII));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid retained ZeroTier identity", invalid);
        } finally {
            Arrays.fill(body, (byte) 0);
        }
    }

    private static Cipher cipher(int mode, char[] passphrase, byte[] salt, byte[] nonce,
            byte[] header) throws GeneralSecurityException {
        if (passphrase.length < 12 || passphrase.length > 1024) {
            throw new GeneralSecurityException("Invalid retention passphrase length");
        }
        final PBEKeySpec spec = new PBEKeySpec(passphrase, salt, ITERATIONS, 256);
        try {
            final byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            try {
                final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
                cipher.updateAAD(header);
                return cipher;
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        } finally {
            spec.clearPassword();
        }
    }
}
