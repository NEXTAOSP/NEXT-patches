// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

/** Validated pairing shared by the vault UI and network reconnect service. */
record CloudPairing(URL endpoint, String token, X509Certificate certificate, String fingerprint) {
    static CloudPairing parse(byte[] json, String role)
            throws JSONException, IOException, GeneralSecurityException {
        if (json.length == 0 || json.length > VaultPairingStore.MAX_JSON) {
            throw new IOException("Invalid pairing size");
        }
        final JSONObject data = new JSONObject(new String(json, StandardCharsets.UTF_8));
        if (data.getInt("version") != 1 || !role.equals(data.optString("role", "vault"))) {
            throw new IOException("Unsupported pairing");
        }
        final URL endpoint = new URL(data.getString("endpoint"));
        final String token = data.getString("token");
        final byte[] der = Base64.decode(data.getString("certificate"), Base64.DEFAULT);
        final X509Certificate certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(der));
        certificate.checkValidity();
        final String fingerprint = CloudCrypto.digest(certificate.getEncoded());
        if (!fingerprint.equals(data.getString("fingerprint"))) {
            throw new GeneralSecurityException("Pairing certificate mismatch");
        }
        new CloudHttpsTransport(endpoint, token, certificate, true);
        return new CloudPairing(endpoint, token, certificate, fingerprint);
    }
}
