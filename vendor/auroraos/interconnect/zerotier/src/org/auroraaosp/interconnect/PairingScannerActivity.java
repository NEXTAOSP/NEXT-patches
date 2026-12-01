// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

@SuppressWarnings("deprecation")
public final class PairingScannerActivity extends InterconnectActivity
        implements SurfaceHolder.Callback, Camera.PreviewCallback {
    static final String PAYLOAD = "pairing_payload";
    private final QRCodeReader reader = new QRCodeReader();
    private SurfaceHolder preview;
    private TextView status;
    private Camera camera;
    private Camera.Size size;
    private boolean resumed;
    private long nextFrame;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle(R.string.cloud_scan_qr);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        final LinearLayout page = column();
        page.setFitsSystemWindows(true);
        status = new TextView(this);
        statusText(status);
        status.setText(R.string.cloud_scan_hint);
        page.addView(status);
        final SurfaceView surface = new SurfaceView(this);
        surface.getHolder().addCallback(this);
        page.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
        if (state == null && checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        startPreview();
    }

    @Override protected void onPause() {
        resumed = false;
        closeCamera();
        super.onPause();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] result) {
        super.onRequestPermissionsResult(request, permissions, result);
        if (result.length > 0 && result[0] == PackageManager.PERMISSION_GRANTED) startPreview();
        else status.setText(R.string.cloud_camera_failed);
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {}

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        preview = holder;
        startPreview();
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        preview = null;
        closeCamera();
    }

    private void startPreview() {
        if (!resumed || preview == null || camera != null || isFinishing()
                || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            int index = 0;
            final Camera.CameraInfo info = new Camera.CameraInfo();
            while (index < Camera.getNumberOfCameras()) {
                Camera.getCameraInfo(index, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) break;
                index++;
            }
            if (index == Camera.getNumberOfCameras()) throw new IOException("No rear camera");
            camera = Camera.open(index);
            final Camera.Parameters settings = camera.getParameters();
            final var sizes = settings.getSupportedPreviewSizes();
            if (sizes != null) {
                final Camera.Size selected = sizes.stream()
                        .filter(candidate -> Math.max(candidate.width, candidate.height) <= 1280)
                        .max(java.util.Comparator.comparingInt(candidate -> candidate.width * candidate.height))
                        .orElse(settings.getPreviewSize());
                settings.setPreviewSize(selected.width, selected.height);
            }
            settings.setPreviewFormat(android.graphics.ImageFormat.NV21);
            final var focus = settings.getSupportedFocusModes();
            if (focus != null && focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                settings.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            camera.setParameters(settings);
            size = camera.getParameters().getPreviewSize();
            final int rotation = switch (getWindowManager().getDefaultDisplay().getRotation()) {
                case Surface.ROTATION_90 -> 90;
                case Surface.ROTATION_180 -> 180;
                case Surface.ROTATION_270 -> 270;
                default -> 0;
            };
            camera.setDisplayOrientation((info.orientation - rotation + 360) % 360);
            camera.setPreviewDisplay(preview);
            camera.setPreviewCallback(this);
            camera.startPreview();
        } catch (IOException | RuntimeException failure) {
            closeCamera();
            status.setText(R.string.cloud_camera_failed);
        }
    }

    @Override public void onPreviewFrame(byte[] data, Camera source) {
        final long now = SystemClock.elapsedRealtime();
        if (source != camera || data == null || isFinishing() || now < nextFrame
                || data.length < (long) size.width * size.height) return;
        nextFrame = now + 240;
        final var image = new PlanarYUVLuminanceSource(data, size.width, size.height,
                0, 0, size.width, size.height, false);
        try {
            final byte[] payload = reader.decode(new BinaryBitmap(new HybridBinarizer(image)))
                    .getText().getBytes(StandardCharsets.UTF_8);
            if (payload.length > VaultPairingStore.MAX_JSON) {
                status.setText(R.string.cloud_scan_invalid);
                return;
            }
            try {
                CloudPairing.parse(payload, "vault");
            } catch (IOException | org.json.JSONException | java.security.GeneralSecurityException
                    | IllegalArgumentException invalid) {
                status.setText(R.string.cloud_scan_invalid);
                return;
            }
            setResult(RESULT_OK, new Intent().putExtra(PAYLOAD, payload));
            finish();
        } catch (ReaderException noCode) {
            // Wait for another preview frame.
        }
    }

    private void closeCamera() {
        if (camera == null) return;
        camera.release();
        camera = null;
    }
}
