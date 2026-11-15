// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.Manifest;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.FileNotFoundException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;

/** Incremental, user-enabled primary-volume photo/video backup. Receipts survive queue pruning. */
final class MediaBackupSchedule {
  private static final String PREFERENCES = "media-backup-schedule";
  private static final String[] PROJECTION = {"_id", "_display_name", "mime_type", "_size",
      "date_modified", "generation_modified"};
  private static final int PAGE = 64;
  private static final long INTERVAL = 24 * 60 * 60 * 1000L;

  private static final class Ledger extends SQLiteOpenHelper {
    Ledger(Context context) { super(context, "media-backup-receipts.db", null, 1); }
    @Override public void onCreate(SQLiteDatabase db) {
      db.execSQL("CREATE TABLE receipts (source TEXT PRIMARY KEY, task TEXT NOT NULL UNIQUE, "
          + "name TEXT NOT NULL, state TEXT NOT NULL CHECK(state IN ('reserved','complete','cancelled')))");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
      throw new IllegalStateException("Unsupported media receipt schema");
    }
  }

  static boolean hasPermission(Context context) {
    return context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        && context.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
  }

  static boolean enabled(Context context) {
    return context.getSharedPreferences(PREFERENCES, 0).getBoolean("enabled", false);
  }

  static void checkProfile(Context context, String profile) throws IOException {
    final String saved = context.getSharedPreferences(PREFERENCES, 0).getString("profile", "");
    if (!saved.isEmpty() && !saved.equals(profile))
      throw new IOException("Forget the previous media backup before changing destination");
  }

  static void enable(Context context) throws Exception {
    synchronized (TransferQueue.LOCK) {
      if (!hasPermission(context)) throw new IOException("Full photo and video access is required");
      final String profile = TransferProfile.read(context).identity;
      final var preferences = context.getSharedPreferences(PREFERENCES, 0);
      final String old = preferences.getString("profile", "");
      if (!old.isEmpty() && !old.equals(profile))
        throw new IOException("Forget the previous media backup before changing destination");
      if (!preferences.edit().putString("profile", profile).putBoolean("enabled", true)
          .putLong("next", 0).commit()) throw new IOException("Cannot save media schedule");
    }
  }

  static void disable(Context context) throws IOException {
    synchronized (TransferQueue.LOCK) {
      if (!context.getSharedPreferences(PREFERENCES, 0).edit().putBoolean("enabled", false).commit())
        throw new IOException("Cannot pause media schedule");
    }
  }

  static void forget(Context context) throws IOException {
    synchronized (TransferQueue.LOCK) {
      if (!context.getSharedPreferences(PREFERENCES, 0).edit().clear().commit())
        throw new IOException("Cannot forget media schedule");
      // Pending queue cancellation is owned by TransferJobService.forget().
      try (Ledger helper = new Ledger(context)) {
        helper.getWritableDatabase().delete("receipts", null, null);
      }
    }
  }

  static boolean validSource(String source) {
    if (source == null || source.length() > 8192) return false;
    try {
      final Uri uri = Uri.parse(source);
      return "aurora-media".equals(uri.getScheme())
          && "external_primary".equals(uri.getAuthority())
          && uri.getFragment() == null && uri.getPath().matches("/[1-9][0-9]{0,18}")
          && Long.parseLong(uri.getLastPathSegment()) > 0
          && uri.getQueryParameterNames().equals(java.util.Set.of("generation", "size", "modified", "mime", "version"))
          && Long.parseLong(uri.getQueryParameter("generation")) >= 0
          && Long.parseLong(uri.getQueryParameter("size")) >= 0
          && Long.parseLong(uri.getQueryParameter("modified")) >= 0
          && MediaBackup.isMediaType("media:" + uri.getQueryParameter("mime"))
          && uri.getQueryParameter("version") != null
          && !uri.getQueryParameter("version").isEmpty();
    } catch (RuntimeException invalid) { return false; }
  }

  private static Uri content(Uri source) {
    return ContentUris.withAppendedId(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
        Long.parseLong(source.getLastPathSegment()));
  }

  private static void verify(Context context, Uri source) throws IOException {
    if (!hasPermission(context) || !MediaStore.getVersion(context, MediaStore.VOLUME_EXTERNAL_PRIMARY)
        .equals(source.getQueryParameter("version")))
      throw new FileNotFoundException("Media access or volume identity changed");
    try (var cursor = context.getContentResolver().query(content(source), PROJECTION,
        "is_pending=0 AND is_trashed=0", null, null)) {
      if (cursor == null || !cursor.moveToFirst()
          || !source.getQueryParameter("mime").equals(cursor.getString(2))
          || Long.parseLong(source.getQueryParameter("size")) != cursor.getLong(3)
          || Long.parseLong(source.getQueryParameter("modified")) != cursor.getLong(4)
          || Long.parseLong(source.getQueryParameter("generation")) != cursor.getLong(5))
        throw new FileNotFoundException("Media changed since it was queued");
    }
  }

  static InputStream open(Context context, String value) throws IOException {
    if (!validSource(value)) throw new IOException("Invalid media source");
    final Uri source = Uri.parse(value);
    verify(context, source);
    final InputStream stream = context.getContentResolver().openInputStream(content(source));
    if (stream == null) throw new FileNotFoundException("Media unavailable");
    return new FilterInputStream(stream) {
      private long count;
      private boolean verified;
      private int check(int length) throws IOException {
        if (length > 0) {
          count += length;
          if (count > Long.parseLong(source.getQueryParameter("size")))
            throw new FileNotFoundException("Media size changed during upload");
        }
        if (length < 0 && !verified) {
          if (count != Long.parseLong(source.getQueryParameter("size")))
            throw new FileNotFoundException("Media size changed during upload");
          verify(context, source);
          verified = true;
        }
        return length;
      }
      @Override public int read(byte[] bytes, int offset, int length) throws IOException {
        return check(in.read(bytes, offset, length));
      }
      @Override public int read() throws IOException {
        int value = in.read(); check(value < 0 ? -1 : 1); return value;
      }
      @Override public long skip(long count) throws IOException { return 0; }
      @Override public boolean markSupported() { return false; }
      @Override public synchronized void reset() throws IOException { throw new IOException("Reset unavailable"); }
    };
  }

  static void recordFinished(Context context, List<TransferQueue.Task> tasks) throws IOException {
    try (Ledger helper = new Ledger(context)) {
      final SQLiteDatabase db = helper.getWritableDatabase();
      db.beginTransaction();
      try {
        for (var task : tasks) {
          if (!validSource(task.uri()) || !(task.state().equals("complete") || task.state().equals("cancelled"))) continue;
          final ContentValues values = new ContentValues();
          values.put("state", task.state());
          db.update("receipts", values, "source=? AND task=?", new String[]{task.uri(), task.id()});
        }
        db.setTransactionSuccessful();
      } finally { db.endTransaction(); }
    }
  }

  static void scan(Context context, TransferQueue queue) throws IOException {
    synchronized (TransferQueue.LOCK) {
      if (!enabled(context)) return;
      // Retain the opt-in and receipts when permission is revoked; never request permission in a job.
      if (!hasPermission(context)) return;
      final var preferences = context.getSharedPreferences(PREFERENCES, 0);
      final TransferProfile profile;
      try { profile = TransferProfile.read(context); }
      catch (Exception missing) { throw new IOException("Media destination unavailable", missing); }
      if (!profile.identity.equals(preferences.getString("profile", "")))
        throw new IOException("Media destination changed");
      queue.clearMediaFinished(context);
      final long now = System.currentTimeMillis();
      if (now < preferences.getLong("next", 0)) return;
      final String version = MediaStore.getVersion(context, MediaStore.VOLUME_EXTERNAL_PRIMARY);
      long anchor = version.equals(preferences.getString("version", "")) ? preferences.getLong("anchor", 0) : 0;
      final android.os.Bundle query = new android.os.Bundle();
      query.putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,
          "_id>? AND media_type IN (1,3) AND is_pending=0 AND is_trashed=0");
      query.putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
          new String[]{Long.toString(anchor)});
      query.putStringArray(android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS, new String[]{"_id"});
      query.putInt(android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION,
          android.content.ContentResolver.QUERY_SORT_DIRECTION_ASCENDING);
      query.putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, PAGE);
      try (Ledger helper = new Ledger(context);
          var cursor = context.getContentResolver().query(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
              PROJECTION, query, null)) {
        if (cursor == null) throw new IOException("Cannot scan media");
        final SQLiteDatabase db = helper.getWritableDatabase();
        int read = 0;
        boolean full = false;
        while (read < PAGE && cursor.moveToNext()) {
          read++;
          final long id = cursor.getLong(0);
          if (id <= anchor) throw new IOException("Media provider ignored scan ordering");
          final String mime = cursor.getString(2);
          if (mime == null || !MediaBackup.isMediaType("media:" + mime)) { anchor = id; continue; }
          final String source = new Uri.Builder().scheme("aurora-media").authority("external_primary")
              .appendPath(Long.toString(id)).appendQueryParameter("mime", mime)
              .appendQueryParameter("size", Long.toString(cursor.getLong(3)))
              .appendQueryParameter("modified", Long.toString(cursor.getLong(4)))
              .appendQueryParameter("generation", Long.toString(cursor.getLong(5)))
              .appendQueryParameter("version", version).build().toString();
          if (!validSource(source)) throw new IOException("Invalid media metadata");
          String task = null;
          String name = null;
          boolean done = false;
          try (var entry = db.query("receipts", new String[]{"task", "name", "state"}, "source=?",
              new String[]{source}, null, null, null)) {
            if (entry.moveToFirst()) {
              task = entry.getString(0); name = entry.getString(1); done = !entry.getString(2).equals("reserved");
            }
          }
          if (!done) {
            if (task == null) {
              task = UUID.randomUUID().toString();
              name = cursor.isNull(1) ? "Media" : cursor.getString(1);
              if (name.isEmpty()) name = "Media";
              if (name.length() > 255) name = name.substring(0, 255);
              final ContentValues values = new ContentValues();
              values.put("source", source); values.put("task", task); values.put("name", name); values.put("state", "reserved");
              db.insertOrThrow("receipts", null, values);
            }
            if (!queue.enqueueMedia(task, profile.identity, source, name)) { full = true; break; }
          }
          anchor = id;
        }
        if (!preferences.edit().putString("version", version).putLong("anchor", !full && read < PAGE ? 0 : anchor)
            .putLong("next", !full && read < PAGE ? now + INTERVAL : 0).commit())
          throw new IOException("Cannot save media scan position");
      }
    }
  }
}
