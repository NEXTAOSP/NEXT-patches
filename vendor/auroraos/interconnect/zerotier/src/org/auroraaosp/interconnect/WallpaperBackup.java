// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.BitmapFactory;

import org.json.JSONException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;

final class WallpaperBackup {
    static final String TYPE = "static-wallpaper";
    static final int MAX_BYTES = 64 * 1024 * 1024;

    private WallpaperBackup() {}

    /** Copies the current static wallpaper without holding its descriptor during network I/O. */
    static File capture(Context context, int source) throws IOException {
        if (source != WallpaperManager.FLAG_SYSTEM && source != WallpaperManager.FLAG_LOCK) {
            throw new IllegalArgumentException("Invalid wallpaper source");
        }
        final WallpaperManager manager = WallpaperManager.getInstance(context);
        if (manager.getWallpaperInfo(source) != null) {
            throw new UnsupportedOperationException("Live wallpaper requires component backup");
        }
        android.os.ParcelFileDescriptor descriptor = manager.getWallpaperFile(source);
        if (descriptor == null && source == WallpaperManager.FLAG_LOCK) {
            // No separate lock image: lock screen follows the home wallpaper.
            if (manager.getWallpaperInfo(WallpaperManager.FLAG_SYSTEM) != null) {
                throw new UnsupportedOperationException("Lock screen follows a live wallpaper");
            }
            descriptor = manager.getWallpaperFile(WallpaperManager.FLAG_SYSTEM);
        }
        if (descriptor == null) return null;
        File image = null;
        try (var input = new android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor)) {
            image = File.createTempFile("wallpaper-backup-", ".tmp", context.getCacheDir());
            try (var output = new FileOutputStream(image)) {
                final byte[] buffer = new byte[64 * 1024];
                int count;
                long length = 0;
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new java.io.InterruptedIOException("Wallpaper backup cancelled");
                    }
                    length += count;
                    if (length > MAX_BYTES) throw new IOException("Wallpaper exceeds 64 MiB");
                    output.write(buffer, 0, count);
                }
            }
            validateImage(image);
            return image;
        } catch (IOException | RuntimeException | Error error) {
            if (image != null) image.delete();
            throw error;
        }
    }

    private static void validateImage(File image) throws IOException {
        if (image.length() <= 0 || image.length() > MAX_BYTES) {
            throw new IOException("Invalid wallpaper image size");
        }
        final var options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(image.getAbsolutePath(), options);
        if (options.outWidth <= 0 || options.outHeight <= 0
                || (long) options.outWidth * options.outHeight > 64_000_000) {
            throw new IOException("Unsupported wallpaper image dimensions");
        }
    }

    static void restore(Context context, CloudSnapshot snapshot, String id, int destination)
            throws IOException, JSONException, GeneralSecurityException {
        if (destination != WallpaperManager.FLAG_SYSTEM && destination != WallpaperManager.FLAG_LOCK
                && destination != (WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK)) {
            throw new IllegalArgumentException("Invalid wallpaper destination");
        }
        final WallpaperManager manager = WallpaperManager.getInstance(context);
        if (!manager.isWallpaperSupported() || !manager.isSetWallpaperAllowed()) {
            throw new IOException("Wallpaper changes are unavailable");
        }
        final File image = snapshot.restoreToFile(id, context.getCacheDir());
        try {
            restore(context, image, destination);
        } finally {
            image.delete();
        }
    }

    static void restore(Context context, File image, int destination) throws IOException {
        if (destination != WallpaperManager.FLAG_SYSTEM && destination != WallpaperManager.FLAG_LOCK
                && destination != (WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK)) {
            throw new IllegalArgumentException("Invalid wallpaper destination");
        }
        final WallpaperManager manager = WallpaperManager.getInstance(context);
        if (!manager.isWallpaperSupported() || !manager.isSetWallpaperAllowed()) {
            throw new IOException("Wallpaper changes are unavailable");
        }
        validateImage(image);
        try (var input = new FileInputStream(image)) {
            if (manager.setStream(input, null, false, destination) == 0) {
                throw new IOException("Could not set wallpaper");
            }
        }
    }
}
