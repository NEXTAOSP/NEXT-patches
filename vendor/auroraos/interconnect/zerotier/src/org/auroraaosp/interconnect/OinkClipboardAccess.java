// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.UserManager;

/** Main-thread access to plain text during an explicitly enabled foreground Oink session. */
final class OinkClipboardAccess implements AutoCloseable {
    private static final int MAX_TEXT_CHARS = 524_288;
    private static final String PUBLICATION_ID = "org.auroraaosp.interconnect.oink.publication";
    private final Activity mActivity;
    private final ClipboardManager mClipboard;
    private final Runnable mChanged;
    private final ClipboardManager.OnPrimaryClipChangedListener mListener = this::onChanged;
    private boolean mEnabled;
    private boolean mClosed;
    private long mSequence;
    private String mLastPublication;

    OinkClipboardAccess(Activity activity, Runnable changed) {
        assertMainThread();
        mActivity = activity;
        mClipboard = activity.getSystemService(ClipboardManager.class);
        mChanged = changed;
        mClipboard.addPrimaryClipChangedListener(mListener);
    }

    void setEnabled(boolean enabled) {
        assertMainThread();
        if (mClosed || mEnabled == enabled) return;
        mEnabled = enabled;
        mSequence++;
    }

    long sequence() {
        assertMainThread();
        return mSequence;
    }

    String readText() {
        assertMainThread();
        if (!canAccess()) return null;
        final ClipData clip = mClipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() != 1) return null;
        final var extras = clip.getDescription().getExtras();
        if (extras != null && extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) {
            return null;
        }
        final CharSequence text = clip.getItemAt(0).getText();
        return text == null || text.length() > MAX_TEXT_CHARS ? null : text.toString();
    }

    long publishText(String text) {
        assertMainThread();
        if (!canAccess() || text == null || text.length() > MAX_TEXT_CHARS) {
            throw new IllegalStateException("Clipboard sharing is unavailable");
        }
        final var clip = ClipData.newPlainText(mActivity.getText(R.string.app_name), text);
        final var extras = new PersistableBundle();
        mLastPublication = java.util.UUID.randomUUID().toString();
        extras.putString(PUBLICATION_ID, mLastPublication);
        clip.getDescription().setExtras(extras);
        mClipboard.setPrimaryClip(clip);
        return ++mSequence;
    }

    private void onChanged() {
        if (mClosed) return;
        if (canAccess() && mLastPublication != null) {
            final var description = mClipboard.getPrimaryClipDescription();
            final var extras = description == null ? null : description.getExtras();
            if (extras != null && mLastPublication.equals(extras.getString(PUBLICATION_ID))) return;
        }
        mLastPublication = null;
        mSequence++;
        if (canAccess()) mChanged.run();
    }

    private boolean canAccess() {
        final var user = mActivity.getSystemService(UserManager.class);
        final var keyguard = mActivity.getSystemService(KeyguardManager.class);
        return !mClosed && mEnabled && mActivity.hasWindowFocus()
                && mActivity.getUserId() == ActivityManager.getCurrentUser()
                && user != null && user.isUserUnlocked()
                && keyguard != null && !keyguard.isKeyguardLocked();
    }

    @Override
    public void close() {
        assertMainThread();
        if (mClosed) return;
        mClosed = true;
        mEnabled = false;
        mSequence++;
        mClipboard.removePrimaryClipChangedListener(mListener);
    }

    private static void assertMainThread() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("Clipboard must be accessed on the owner thread");
        }
    }
}
