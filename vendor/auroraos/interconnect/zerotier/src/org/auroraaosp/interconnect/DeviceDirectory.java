// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.IOException;
import java.net.InetAddress;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PublicKey;
import java.util.List;
import org.json.JSONException;

/** Publishes this phone's directory identity and lists unpaired devices. */
final class DeviceDirectory {
  static final int PRESENCE_PORT = 17894;
  private static final String ALIAS = "aurora-directory-identity-v1";
  private static final String PREFERENCES = "device-directory";

  private DeviceDirectory() {}

  static String identity(Context context) throws IOException, GeneralSecurityException {
    final KeyStore store = KeyStore.getInstance("AndroidKeyStore");
    store.load(null);
    PublicKey key = store.containsAlias(ALIAS) ? store.getCertificate(ALIAS).getPublicKey() : null;
    if (key == null) {
      final KeyPairGenerator generator =
          KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
      generator.initialize(
          new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
              .setDigests(KeyProperties.DIGEST_SHA256)
              .setKeySize(256)
              .build());
      key = generator.generateKeyPair().getPublic();
    }
    return CloudCrypto.digest(key.getEncoded());
  }

  static String defaultName() {
    final String name = Build.MODEL == null ? "" : Build.MODEL.trim();
    return name.isEmpty() || name.length() > 80 ? "Aurora phone" : name;
  }

  static String savedName(Context context) {
    return context.getSharedPreferences(PREFERENCES, 0).getString("name", defaultName());
  }

  static void saveName(Context context, String name) throws IOException {
    final String trimmed = name == null ? "" : name.trim();
    if (trimmed.isEmpty() || trimmed.length() > 80) {
      throw new IOException("Invalid device name");
    }
    for (int i = 0; i < trimmed.length(); i++) {
      if (Character.isISOControl(trimmed.charAt(i))) throw new IOException("Invalid device name");
    }
    if (!context.getSharedPreferences(PREFERENCES, 0).edit().putString("name", trimmed).commit()) {
      throw new IOException("Cannot save device name");
    }
  }

  static CloudHttpsTransport.DirectoryDevice register(
      Context context, InetAddress address, String name)
      throws IOException, JSONException, GeneralSecurityException {
    final byte[] json = new VaultPairingStore(context, VaultPairingStore.Kind.DIRECTORY_WRITE).read();
    if (json == null) throw new IOException("No directory registration pairing");
    if (address == null
        || address.isAnyLocalAddress()
        || address.isLoopbackAddress()
        || address.isMulticastAddress()
        || address.isLinkLocalAddress()) {
      throw new IOException("ZeroTier address unavailable");
    }
    saveName(context, name);
    final CloudPairing pairing = CloudPairing.parse(json, "directory-write");
    final var transport =
        new CloudHttpsTransport(pairing.endpoint(), pairing.token(), pairing.certificate(), true);
    return transport.registerDevice(
        name, address.getHostAddress(), PRESENCE_PORT, identity(context), List.of("files"));
  }

  static List<CloudHttpsTransport.DirectoryDevice> list(Context context)
      throws IOException, JSONException, GeneralSecurityException {
    byte[] json = new VaultPairingStore(context, VaultPairingStore.Kind.DIRECTORY).read();
    if (json == null) {
      json = new VaultPairingStore(context, VaultPairingStore.Kind.DIRECTORY_WRITE).read();
      if (json == null) throw new IOException("No device directory pairing");
      final CloudPairing write = CloudPairing.parse(json, "directory-write");
      // A write pairing authenticates registration, not directory reads.
      throw new IOException("Import a directory pairing to list devices");
    }
    final CloudPairing pairing = CloudPairing.parse(json, "directory");
    return new CloudHttpsTransport(pairing.endpoint(), pairing.token(), pairing.certificate(), true)
        .listDevices();
  }
}
