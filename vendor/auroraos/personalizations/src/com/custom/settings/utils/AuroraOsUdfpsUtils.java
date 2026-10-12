/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.net.Uri;
import android.util.Log;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class AuroraOsUdfpsUtils {
    private static final String TAG = "AuroraOsUdfpsUtils";
    private static final int BUFFER_SIZE = 8192;
    private static final int TARGET_SIZE = 512;
    private static final long MAX_FILE_SIZE = 2 * 1024 * 1024;

    private AuroraOsUdfpsUtils() {}

    public static String saveCustomIcon(Context context, Uri imgUri) {
        InputStream inputStream = null;
        FileOutputStream outputStream = null;

        try {
            inputStream = openUri(context, imgUri);
            if (inputStream == null) {
                Log.e(TAG, "Failed to open image URI");
                return null;
            }

            String extension = extensionForUri(context, imgUri);
            boolean isAnimated = ".gif".equalsIgnoreCase(extension)
                    || ".webp".equalsIgnoreCase(extension);

            String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            String imageFileName = "UDFPS_CUSTOM_ICON_" + timeStamp + extension;

            File directory = new File("/sdcard/AuroraOS/udfps_custom_icon");
            if (!directory.exists() && !directory.mkdirs()) {
                Log.e(TAG, "Failed to create directory: " + directory);
                return null;
            }

            deleteOldIcons(directory);
            File outputFile = new File(directory, imageFileName);

            if (isAnimated) {
                outputStream = new FileOutputStream(outputFile);
                copyStream(inputStream, outputStream);
            } else {
                Bitmap bitmap = null;
                try {
                    bitmap = BitmapFactory.decodeStream(inputStream);
                    if (bitmap == null) {
                        return null;
                    }
                    bitmap = cropCircle(bitmap);
                    if (bitmap == null) {
                        return null;
                    }
                    outputStream = new FileOutputStream(outputFile);
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 90, outputStream)) {
                        return null;
                    }
                } finally {
                    if (bitmap != null && !bitmap.isRecycled()) {
                        bitmap.recycle();
                    }
                }
            }

            return outputFile.getAbsolutePath();
        } catch (Exception e) {
            Log.e(TAG, "Error saving UDFPS icon", e);
            return null;
        } finally {
            closeQuietly(inputStream);
            closeQuietly(outputStream);
        }
    }

    private static Bitmap cropCircle(Bitmap source) {
        if (source == null) {
            return null;
        }

        int size = Math.min(source.getWidth(), source.getHeight());
        Bitmap scaled = source;
        if (size > TARGET_SIZE) {
            scaled = Bitmap.createScaledBitmap(source, TARGET_SIZE, TARGET_SIZE, true);
            size = TARGET_SIZE;
        }

        Bitmap output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(
                scaled,
                (size - scaled.getWidth()) / 2f,
                (size - scaled.getHeight()) / 2f,
                paint);

        if (scaled != source && !scaled.isRecycled()) {
            scaled.recycle();
        }
        return output;
    }

    private static InputStream openUri(Context context, Uri imgUri) throws IOException {
        if (imgUri.toString().startsWith("content://com.google.android.apps.photos.contentprovider")) {
            List<String> segments = imgUri.getPathSegments();
            if (segments.size() > 2) {
                String mediaUriString =
                        URLDecoder.decode(segments.get(2), StandardCharsets.UTF_8.name());
                return context.getContentResolver().openInputStream(Uri.parse(mediaUriString));
            }
            throw new FileNotFoundException("Invalid Google Photos URI");
        }
        return context.getContentResolver().openInputStream(imgUri);
    }

    private static void copyStream(InputStream input, FileOutputStream output) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        int bytesRead;
        long totalBytes = 0;

        while ((bytesRead = input.read(buffer)) != -1) {
            totalBytes += bytesRead;
            if (totalBytes > MAX_FILE_SIZE) {
                throw new IOException("File exceeds size limit");
            }
            output.write(buffer, 0, bytesRead);
        }
        output.flush();
    }

    private static void deleteOldIcons(File directory) {
        File[] files = directory.listFiles((dir, name) ->
                name.startsWith("UDFPS_CUSTOM_ICON_")
                        && (name.endsWith(".png") || name.endsWith(".gif")
                        || name.endsWith(".jpg") || name.endsWith(".jpeg")
                        || name.endsWith(".webp")));
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (!file.delete()) {
                Log.w(TAG, "Failed to delete old icon: " + file);
            }
        }
    }

    private static String extensionForUri(Context context, Uri uri) {
        if ("content".equals(uri.getScheme())) {
            String mimeType = context.getContentResolver().getType(uri);
            if (mimeType != null) {
                if (mimeType.contains("gif")) {
                    return ".gif";
                }
                if (mimeType.contains("webp")) {
                    return ".webp";
                }
                if (mimeType.contains("jpeg")) {
                    return ".jpg";
                }
                if (mimeType.contains("png")) {
                    return ".png";
                }
            }
        }
        return ".png";
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException e) {
            Log.w(TAG, "Error closing stream", e);
        }
    }
}
