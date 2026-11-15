// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import android.util.Base64;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import org.json.JSONException;
import org.json.JSONObject;

/** Encrypted at rest by VaultPairingStore; never included in task status or logs. */
final class TransferProfile {
    private final byte[] encoded;
    final CloudPairing pairing;
    final boolean zeroTier;
    private final String recoveryKey;
    final String identity;

    private TransferProfile(byte[] encoded) throws IOException, JSONException, GeneralSecurityException {
        final JSONObject json = new JSONObject(new String(encoded, StandardCharsets.UTF_8));
        pairing = CloudPairing.parse(json.getJSONObject("pairing").toString()
                .getBytes(StandardCharsets.UTF_8), "vault");
        if (json.getInt("version") != 1 || !(json.get("zerotier") instanceof Boolean)) {
            throw new IOException("Unsupported transfer profile");
        }
        zeroTier = json.getBoolean("zerotier");
        recoveryKey = json.getString("recovery_key");
        if (!recoveryKey.matches("[a-f0-9]{64}")) throw new IOException("Invalid recovery key");
        // Include token and key changes, not just the certificate: a queued upload must
        // never silently switch authorization, recovery key or transport after editing.
        this.encoded = encoded.clone();
        identity = CloudCrypto.digest(encoded);
    }

    static TransferProfile create(URL endpoint, String token, String recoveryKey,
            X509Certificate certificate, boolean zeroTier)
            throws IOException, JSONException, GeneralSecurityException {
        final JSONObject pairing = new JSONObject().put("version", 1).put("role", "vault")
                .put("endpoint", endpoint.toString()).put("token", token)
                .put("certificate", Base64.encodeToString(certificate.getEncoded(), Base64.NO_WRAP))
                .put("fingerprint", CloudCrypto.digest(certificate.getEncoded()));
        return new TransferProfile(new JSONObject().put("version", 1).put("pairing", pairing)
                .put("zerotier", zeroTier).put("recovery_key", recoveryKey.toLowerCase(java.util.Locale.ROOT))
                .toString().getBytes(StandardCharsets.UTF_8));
    }

    static TransferProfile read(Context context) throws IOException, JSONException, GeneralSecurityException {
        final byte[] stored = new VaultPairingStore(context, VaultPairingStore.Kind.TRANSFERS).read();
        if (stored == null) throw new IOException("No transfer profile");
        return new TransferProfile(stored);
    }

    void save(Context context) throws IOException, GeneralSecurityException {
        new VaultPairingStore(context, VaultPairingStore.Kind.TRANSFERS).save(encoded);
    }

    CloudSnapshot client(Context context) throws IOException, GeneralSecurityException, JSONException {
        CloudHttpsTransport.DirectoryRoute route = null;
        if (zeroTier) {
            final byte[] directory = new VaultPairingStore(context, VaultPairingStore.Kind.DIRECTORY).read();
            if (directory != null) {
                final CloudPairing bootstrap = CloudPairing.parse(directory, "directory");
                route = new CloudHttpsTransport(bootstrap.endpoint(), bootstrap.token(),
                        bootstrap.certificate(), true).findBackupDevice(pairing.fingerprint());
                // No downgrade to an unverified directory result. Direct endpoint is
                // used only when a directory was never configured for this device.
                if (route == null) throw new IOException("Paired backup device unavailable");
            }
        }
        final byte[] key = new byte[32];
        try {
            for (int i = 0; i < key.length; i++) {
                key[i] = (byte) Integer.parseInt(recoveryKey.substring(i * 2, i * 2 + 2), 16);
            }
            return new CloudSnapshot(new CloudHttpsTransport(pairing.endpoint(), pairing.token(),
                    pairing.certificate(), zeroTier, route), new CloudCrypto(key));
        } finally { Arrays.fill(key, (byte) 0); }
    }
}
