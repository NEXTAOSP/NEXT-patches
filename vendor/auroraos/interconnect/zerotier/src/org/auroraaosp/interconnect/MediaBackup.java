// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.IOException;
import java.security.GeneralSecurityException;
import org.json.JSONException;

final class MediaBackup {
  private static final String TYPE_PREFIX = "media:";

  private MediaBackup() {}

  static String snapshotType(String mime) throws IOException {
    if (mime == null || !isMediaType(TYPE_PREFIX + mime)) {
      throw new IOException("Unsupported media type");
    }
    return TYPE_PREFIX + mime;
  }

  static boolean isMediaType(String type) {
    return type.matches("media:(image|video)/[a-zA-Z0-9][a-zA-Z0-9.+_-]{0,99}");
  }

  static void restore(
      android.content.Context context, CloudSnapshot snapshot, String id, String name, String type)
      throws IOException, JSONException, GeneralSecurityException {
    if (!isMediaType(type)) throw new IOException("Invalid media type");
    final java.io.File staged = snapshot.restoreToFile(id, context.getCacheDir());
    try {
      publish(context, staged, name, type);
    } finally {
      staged.delete();
    }
  }

  static void publish(android.content.Context context, java.io.File staged, String name, String type)
      throws IOException {
    publish(context.getContentResolver(), staged, name, type);
  }

  private static void publish(
      ContentResolver resolver, java.io.File staged, String name, String type) throws IOException {
    final String mime = type.substring(TYPE_PREFIX.length());
    final boolean video = mime.startsWith("video/");
    final Uri collection =
        video
            ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    final String safeName = name.replaceAll("[/\\\\\\p{Cntrl}]", "_");
    final String displayName =
        safeName.isBlank() || safeName.startsWith(".") ? "Restored media" : safeName;
    final String relDir =
        (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES) + "/Aurora";
    final String[] projection =
        new String[] {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE};
    final String selection =
        MediaStore.MediaColumns.DISPLAY_NAME
            + " = ? AND ("
            + MediaStore.MediaColumns.RELATIVE_PATH
            + " = ? OR "
            + MediaStore.MediaColumns.RELATIVE_PATH
            + " = ?)";
    final String[] selectionArgs = new String[] {displayName, relDir, relDir + "/"};
    try (var cursor = resolver.query(collection, projection, selection, selectionArgs, null)) {
      if (cursor != null) {
        final int sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE);
        while (cursor.moveToNext()) {
          if (sizeIdx >= 0 && cursor.getLong(sizeIdx) == staged.length()) {
            return;
          }
        }
      }
    }
    final ContentValues values = new ContentValues();
    values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
    values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
    values.put(MediaStore.MediaColumns.RELATIVE_PATH, relDir);
    values.put(MediaStore.MediaColumns.IS_PENDING, 1);
    final Uri target = resolver.insert(collection, values);
    if (target == null) throw new IOException("Cannot create media item");
    try {
      try (var output = resolver.openOutputStream(target, "w")) {
        if (output == null) throw new IOException("Cannot open new media item");
        try (var input = new java.io.FileInputStream(staged)) {
          final byte[] buffer = new byte[64 * 1024];
          int size;
          while ((size = CloudSnapshot.readBlock(input, buffer, buffer.length)) != 0) {
            output.write(buffer, 0, size);
          }
        }
      }
      values.clear();
      values.put(MediaStore.MediaColumns.IS_PENDING, 0);
      if (resolver.update(target, values, null, null) != 1) {
        throw new IOException("Cannot publish restored media");
      }
    } catch (IOException | RuntimeException error) {
      try {
        resolver.delete(target, null, null);
      } catch (RuntimeException cleanup) {
        error.addSuppressed(cleanup);
      }
      throw error;
    }
  }
}
