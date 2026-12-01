// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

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

/**
 * Passphrase-sealed persist record for ZeroTier identity plus device identifiers
 * and pairing configuration. File backups are not stored.
 */
final class RetainedInterconnectIdentity {
    static final int VERSION = 0x41494e02;
    private static final int SALT_BYTES = 16;
    private static final int NONCE_BYTES = 12;
    private static final int HEADER_BYTES = Integer.BYTES + SALT_BYTES + NONCE_BYTES;
    private static final int ITERATIONS = 600_000;
    private static final int MAXIMUM_RECORD = 256 * 1024;

    record Snapshot(
            RetainedZeroTierIdentity.Identity zerotier,
            String deviceKeyHex,
            String peersJson,
            String prefsJson) {
        Snapshot {
            if (zerotier == null) {
                throw new IllegalArgumentException("ZeroTier identity required");
            }
            if (deviceKeyHex == null || !(deviceKeyHex.isEmpty()
                    || deviceKeyHex.matches("[0-9a-f]{64}"))) {
                throw new IllegalArgumentException("Invalid NectarLink device key");
            }
            if (peersJson == null || prefsJson == null) {
                throw new IllegalArgumentException("Configuration JSON required");
            }
        }
    }

    static byte[] seal(Snapshot snapshot, char[] passphrase) throws GeneralSecurityException {
        final byte[] salt = new byte[SALT_BYTES];
        final byte[] nonce = new byte[NONCE_BYTES];
        final SecureRandom random = new SecureRandom();
        random.nextBytes(salt);
        random.nextBytes(nonce);
        final byte[] header = ByteBuffer.allocate(HEADER_BYTES)
                .putInt(VERSION).put(salt).put(nonce).array();
        try {
            final byte[] body = encode(snapshot);
            try {
                final byte[] sealed = cipher(Cipher.ENCRYPT_MODE, passphrase, salt, nonce, header)
                        .doFinal(body);
                final byte[] record = ByteBuffer.allocate(header.length + sealed.length)
                        .put(header).put(sealed).array();
                if (record.length > MAXIMUM_RECORD) {
                    throw new GeneralSecurityException("Retained identity is too large");
                }
                return record;
            } finally {
                Arrays.fill(body, (byte) 0);
            }
        } catch (JSONException invalid) {
            throw new GeneralSecurityException("Cannot encode retained identity", invalid);
        }
    }

    static Snapshot open(byte[] record, char[] passphrase)
            throws IOException, GeneralSecurityException {
        if (record.length < HEADER_BYTES + 16 + 1 || record.length > MAXIMUM_RECORD) {
            throw new IOException("Invalid retained interconnect record size");
        }
        final ByteBuffer input = ByteBuffer.wrap(record);
        if (input.getInt() != VERSION) throw new IOException("Unknown retained interconnect format");
        final byte[] salt = new byte[SALT_BYTES];
        final byte[] nonce = new byte[NONCE_BYTES];
        input.get(salt).get(nonce);
        final byte[] body = cipher(Cipher.DECRYPT_MODE, passphrase, salt, nonce,
                Arrays.copyOf(record, HEADER_BYTES)).doFinal(record, HEADER_BYTES, input.remaining());
        try {
            return decode(body);
        } catch (JSONException | IllegalArgumentException invalid) {
            throw new IOException("Invalid retained interconnect identity", invalid);
        } finally {
            Arrays.fill(body, (byte) 0);
        }
    }

    static Object unlock(byte[] record, char[] passphrase)
            throws IOException, GeneralSecurityException {
        if (record.length >= 4 && record[0] == 'A' && record[1] == 'I'
                && record[2] == 'N' && record[3] == 2) {
            return open(record, passphrase);
        }
        return RetainedZeroTierIdentity.open(record, passphrase);
    }

    static byte[] encode(Snapshot snapshot) throws JSONException {
        final JSONObject body = new JSONObject();
        body.put("ztSecret", snapshot.zerotier().secret());
        body.put("ztNetworkId", snapshot.zerotier().networkId());
        body.put("deviceKeyHex", snapshot.deviceKeyHex());
        body.put("peers", new JSONArray(
                snapshot.peersJson().isEmpty() ? "[]" : snapshot.peersJson()));
        body.put("prefs", new JSONObject(
                snapshot.prefsJson().isEmpty() ? "{}" : snapshot.prefsJson()));
        return body.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static Snapshot decode(byte[] body) throws JSONException {
        final JSONObject json = new JSONObject(new String(body, StandardCharsets.UTF_8));
        final var identity = new RetainedZeroTierIdentity.Identity(
                json.getString("ztSecret"), json.getString("ztNetworkId"), "");
        final JSONArray peers = json.optJSONArray("peers");
        final JSONObject prefs = json.optJSONObject("prefs");
        return new Snapshot(
                identity,
                json.optString("deviceKeyHex", ""),
                peers == null ? "[]" : peers.toString(),
                prefs == null ? "{}" : prefs.toString());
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
