// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Previews importable V2Ray/Xray outbounds without claiming full JSON support. */
final class V2RayPreview {
  private static final int MAX_BYTES = 4 * 1024 * 1024;
  private static final Set<String> KNOWN =
      Set.of(
          "log",
          "api",
          "dns",
          "stats",
          "policy",
          "routing",
          "inbounds",
          "outbounds",
          "transport",
          "reverse",
          "observatory",
          "burstObservatory",
          "metrics",
          "fakeDns");
  private static final Set<String> SUPPORTED = Set.of("vmess", "vless", "trojan", "shadowsocks");
  final int supportedOutbounds;
  final List<String> outboundNames;
  final List<String> unsupportedFields;

  private V2RayPreview(int supported, List<String> names, List<String> unsupported) {
    supportedOutbounds = supported;
    outboundNames = List.copyOf(names);
    unsupportedFields = List.copyOf(unsupported);
  }

  static V2RayPreview inspect(byte[] raw) throws IOException {
    if (raw == null || raw.length == 0 || raw.length > MAX_BYTES) {
      throw new IOException("Invalid V2Ray JSON size");
    }
    try {
      final JSONObject document = new JSONObject(new String(raw, java.nio.charset.StandardCharsets.UTF_8));
      final var unsupported = new TreeSet<String>();
      final var keys = document.keys();
      while (keys.hasNext()) {
        final String key = keys.next();
        if (!KNOWN.contains(key)) unsupported.add(key);
      }
      for (String key :
          List.of(
              "inbounds",
              "routing",
              "dns",
              "api",
              "stats",
              "policy",
              "transport",
              "reverse",
              "observatory",
              "burstObservatory",
              "metrics",
              "fakeDns",
              "log")) {
        if (document.has(key)) unsupported.add(key);
      }
      final var names = new ArrayList<String>();
      final JSONArray outbounds = document.optJSONArray("outbounds");
      if (outbounds != null) {
        for (int i = 0; i < outbounds.length(); i++) {
          final JSONObject outbound = outbounds.getJSONObject(i);
          final String tag = outbound.optString("tag", "outbound-" + (i + 1));
          final String protocol = outbound.optString("protocol", "").toLowerCase(java.util.Locale.ROOT);
          if (!SUPPORTED.contains(protocol)) {
            unsupported.add("outbounds." + tag + ".protocol");
            continue;
          }
          names.add(tag);
        }
      }
      if (names.isEmpty()) throw new IOException("No supported VMess, VLESS, Trojan or Shadowsocks outbounds");
      return new V2RayPreview(names.size(), names, new ArrayList<>(unsupported));
    } catch (JSONException invalid) {
      throw new IOException("Invalid V2Ray JSON object", invalid);
    }
  }
}
