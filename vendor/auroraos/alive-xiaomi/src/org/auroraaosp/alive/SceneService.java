/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.auroraaosp.alive;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceHolder;

import org.aliveclean.XiaomiPlayer;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/** One renderer process per scene. It receives only a producer Surface and display state. */
public class SceneService extends Service {
    private static final String TAG = "AuroraAliveXiaomi";
    private static final int ATTACH = 1;
    private static final int STATE = 2;
    private static final int READY = 3;
    private static final int FAILED = 4;

    private final Handler mMain = new Handler(Looper.getMainLooper(), this::handle);
    private final Messenger mEndpoint = new Messenger(mMain);
    private XiaomiPlayer mPlayer;
    private Messenger mClient;
    private SceneSurface mSurface;
    private Bundle mState;
    private int mGeneration;
    private int mLand;
    private int mLandingCount;
    private int mMode = -1;
    private boolean mReady;
    private boolean mFrozen;
    private final Runnable mFreeze = () -> {
        if (!mReady || !mState.getBoolean("freeze") || !mState.getBoolean("running")) return;
        try {
            mPlayer.running(false);
            mFrozen = true;
        } catch (Exception | LinkageError e) {
            fail(e);
        }
    };

    private final BroadcastReceiver mCalendar = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (mReady && mPlayer.isRunning()) {
                try {
                    mPlayer.calendarChanged();
                } catch (Exception | LinkageError e) {
                    fail(e);
                }
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(mCalendar, filter, Context.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (mState == null) return;
        mState.putBoolean("night", (config.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES);
        try {
            update();
        } catch (Exception | LinkageError e) {
            fail(e);
        }
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(mCalendar);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return mEndpoint.getBinder();
    }

    private boolean handle(Message message) {
        try {
            if (message.what == ATTACH) {
                mClient = message.replyTo;
                attach(message.getData());
            } else if (message.what == STATE && message.replyTo != null && mClient != null
                    && mClient.getBinder().equals(message.replyTo.getBinder())) {
                mState = message.getData();
                update();
            }
        } catch (Exception | LinkageError e) {
            fail(e);
        }
        return true;
    }

    private void attach(Bundle data) {
        if (mSurface != null) throw new IllegalStateException("Renderer already has a surface");
        final Surface surface = data.getParcelable("surface", Surface.class);
        final int width = data.getInt("width");
        final int height = data.getInt("height");
        if (surface == null || !surface.isValid() || width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Invalid scene surface");
        }
        mSurface = new SceneSurface(surface, width, height);
        mState = data;
        final int generation = ++mGeneration;
        final String family = getClass().getSimpleName().toLowerCase(Locale.ROOT);
        final Thread loader = new Thread(() -> {
            try {
                final JSONObject metadata = metadata(family);
                final String digest = metadata.getString("sha256");
                final File archive = sceneApk(family, digest, metadata.getLong("bytes"));
                final XiaomiPlayer.Runtime runtime = XiaomiPlayer.prepare(this, family,
                        archive, digest);
                mMain.post(() -> start(generation, runtime, metadata.optInt("lands", 1)));
            } catch (Exception | LinkageError e) {
                mMain.post(() -> {
                    if (generation == mGeneration) fail(e);
                });
            }
        }, "AuroraSceneLoad");
        loader.start();
    }

    private void start(int generation, XiaomiPlayer.Runtime runtime, int lands) {
        if (generation != mGeneration || mSurface == null) return;
        try {
            mLandingCount = lands;
            mLand = Math.max(0, Math.min(lands - 1, mState.getInt("land")));
            final Display display = getSystemService(DisplayManager.class)
                    .getDisplay(Display.DEFAULT_DISPLAY);
            if (display == null) throw new IllegalStateException("Scene display unavailable");
            mPlayer = new XiaomiPlayer(runtime, mSurface, createDisplayContext(display));
            mPlayer.whenFailed(this::fail);
            syncSurfaceGeometry(true);
            mPlayer.running(true);
            mPlayer.initialize(mLand, false);
            mPlayer.whenReady(() -> {
                try {
                    mReady = true;
                    update();
                    reply(READY);
                } catch (Exception | LinkageError e) {
                    fail(e);
                }
            });
        } catch (Exception | LinkageError e) {
            fail(e);
        }
    }

    private boolean syncSurfaceGeometry(boolean initial) throws Exception {
        final int width = mState.getInt("width", mSurface.frame.width());
        final int height = mState.getInt("height", mSurface.frame.height());
        if (width <= 0 || height <= 0) throw new IOException("Invalid scene dimensions");
        if (!initial && width == mSurface.frame.width() && height == mSurface.frame.height()) {
            return false;
        }
        mSurface.frame.set(0, 0, width, height);
        mPlayer.surfaceChanged(width, height, mState.getFloat("refresh", 60f));
        return true;
    }

    private void update() throws Exception {
        if (!mReady) return;
        if (syncSurfaceGeometry(false)) {
            mMain.removeCallbacks(mFreeze);
            mFrozen = false;
        }
        final int mode = mState.getInt("mode", 2);
        final boolean freeze = mState.getBoolean("freeze");
        final boolean running = mState.getBoolean("running");
        if (!freeze || !running) {
            mMain.removeCallbacks(mFreeze);
            mFrozen = false;
        }
        mPlayer.running(running && !mFrozen);
        if (!running || mFrozen) return;
        if (freeze && !mMain.hasCallbacks(mFreeze)) {
            mMain.postDelayed(mFreeze, 1000);
        }
        final int land = Math.max(0, Math.min(mLandingCount - 1, mState.getInt("land")));
        if (land != mLand) {
            mPlayer.send("Land_" + land);
            mLand = land;
        }
        mPlayer.calendarChanged();
        mPlayer.send(mState.getBoolean("night") ? "Night" : "Day");
        if (mode != mMode) {
            final boolean initial = mMode == -1;
            mMode = mode;
            mPlayer.send(switch (mode) {
                case 0 -> initial || freeze ? "ForceAOD" : "AOD";
                case 1 -> initial ? "ForceLock" : "Lock";
                default -> initial ? "ForceLand" : "Desk";
            });
        }
        mPlayer.send("Offset_" + mState.getFloat("offset", 50f));
    }

    private JSONObject metadata(String family) throws Exception {
        try (InputStream input = getAssets().open("xiaomi/catalog.json")) {
            JSONArray list = new JSONArray(new String(input.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
            for (int i = 0; i < list.length(); i++) {
                JSONObject entry = list.getJSONObject(i);
                if (family.equals(entry.getString("id"))) return entry;
            }
        }
        throw new IOException("Missing scene metadata for " + family);
    }

    private File sceneApk(String family, String digest, long size) throws Exception {
        final File prebuilt = new File("/system_ext/etc/aurora-alive/xiaomi/" + family + ".apk");
        if (prebuilt.isFile() && prebuilt.length() == size) {
            return prebuilt;
        }
        final File output = new File(getCodeCacheDir(), family + "-" + digest + ".apk");
        if (output.isFile() && output.length() == size && !output.canWrite()) {
            try (InputStream input = new java.io.FileInputStream(output)) {
                if (digest.equals(sha256(input, null))) return output;
            }
        }
        final File temporary = File.createTempFile(family, ".apk", getCodeCacheDir());
        try {
            try (InputStream input = getAssets().open("xiaomi/" + family + ".apk");
                    FileOutputStream stream = new FileOutputStream(temporary)) {
                if (!temporary.setReadOnly()) throw new IOException("Cannot protect scene APK");
                if (!digest.equals(sha256(input, stream)) || temporary.length() != size) {
                    throw new IOException("Scene APK checksum mismatch");
                }
            }
            if (!temporary.renameTo(output)) throw new IOException("Cannot commit scene APK");
            return output;
        } finally {
            temporary.delete();
        }
    }

    private static String sha256(InputStream input, FileOutputStream output) throws Exception {
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        final byte[] buffer = new byte[65536];
        for (int bytes; (bytes = input.read(buffer)) != -1;) {
            digest.update(buffer, 0, bytes);
            if (output != null) output.write(buffer, 0, bytes);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private void reply(int what) {
        if (mClient == null) return;
        try {
            mClient.send(Message.obtain(null, what));
        } catch (RemoteException ignored) {
            mClient = null;
        }
    }

    private void fail(Throwable error) {
        Log.e(TAG, "Scene rendering failed", error);
        reply(FAILED);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        // Some vendor players have a one-shot process lifecycle. Leaving the process
        // also releases JNI resources when native teardown terminates early.
        try {
            ++mGeneration;
            mMain.removeCallbacks(mFreeze);
            if (mPlayer != null) mPlayer.close();
        } catch (Exception | LinkageError e) {
            Log.w(TAG, "Renderer teardown failed", e);
        } finally {
            if (mSurface != null) mSurface.surface.release();
            Process.killProcess(Process.myPid());
        }
        return false;
    }

    private static final class SceneSurface implements SurfaceHolder {
        final Surface surface;
        final Rect frame;

        SceneSurface(Surface surface, int width, int height) {
            this.surface = surface;
            frame = new Rect(0, 0, width, height);
        }

        @Override public void addCallback(Callback callback) {}
        @Override public void removeCallback(Callback callback) {}
        @Override public boolean isCreating() { return false; }
        @Override public void setType(int type) {}
        @Override public void setFixedSize(int width, int height) {
            throw new UnsupportedOperationException();
        }
        @Override public void setSizeFromLayout() {}
        @Override public void setFormat(int format) {}
        @Override public void setKeepScreenOn(boolean on) {}
        @Override public Canvas lockCanvas() { throw new UnsupportedOperationException(); }
        @Override public Canvas lockCanvas(Rect dirty) { throw new UnsupportedOperationException(); }
        @Override public void unlockCanvasAndPost(Canvas canvas) {
            throw new UnsupportedOperationException();
        }
        @Override public Rect getSurfaceFrame() { return new Rect(frame); }
        @Override public Surface getSurface() { return surface; }
    }

    public static final class Moon extends SceneService {}
    public static final class Snowmountain extends SceneService {}
    public static final class Geometry extends SceneService {}
    public static final class Saturn extends SceneService {}
    public static final class Earth extends SceneService {}
    public static final class Mars extends SceneService {}
}
