/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.wallpapers;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.BLASTBufferQueue;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceControl;

/** Owns the unprivileged scene process and child layer for a static wallpaper engine. */
final class AuroraAliveXiaomi {
    private static final String TAG = "AuroraAliveXiaomi";
    private static final String PACKAGE = "org.auroraaosp.alive";
    static final String LAND_SETTING = "aurora_alive_xiaomi_landing_site";

    private final Context mContext;
    private final Handler mHandler;
    private Session mSession;
    private String mFailedFamily;
    private Object mOwner;
    private final Runnable mRelease = this::clear;

    AuroraAliveXiaomi(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
    }

    void update(Object owner, String family, SurfaceControl parent, Rect frame, int user, int mode,
            boolean running, boolean freeze, boolean night, float refresh, float offset, int land) {
        if (family == null || parent == null || !parent.isValid() || frame.isEmpty()) {
            detach(owner);
            return;
        }
        mHandler.removeCallbacks(mRelease);
        mOwner = owner;
        if (family.equals(mFailedFamily)) return;
        mFailedFamily = null;
        if (mSession != null && (!mSession.family.equals(family) || mSession.user != user)) {
            clear();
        }
        if (mSession == null && !running) return;
        Bundle state = new Bundle();
        state.putInt("mode", mode);
        state.putInt("width", frame.width());
        state.putInt("height", frame.height());
        state.putBoolean("running", running);
        state.putBoolean("freeze", freeze);
        state.putBoolean("night", night);
        state.putFloat("refresh", refresh);
        state.putFloat("offset", offset);
        state.putInt("land", land);
        if (mSession == null) {
            try {
                mSession = new Session(family, parent, frame, user);
                mSession.state = state;
                mSession.bind();
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to start " + family, e);
                mFailedFamily = family;
                clear();
            }
        } else {
            mSession.reparent(parent, frame);
            if (!sameState(mSession.state, state)) {
                mSession.state = state;
                mSession.send(2, state);
            }
        }
    }

    private static boolean sameState(Bundle a, Bundle b) {
        return a.getInt("mode") == b.getInt("mode")
                && a.getInt("width") == b.getInt("width")
                && a.getInt("height") == b.getInt("height")
                && a.getInt("land") == b.getInt("land")
                && a.getBoolean("running") == b.getBoolean("running")
                && a.getBoolean("freeze") == b.getBoolean("freeze")
                && a.getBoolean("night") == b.getBoolean("night")
                && a.getFloat("refresh") == b.getFloat("refresh")
                && a.getFloat("offset") == b.getFloat("offset");
    }

    void detach(Object owner) {
        if (mOwner != owner) return;
        mOwner = null;
        mFailedFamily = null;
        mHandler.removeCallbacks(mRelease);
        mHandler.postDelayed(mRelease, 200);
    }

    private void clear() {
        if (mSession == null) return;
        Session session = mSession;
        mSession = null;
        session.close();
    }

    private final class Session implements ServiceConnection {
        final String family;
        SurfaceControl parent;
        final Rect destination;
        final Rect frame;
        final int user;
        final SurfaceControl layer;
        final BLASTBufferQueue queue;
        final Surface surface;
        final Messenger client;
        final Runnable timeout = this::failure;
        Bundle state;
        Messenger service;
        boolean bound;

        Session(String family, SurfaceControl parent, Rect frame, int user) {
            this.family = family;
            this.parent = parent;
            this.frame = new Rect(frame);
            destination = new Rect(frame);
            this.user = user;
            layer = new SurfaceControl.Builder().setName("Aurora Alive " + family)
                    .setParent(parent).setBLASTLayer().setHidden(true).build();
            queue = new BLASTBufferQueue("Aurora Alive " + family, false);
            queue.update(layer, frame.width(), frame.height(), PixelFormat.RGBA_8888);
            surface = queue.createSurface();
            client = new Messenger(new Handler(mHandler.getLooper(), this::receive));
        }

        void reparent(SurfaceControl newParent, Rect newDestination) {
            if (parent == newParent && destination.equals(newDestination)) return;
            if (newDestination.width() != frame.width()
                    || newDestination.height() != frame.height()) {
                frame.set(newDestination);
                queue.update(layer, frame.width(), frame.height(), PixelFormat.RGBA_8888);
            }
            try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
                transaction.reparent(layer, newParent)
                        .setScale(layer, (float) newDestination.width() / frame.width(),
                                (float) newDestination.height() / frame.height())
                        .apply();
            }
            parent = newParent;
            destination.set(newDestination);
        }

        void bind() {
            Intent intent = new Intent().setComponent(new ComponentName(PACKAGE,
                    PACKAGE + ".SceneService$" + family));
            bound = mContext.bindServiceAsUser(intent, this,
                    Context.BIND_AUTO_CREATE | Context.BIND_NOT_FOREGROUND,
                    mHandler, UserHandle.of(user));
            if (bound) {
                mHandler.postDelayed(timeout, 65000);
            } else {
                failure();
            }
        }

        private boolean receive(Message message) {
            if (mSession != this) return true;
            if (message.what == 3) {
                mHandler.removeCallbacks(timeout);
                try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
                    transaction.setLayer(layer, 1).show(layer).apply();
                }
            } else if (message.what == 4) {
                failure();
            }
            return true;
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (mSession != this) return;
            service = new Messenger(binder);
            Bundle attach = new Bundle(state);
            attach.putParcelable("surface", surface);
            send(1, attach);
        }

        @Override public void onServiceDisconnected(ComponentName name) { failure(); }
        @Override public void onBindingDied(ComponentName name) { failure(); }
        @Override public void onNullBinding(ComponentName name) { failure(); }

        void send(int what, Bundle data) {
            if (service == null) return;
            Message message = Message.obtain(null, what);
            message.replyTo = client;
            message.setData(data);
            try {
                service.send(message);
            } catch (RemoteException e) {
                failure();
            }
        }

        void failure() {
            if (mSession != this) return;
            mFailedFamily = family;
            Log.w(TAG, "Scene unavailable: " + family);
            clear();
        }

        void close() {
            mHandler.removeCallbacks(timeout);
            if (bound) mContext.unbindService(this);
            try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
                transaction.remove(layer).apply();
            } finally {
                surface.release();
                queue.destroy();
                layer.release();
            }
        }
    }
}
