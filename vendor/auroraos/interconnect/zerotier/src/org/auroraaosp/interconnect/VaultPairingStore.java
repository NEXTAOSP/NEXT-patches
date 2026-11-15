// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores the confirmed server pairing under an app-scoped Android Keystore key. */
final class VaultPairingStore {
    enum Kind {
        VAULT("vault-pairing", "aurora-vault-pairing-v1"),
        DIRECTORY("vault-directory", "aurora-vault-directory-v1"),
        DIRECTORY_WRITE("vault-directory-write", "aurora-vault-directory-write-v1"),
        TRANSFERS("vault-transfers", "aurora-vault-transfers-v1");

        final String file;
        final String alias;

        Kind(String file, String alias) {
            this.file = file;
            this.alias = alias;
        }
    }
    static final int MAX_JSON = 65_536;
    private static final int IV_SIZE = 12;
    private static final int TAG_SIZE = 16;
    private final AtomicFile mFile;
    private final String mAlias;

    VaultPairingStore(Context context) {
        this(context, Kind.VAULT);
    }

    VaultPairingStore(Context context, Kind kind) {
        mFile = new AtomicFile(new File(context.getNoBackupFilesDir(), kind.file));
        mAlias = kind.alias;
    }

    synchronized byte[] read() throws IOException, GeneralSecurityException {
        if (!mFile.getBaseFile().exists()) return null;
        final byte[] buffer = new byte[MAX_JSON + IV_SIZE + TAG_SIZE + 1];
        final int length;
        try (var input = mFile.openRead()) {
            length = CloudSnapshot.readBlock(input, buffer, buffer.length);
        }
        if (length <= IV_SIZE + TAG_SIZE || length == buffer.length) {
            throw new IOException("Invalid saved vault pairing");
        }
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        final SecretKey key = (SecretKey) keyStore().getKey(mAlias, null);
        if (key == null) throw new GeneralSecurityException("Vault pairing key missing");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, buffer, 0, IV_SIZE));
        return cipher.doFinal(buffer, IV_SIZE, length - IV_SIZE);
    }

    synchronized void save(byte[] json) throws IOException, GeneralSecurityException {
        if (json.length == 0 || json.length > MAX_JSON) throw new IOException("Invalid pairing size");
        SecretKey key = (SecretKey) keyStore().getKey(mAlias, null);
        if (key == null) {
            final KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(mAlias,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build());
            key = generator.generateKey();
        }
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        final byte[] iv = cipher.getIV();
        if (iv.length != IV_SIZE) throw new GeneralSecurityException("Invalid pairing nonce");
        final byte[] encrypted = cipher.doFinal(json);
        FileOutputStream stream = mFile.startWrite();
        try {
            stream.write(iv);
            stream.write(encrypted);
            mFile.finishWrite(stream);
        } catch (IOException error) {
            mFile.failWrite(stream);
            throw error;
        }
    }

    synchronized void forget() throws IOException, GeneralSecurityException {
        keyStore().deleteEntry(mAlias);
        mFile.delete();
    }

    private static KeyStore keyStore() throws IOException, GeneralSecurityException {
        final KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        return store;
    }
}
