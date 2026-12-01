// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Collects NectarLink device identifiers and pairing configuration from the
 * current user. File transfer queues and media are ignored.
 */
final class DeviceConfigSnapshot {
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "nectarlink.identity.v1";
    private static final byte[] MAGIC = {'N', 'L', 'K', '1'};
    private static final int ANDROID_KEYSTORE_PROTECTOR = 2;
    private static final int IV_LENGTH = 12;

    static String deviceKeyHex(Context context) {
        final File file = new File(new File(context.getNoBackupFilesDir(), "core"), "identity.key");
        if (!file.isFile()) return "";
        try {
            final byte[] wrapped = java.nio.file.Files.readAllBytes(file.toPath());
            if (wrapped.length <= MAGIC.length + 1 + IV_LENGTH
                    || !startsWith(wrapped, MAGIC)
                    || wrapped[MAGIC.length] != ANDROID_KEYSTORE_PROTECTOR) {
                return "";
            }
            final byte[] sealed = Arrays.copyOfRange(wrapped, MAGIC.length + 1, wrapped.length);
            final KeyStore store = KeyStore.getInstance(KEYSTORE);
            store.load(null);
            final SecretKey key = (SecretKey) store.getKey(ALIAS, null);
            if (key == null) return "";
            final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, sealed, 0, IV_LENGTH));
            final byte[] plain = cipher.doFinal(sealed, IV_LENGTH, sealed.length - IV_LENGTH);
            try {
                if (plain.length != 32) return "";
                final StringBuilder hex = new StringBuilder(64);
                for (byte value : plain) hex.append(String.format("%02x", value));
                return hex.toString();
            } finally {
                Arrays.fill(plain, (byte) 0);
            }
        } catch (Exception ignored) {
            return "";
        }
    }

    static String peersJson(Context context) {
        final File database = new File(new File(context.getNoBackupFilesDir(), "core"),
                "nectarlink.db");
        if (!database.isFile()) return "[]";
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(
                database.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY)) {
            final JSONArray peers = new JSONArray();
            try (var rows = db.rawQuery(
                    "SELECT hex(id), name, kind, os, caps, power FROM peers LIMIT 128",
                    null)) {
                while (rows.moveToNext()) {
                    final JSONObject peer = new JSONObject();
                    peer.put("id", rows.getString(0));
                    peer.put("name", rows.getString(1));
                    peer.put("kind", rows.getString(2));
                    peer.put("os", rows.getString(3));
                    peer.put("caps", rows.getString(4));
                    peer.put("power", rows.getString(5));
                    peers.put(peer);
                }
            }
            return peers.toString();
        } catch (SQLiteException | JSONException ignored) {
            return "[]";
        }
    }

    static String prefsJson(Context context) {
        final JSONObject prefs = new JSONObject();
        try {
            final var network = context.getSharedPreferences(NetworkService.PREFERENCES,
                    Context.MODE_PRIVATE);
            prefs.put("ztNetworkId", network.getString(NetworkService.EXTRA_NETWORK, ""));
            prefs.put("ztAutoConnect", network.getBoolean(NetworkService.AUTO_CONNECT, false));
            final var appearance = context.getSharedPreferences("appearance", Context.MODE_PRIVATE);
            for (String key : appearance.getAll().keySet()) {
                if (key.startsWith("nectarlink.") || key.equals("background_service_enabled")
                        || key.equals("away_mode") || key.equals("theme") || key.equals("mode")) {
                    prefs.put(key, String.valueOf(appearance.getAll().get(key)));
                }
            }
        } catch (JSONException ignored) {
            return "{}";
        }
        return prefs.toString();
    }

    static RetainedInterconnectIdentity.Snapshot snapshot(
            Context context, RetainedZeroTierIdentity.Identity identity) {
        return new RetainedInterconnectIdentity.Snapshot(
                identity, deviceKeyHex(context), peersJson(context), prefsJson(context));
    }

    static void restore(Context context, RetainedInterconnectIdentity.Snapshot snapshot)
            throws java.io.IOException {
        if (snapshot.deviceKeyHex().length() == 64) {
            final byte[] key = new byte[32];
            for (int i = 0; i < 32; i++) {
                key[i] = (byte) Integer.parseInt(snapshot.deviceKeyHex().substring(i * 2, i * 2 + 2), 16);
            }
            try {
                writeIdentityKey(context, key);
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        }
        try {
            final JSONObject prefs = new JSONObject(snapshot.prefsJson());
            final var editor = context.getSharedPreferences(NetworkService.PREFERENCES,
                    Context.MODE_PRIVATE).edit();
            if (prefs.has("ztNetworkId")) {
                editor.putString(NetworkService.EXTRA_NETWORK, prefs.optString("ztNetworkId"));
            }
            if (prefs.has("ztAutoConnect")) {
                editor.putBoolean(NetworkService.AUTO_CONNECT, prefs.optBoolean("ztAutoConnect"));
            }
            editor.apply();
        } catch (JSONException ignored) {
        }
    }

    private static void writeIdentityKey(Context context, byte[] key) throws java.io.IOException {
        try {
            final KeyStore store = KeyStore.getInstance(KEYSTORE);
            store.load(null);
            SecretKey secret = (SecretKey) store.getKey(ALIAS, null);
            if (secret == null) {
                final var generator = javax.crypto.KeyGenerator.getInstance(
                        android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
                generator.init(new android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
                        android.security.keystore.KeyProperties.PURPOSE_ENCRYPT
                                | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(
                                android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build());
                secret = generator.generateKey();
            }
            final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secret);
            final byte[] ciphertext = cipher.doFinal(key);
            final byte[] iv = cipher.getIV();
            final byte[] encoded = new byte[MAGIC.length + 1 + iv.length + ciphertext.length];
            System.arraycopy(MAGIC, 0, encoded, 0, MAGIC.length);
            encoded[MAGIC.length] = (byte) ANDROID_KEYSTORE_PROTECTOR;
            System.arraycopy(iv, 0, encoded, MAGIC.length + 1, iv.length);
            System.arraycopy(ciphertext, 0, encoded, MAGIC.length + 1 + iv.length, ciphertext.length);
            final File directory = new File(context.getNoBackupFilesDir(), "core");
            if (!directory.isDirectory() && !directory.mkdirs()) {
                throw new java.io.IOException("Cannot create NectarLink identity directory");
            }
            java.nio.file.Files.write(new File(directory, "identity.key").toPath(), encoded);
        } catch (Exception failure) {
            throw new java.io.IOException("Cannot wrap NectarLink device key", failure);
        }
    }

    private static boolean startsWith(byte[] value, byte[] prefix) {
        if (value.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (value[i] != prefix[i]) return false;
        }
        return true;
    }
}
