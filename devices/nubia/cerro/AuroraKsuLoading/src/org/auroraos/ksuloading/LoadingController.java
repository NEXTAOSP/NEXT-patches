package org.auroraos.ksuloading;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import android.util.Log;

/**
 * Watches loading/lockdown props and drives UI + freeze.
 *
 * <p>While {@code sys.aurora.ksu.lockdown=1}: keep user apps suspended and
 * periodically force-stop any that respawn. Unsuspend only when lockdown is 0
 * (after late-load / soft-reboot) — never during the load window.
 */
public final class LoadingController {
    private static final String TAG = "AuroraKsuLoading";
    private static final long POLL_MS = 250L;
    /** Re-force-stop while lockdown stays on (catches respawns). */
    private static final long FORCE_STOP_INTERVAL_MS = 1000L;

    private static LoadingController sInstance;

    private final Context mApp;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private boolean mStarted;
    private boolean mSuspended;
    private String mLastAllow = "";
    private long mLastForceStopUptimeMs;

    private final Runnable mPoll = new Runnable() {
        @Override
        public void run() {
            sync();
            mHandler.postDelayed(this, POLL_MS);
        }
    };

    private LoadingController(Context app) {
        mApp = app.getApplicationContext();
    }

    public static synchronized LoadingController get(Context context) {
        if (sInstance == null) {
            sInstance = new LoadingController(context);
        }
        return sInstance;
    }

    public void start() {
        if (mStarted) {
            sync();
            return;
        }
        mStarted = true;
        try {
            SystemProperties.addChangeCallback(this::sync);
        } catch (Throwable t) {
            Log.w(TAG, "addChangeCallback failed; using poll only", t);
        }
        mHandler.post(mPoll);
        sync();
    }

    public void sync() {
        mHandler.post(this::syncLocked);
    }

    private void syncLocked() {
        boolean loading = LoadingProps.isLoading();
        boolean lockdown = LoadingProps.isLockdown();
        String allow = LoadingProps.allowPkg();

        if (lockdown) {
            if (!mSuspended || !allow.equals(mLastAllow)) {
                AppSuspendHelper.applyLockdown(mApp);
                mSuspended = true;
                mLastAllow = allow;
                mLastForceStopUptimeMs = android.os.SystemClock.uptimeMillis();
            } else {
                long now = android.os.SystemClock.uptimeMillis();
                if (now - mLastForceStopUptimeMs >= FORCE_STOP_INTERVAL_MS) {
                    AppSuspendHelper.forceStopUserApps(
                            mApp, AppSuspendHelper.collectUserApps(mApp));
                    mLastForceStopUptimeMs = now;
                }
            }
        } else {
            // Only when lockdown is OFF. Does not run during late-load window.
            AppSuspendHelper.clearLockdown(mApp);
            mSuspended = false;
            mLastAllow = "";
        }

        if (loading) {
            showUi();
        } else {
            hideUi();
        }
    }

    private void showUi() {
        Intent i = new Intent(mApp, LoadingActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            mApp.startActivity(i);
        } catch (Exception e) {
            Log.w(TAG, "start LoadingActivity failed", e);
        }
    }

    private void hideUi() {
        LoadingActivity.finishIfShowing();
    }
}
