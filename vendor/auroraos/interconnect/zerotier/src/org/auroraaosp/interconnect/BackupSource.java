// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.WallpaperManager;
import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.json.JSONException;

/** Exact allowlist for generated backups. These identifiers never reach a content provider. */
final class BackupSource {
  static final String SETTINGS = "aurora-backup:settings";
  static final String HOME = "aurora-backup:wallpaper-home";
  static final String LOCK = "aurora-backup:wallpaper-lock";

  private BackupSource() {}

  static final String APP_PREFIX = "aurora-backup:app/";

  static boolean app(String value) {
    return value != null
        && value.startsWith(APP_PREFIX)
        && validPackage(value.substring(APP_PREFIX.length()));
  }

  static boolean validPackage(String name) {
    return name != null
        && name.length() <= 255
        && name.matches("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+");
  }

  static boolean generated(String value) {
    return SETTINGS.equals(value) || HOME.equals(value) || LOCK.equals(value) || app(value);
  }

  static boolean validPlan(String value) {
    return value != null
        && value.length() <= 8192
        && (generated(value)
            || MediaBackupSchedule.validSource(value)
            || "content".equals(Uri.parse(value).getScheme()));
  }

  static boolean valid(String value) {
    return validPlan(value) || RestoreSource.valid(value);
  }

  static boolean consistentType(String uri, String type) {
    if (type == null || type.length() > 128) return false;
    try {
      if (RestoreSource.valid(uri)) return type.isEmpty();
      if (type.isEmpty()) return true;
      if (generated(uri) || MediaBackupSchedule.validSource(uri)) return type.equals(type(uri));
      if ("content".equals(Uri.parse(uri).getScheme())) {
        return "file".equals(type)
            || WallpaperBackup.TYPE.equals(type)
            || MediaBackup.isMediaType(type);
      }
      return false;
    } catch (IOException | RuntimeException invalid) {
      return false;
    }
  }

  static String type(String value) throws IOException {
    if (RestoreSource.valid(value)) return RestoreSource.type(value);
    if (MediaBackupSchedule.validSource(value))
      return MediaBackup.snapshotType(Uri.parse(value).getQueryParameter("mime"));
    if (SETTINGS.equals(value)) return SystemPreferencesBackup.TYPE;
    if (HOME.equals(value) || LOCK.equals(value)) return WallpaperBackup.TYPE;
    if (app(value)) return AppDataArchiveBridge.TYPE;
    if ("content".equals(Uri.parse(value).getScheme())) return "file";
    throw new IOException("Unsupported backup source");
  }

  static String snapshotType(String uri, String stored) throws IOException {
    return stored == null || stored.isEmpty() ? type(uri) : stored;
  }

  static InputStream open(Context context, TransferQueue queue, TransferQueue.Task task)
      throws IOException {
    if (MediaBackupSchedule.validSource(task.uri()))
      return MediaBackupSchedule.open(context, task.uri());
    if (!generated(task.uri())) {
      final InputStream stream =
          context.getContentResolver().openInputStream(Uri.parse(task.uri()));
      if (stream == null) throw new FileNotFoundException("Source unavailable");
      return stream;
    }
    File captured = queue.generatedSource(context, task, null);
    if (captured == null) {
      // Capture before network I/O, once per task. Retries use the same bytes and publication
      // request even if settings or wallpaper change while a server response is lost.
      final File candidate = capture(context, task.uri());
      try {
        captured = queue.generatedSource(context, task, candidate);
      } finally {
        candidate.delete();
      }
    }
    return new FileInputStream(captured);
  }

  private static File capture(Context context, String source) throws IOException {
    if (app(source)) {
      final String pkg = source.substring(APP_PREFIX.length());
      final var bridge = new AppDataArchiveBridge(context);
      final var record = bridge.backup(pkg, "");
      final var manager =
          context.getSystemService(android.app.appbackup.AppDataBackupRestoreManager.class);
      if (manager == null) throw new IOException("Application backup service unavailable");
      final var descriptor = manager.openBackup(record.getId());
      if (descriptor == null) throw new java.io.FileNotFoundException("Archive unavailable");
      final File candidate =
          File.createTempFile("app-capture-", ".vbak", context.getCacheDir());
      try (var input = new android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor);
          var output = new FileOutputStream(candidate)) {
        final byte[] buffer = new byte[64 * 1024];
        long total = 0;
        int size;
        while ((size = input.read(buffer)) > 0) {
          total += size;
          if (total > AppDataArchiveBridge.MAX_BYTES) {
            throw new IOException("Application archive too large");
          }
          output.write(buffer, 0, size);
        }
        output.getFD().sync();
      } catch (IOException | RuntimeException failure) {
        candidate.delete();
        throw failure;
      }
      return candidate;
    }
    if (SETTINGS.equals(source)) {
      final byte[] bytes;
      try {
        bytes = SystemPreferencesBackup.exportPreferences(context.getContentResolver());
        SystemPreferencesBackup.parse(bytes);
      } catch (JSONException malformed) {
        throw new IOException("Cannot capture system preferences", malformed);
      }
      final File candidate =
          File.createTempFile("settings-capture-", ".tmp", context.getCacheDir());
      try {
        try (var output = new FileOutputStream(candidate)) {
          output.write(bytes);
          output.getFD().sync();
        }
        return candidate;
      } catch (IOException | RuntimeException failure) {
        candidate.delete();
        throw failure;
      }
    }
    final File candidate;
    try {
      candidate =
          WallpaperBackup.capture(
              context,
              HOME.equals(source) ? WallpaperManager.FLAG_SYSTEM : WallpaperManager.FLAG_LOCK);
    } catch (UnsupportedOperationException liveWallpaper) {
      final var missing = new FileNotFoundException("Live wallpaper needs component backup");
      missing.initCause(liveWallpaper);
      throw missing;
    }
    if (candidate == null) throw new FileNotFoundException("No static wallpaper available");
    try (var output = new FileOutputStream(candidate, true)) {
      output.getFD().sync();
    } catch (IOException failure) {
      candidate.delete();
      throw failure;
    }
    return candidate;
  }

  static File stagedFile(Context context, String taskId) {
    if (!taskId.matches("[a-f0-9-]{36}")) throw new IllegalArgumentException("Invalid task ID");
    return new File(context.getNoBackupFilesDir(), "transfer-" + taskId + ".source");
  }
}
