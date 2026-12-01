// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Private, per-user imported proxy profiles and the package policy journal. */
final class ProxyStore {
  static final String IMPORT_TOOL = "/system_ext/bin/aurora-config-import";
  static final String POLICY_TOOL = "/system_ext/bin/aurora-proxy-policy";
  static final String CORE = "/system_ext/bin/aurora-mihomo";
  private final File root;
  private final AtomicFile catalog;
  private final AtomicFile policy;

  record Profile(String id, String name, String kind) {}

  ProxyStore(Context context) {
    root = new File(context.getNoBackupFilesDir(), "proxy");
    catalog = new AtomicFile(new File(root, "profiles.json"));
    policy = new AtomicFile(new File(root, "policy.json"));
  }

  File directory() {
    return root;
  }

  List<Profile> list() throws IOException {
    try {
      final JSONObject json = read(catalog, "{\"version\":1,\"active\":\"\",\"profiles\":[]}");
      final JSONArray entries = json.getJSONArray("profiles");
      final var profiles = new ArrayList<Profile>();
      for (int i = 0; i < entries.length(); i++) {
        final JSONObject entry = entries.getJSONObject(i);
        profiles.add(new Profile(entry.getString("id"), entry.getString("name"), entry.getString("kind")));
      }
      return List.copyOf(profiles);
    } catch (JSONException invalid) {
      throw new IOException("Invalid proxy catalog", invalid);
    }
  }

  String activeId() throws IOException {
    try {
      return read(catalog, "{\"version\":1,\"active\":\"\",\"profiles\":[]}").optString("active", "");
    } catch (JSONException invalid) {
      throw new IOException("Invalid proxy catalog", invalid);
    }
  }

  synchronized Profile save(String name, String kind, byte[] raw) throws IOException {
    if (raw.length == 0 || raw.length > 4 * 1024 * 1024) throw new IOException("Invalid profile size");
    if (name == null || name.isEmpty() || name.length() > 80) throw new IOException("Invalid profile name");
    if (!root.isDirectory() && !root.mkdirs()) throw new IOException("Cannot create proxy store");
    final String id = UUID.randomUUID().toString();
    final File file = new File(root, id + ".src");
    final AtomicFile stored = new AtomicFile(file);
    final FileOutputStream output = stored.startWrite();
    try {
      output.write(raw);
      stored.finishWrite(output);
    } catch (IOException error) {
      stored.failWrite(output);
      throw error;
    }
    try {
      final JSONObject json = read(catalog, "{\"version\":1,\"active\":\"\",\"profiles\":[]}");
      json.getJSONArray("profiles")
          .put(new JSONObject().put("id", id).put("name", name).put("kind", kind));
      write(catalog, json);
      return new Profile(id, name, kind);
    } catch (JSONException invalid) {
      file.delete();
      throw new IOException("Cannot update proxy catalog", invalid);
    }
  }

  synchronized void setActive(String id) throws IOException {
    try {
      final JSONObject json = read(catalog, "{\"version\":1,\"active\":\"\",\"profiles\":[]}");
      final JSONArray entries = json.getJSONArray("profiles");
      boolean found = false;
      for (int i = 0; i < entries.length(); i++) {
        if (id.equals(entries.getJSONObject(i).getString("id"))) found = true;
      }
      if (!found) throw new IOException("Unknown proxy configuration");
      json.put("active", id);
      write(catalog, json);
    } catch (JSONException invalid) {
      throw new IOException("Cannot activate proxy configuration", invalid);
    }
  }

  File source(String id) throws IOException {
    if (!id.matches("[a-f0-9-]{36}")) throw new IOException("Invalid profile id");
    final File file = new File(root, id + ".src");
    if (!file.isFile()) throw new IOException("Proxy configuration missing");
    return file;
  }

  ProxyPolicy policy() throws IOException {
    if (!policy.getBaseFile().isFile()) return ProxyPolicy.parse(
        "{\"version\":1,\"mode\":\"default-direct\",\"packages\":[]}".getBytes(StandardCharsets.UTF_8));
    try (var input = policy.openRead()) {
      return ProxyPolicy.parse(input.readNBytes(ProxyPolicy.MAX_BYTES + 1));
    }
  }

  synchronized void savePolicy(ProxyPolicy value) throws IOException {
    if (!root.isDirectory() && !root.mkdirs()) throw new IOException("Cannot create proxy store");
    try {
      write(policy, new JSONObject(new String(value.encode(), StandardCharsets.UTF_8)));
    } catch (JSONException invalid) {
      throw new IOException("Cannot encode proxy policy", invalid);
    }
  }

  private JSONObject read(AtomicFile file, String fallback) throws IOException, JSONException {
    if (!file.getBaseFile().isFile()) return new JSONObject(fallback);
    try (var input = file.openRead()) {
      return new JSONObject(new String(input.readNBytes(256 * 1024 + 1), StandardCharsets.UTF_8));
    }
  }

  private void write(AtomicFile file, JSONObject json) throws IOException {
    final byte[] raw = json.toString().getBytes(StandardCharsets.UTF_8);
    final FileOutputStream output = file.startWrite();
    try {
      output.write(raw);
      file.finishWrite(output);
    } catch (IOException error) {
      file.failWrite(output);
      throw error;
    }
  }
}
