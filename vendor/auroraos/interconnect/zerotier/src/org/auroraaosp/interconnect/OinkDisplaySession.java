// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.util.function.Consumer;

/** Watches an explicitly selected desktop display for the duration of a session. */
final class OinkDisplaySession implements AutoCloseable {
    private final Context mContext;
    private final DisplayManager mDisplays;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Consumer<OinkDisplaySelection.Target> mChanged;
    private OinkDisplaySelection.Target mTarget;
    private boolean mClosed;

    private final DisplayManager.DisplayListener mDisplayListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int displayId) {}
        @Override public void onDisplayRemoved(int displayId) {
            if (!mClosed && mTarget.displayId() == displayId) close();
        }
        @Override public void onDisplayChanged(int displayId) {
            if (!mClosed && mTarget.displayId() == displayId) refresh();
        }
    };
    private final ContentObserver mSettings = new ContentObserver(mHandler) {
        @Override public void onChange(boolean selfChange) {
            refresh();
        }
    };
    private final BroadcastReceiver mSessionChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            close();
        }
    };

    OinkDisplaySession(Context context, OinkDisplaySelection.Target selected,
            Consumer<OinkDisplaySelection.Target> changed) {
        assertMainThread();
        mContext = context;
        mDisplays = context.getSystemService(DisplayManager.class);
        mTarget = OinkDisplaySelection.current(context, selected);
        if (mDisplays == null || mTarget == null) {
            throw new IllegalStateException("Desktop display is unavailable");
        }
        mChanged = changed;
        final var filters = new IntentFilter();
        filters.addAction(Intent.ACTION_SCREEN_OFF);
        filters.addAction(Intent.ACTION_USER_BACKGROUND);
        mContext.registerReceiver(mSessionChanges, filters, Context.RECEIVER_NOT_EXPORTED);
        try {
            mDisplays.registerDisplayListener(mDisplayListener, mHandler);
            mContext.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(Settings.Secure.UWU_EXTERNAL_DESKTOP_ENABLED),
                    false, mSettings);
            mContext.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(Settings.Secure.MIRROR_BUILT_IN_DISPLAY),
                    false, mSettings);
            refresh();
        } catch (RuntimeException failure) {
            close();
            throw failure;
        }
    }

    OinkDisplaySelection.Target current() {
        assertMainThread();
        if (mClosed) return null;
        final var current = OinkDisplaySelection.current(mContext, mTarget);
        if (current == null) close();
        return current;
    }

    private void refresh() {
        final var current = current();
        if (current != null && !current.equals(mTarget)) {
            mTarget = current;
            mChanged.accept(current);
        }
    }

    @Override public void close() {
        assertMainThread();
        if (mClosed) return;
        mClosed = true;
        mDisplays.unregisterDisplayListener(mDisplayListener);
        mContext.getContentResolver().unregisterContentObserver(mSettings);
        mContext.unregisterReceiver(mSessionChanges);
        mTarget = null;
        mChanged.accept(null);
    }

    private static void assertMainThread() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("Desktop display session must use the main thread");
        }
    }
}
