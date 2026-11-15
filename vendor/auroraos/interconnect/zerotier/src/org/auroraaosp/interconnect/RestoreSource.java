// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.WallpaperManager;
import android.net.Uri;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Snapshot restore identities never reach a content provider. */
final class RestoreSource {
  private static final Set<String> TYPES =
      Set.of("file", SystemPreferencesBackup.TYPE, WallpaperBackup.TYPE, AppDataArchiveBridge.TYPE);
  private static final Set<String> DESTINATIONS = Set.of("home", "lock", "both");

  private RestoreSource() {}

  static String encode(String snapshot, String type, String destination) throws IOException {
    if (!validParts(snapshot, type, destination == null ? "" : destination)) {
      throw new IOException("Invalid restore source");
    }
    final Uri.Builder builder =
        new Uri.Builder()
            .scheme("aurora-restore")
            .authority("snapshot")
            .appendEncodedPath(snapshot)
            .appendQueryParameter("type", type);
    if (WallpaperBackup.TYPE.equals(type)) {
      builder.appendQueryParameter("dest", destination);
    }
    return builder.build().toString();
  }

  static boolean valid(String value) {
    try {
      final Uri uri = parse(value);
      return validParts(snapshot(uri), type(uri), destination(uri));
    } catch (RuntimeException | IOException invalid) {
      return false;
    }
  }

  static String snapshot(String value) throws IOException {
    return snapshot(parse(value));
  }

  static String type(String value) throws IOException {
    return type(parse(value));
  }

  static int wallpaperFlags(String value) throws IOException {
    return switch (destination(parse(value))) {
      case "home" -> WallpaperManager.FLAG_SYSTEM;
      case "lock" -> WallpaperManager.FLAG_LOCK;
      case "both" -> WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;
      default -> 0;
    };
  }

  static boolean needsManualFinish(String value) throws IOException {
    final String type = type(value);
    return "file".equals(type) || AppDataArchiveBridge.TYPE.equals(type);
  }

  private static Uri parse(String value) throws IOException {
    if (value == null || value.length() > 8192) throw new IOException("Invalid restore source");
    final Uri uri = Uri.parse(value);
    final Set<String> names = new HashSet<>(uri.getQueryParameterNames());
    if (!"aurora-restore".equals(uri.getScheme())
        || !"snapshot".equals(uri.getAuthority())
        || uri.getFragment() != null
        || uri.getUserInfo() != null
        || uri.getPort() != -1
        || !names.equals(WallpaperBackup.TYPE.equals(uri.getQueryParameter("type"))
            ? Set.of("type", "dest")
            : Set.of("type"))) {
      throw new IOException("Invalid restore source");
    }
    return uri;
  }

  private static String snapshot(Uri uri) throws IOException {
    final String id = uri.getLastPathSegment();
    if (id == null || !id.matches("[a-f0-9]{64}") || !("/" + id).equals(uri.getPath())) {
      throw new IOException("Invalid restore source");
    }
    return id;
  }

  private static String type(Uri uri) {
    return uri.getQueryParameter("type");
  }

  private static String destination(Uri uri) {
    final String dest = uri.getQueryParameter("dest");
    return dest == null ? "" : dest;
  }

  private static boolean validParts(String snapshot, String type, String destination) {
    if (snapshot == null || !snapshot.matches("[a-f0-9]{64}") || type == null) return false;
    if (!TYPES.contains(type) && !MediaBackup.isMediaType(type)) return false;
    if (WallpaperBackup.TYPE.equals(type)) return DESTINATIONS.contains(destination);
    return destination.isEmpty();
  }
}
