// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.digitalhealth;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class IntentWatchService extends AccessibilityService {
    private static final long SESSION_TTL_MS = 15L * 60L * 1000L;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Map<String, Session> mSessions = new HashMap<>();
    private OverlayController mOverlay;
    private Set<String> mWatched = new HashSet<>();
    private Set<String> mIgnored = new HashSet<>();
    private boolean mFeatureEnabled;
    private String mPromptPackage = "";

    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefListener =
            (prefs, key) -> mHandler.post(this::reloadConfig);

    @Override
    protected void onServiceConnected() {
        mOverlay = new OverlayController(this);
        WatchlistStore.prefs(this).registerOnSharedPreferenceChangeListener(mPrefListener);
        reloadConfig();
        evaluateForeground();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            return;
        }
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            return;
        }
        evaluateForeground();
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        WatchlistStore.prefs(this).unregisterOnSharedPreferenceChangeListener(mPrefListener);
        if (mOverlay != null) {
            mOverlay.release();
        }
        super.onDestroy();
    }

    private void reloadConfig() {
        mFeatureEnabled = WatchlistStore.isEnabled(this);
        mWatched = WatchlistStore.packages(this);
        mIgnored = IgnoredPackages.load(this);
        if (!mFeatureEnabled) {
            mPromptPackage = "";
            mSessions.clear();
            if (mOverlay != null) {
                mOverlay.release();
            }
        } else {
            evaluateForeground();
        }
    }

    private void evaluateForeground() {
        if (mOverlay == null) {
            return;
        }
        String pkg = topApplicationPackage();
        if (pkg == null) {
            return;
        }
        if (!mFeatureEnabled) {
            return;
        }
        if (mWatched.contains(pkg) && !mIgnored.contains(pkg)) {
            Session session = mSessions.get(pkg);
            if (session != null && !session.purpose.isEmpty() && !session.expired()) {
                session.touch();
                if (session.chipDismissed) {
                    mOverlay.hideChip();
                } else {
                    showChip(pkg, session.purpose);
                }
                return;
            }
            if (!pkg.equals(mPromptPackage) || !mOverlay.isPromptShowing()) {
                askPurpose(pkg);
            }
            return;
        }
        if (mIgnored.contains(pkg)) {
            mOverlay.hideChip();
            return;
        }
        mPromptPackage = "";
        mOverlay.hidePrompt();
        mOverlay.hideChip();
        for (Session session : mSessions.values()) {
            session.chipDismissed = false;
        }
    }

    private void askPurpose(String pkg) {
        mPromptPackage = pkg;
        String label = labelFor(pkg);
        String preset = WatchlistStore.lastPurpose(this, pkg);
        mOverlay.showPrompt(label, preset, new OverlayController.PromptListener() {
            @Override
            public void onConfirm(String purpose) {
                Session session = new Session(purpose);
                mSessions.put(pkg, session);
                WatchlistStore.setLastPurpose(IntentWatchService.this, pkg, purpose);
                mPromptPackage = "";
                showChip(pkg, purpose);
            }

            @Override
            public void onCancel() {
                mSessions.remove(pkg);
                mPromptPackage = "";
                mOverlay.hidePrompt();
                performGlobalAction(GLOBAL_ACTION_HOME);
            }
        });
    }

    private void showChip(String pkg, String purpose) {
        mOverlay.showChip(purpose, new OverlayController.ChipListener() {
            @Override
            public void onClose() {
                Session session = mSessions.get(pkg);
                if (session != null) {
                    session.chipDismissed = true;
                }
                mOverlay.hideChip();
            }

            @Override
            public void onEdit() {
                askPurpose(pkg);
            }
        });
    }

    private String topApplicationPackage() {
        List<AccessibilityWindowInfo> windows = getWindows();
        if (windows == null) {
            return null;
        }
        for (AccessibilityWindowInfo window : windows) {
            if (window == null || !window.isFocused()) {
                continue;
            }
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) {
                continue;
            }
            String pkg = packageOf(window);
            if (pkg != null) {
                return pkg;
            }
        }
        return null;
    }

    private static String packageOf(AccessibilityWindowInfo window) {
        AccessibilityNodeInfo root = window.getRoot();
        if (root == null) {
            return null;
        }
        try {
            CharSequence pkg = root.getPackageName();
            return pkg == null ? null : pkg.toString();
        } finally {
            root.recycle();
        }
    }

    private String labelFor(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(info);
            return label == null ? pkg : label.toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private static final class Session {
        final String purpose;
        long lastUsedMs;
        boolean chipDismissed;

        Session(String purpose) {
            this.purpose = purpose;
            touch();
        }

        void touch() {
            lastUsedMs = System.currentTimeMillis();
        }

        boolean expired() {
            return System.currentTimeMillis() - lastUsedMs > SESSION_TTL_MS;
        }
    }
}
