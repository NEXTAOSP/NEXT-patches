package org.auroraos.ksuloading;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

/** Fullscreen KernelSU loading chrome. Keyguard can cover it for CE decrypt. */
public class LoadingActivity extends Activity {
    private static LoadingActivity sInstance;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private View mDot0;
    private View mDot1;
    private View mDot2;
    private TextView mHint;
    private int mDotPhase;
    private boolean mAnimating;

    private final Runnable mDotTick = new Runnable() {
        @Override
        public void run() {
            if (!mAnimating) return;
            mDotPhase = (mDotPhase + 1) % 3;
            setDot(mDot0, mDotPhase == 0 ? 1f : 0.28f);
            setDot(mDot1, mDotPhase == 1 ? 1f : 0.28f);
            setDot(mDot2, mDotPhase == 2 ? 1f : 0.28f);
            mHandler.postDelayed(this, 380);
        }
    };

    private final Runnable mStateTick = new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) return;
            if (!LoadingProps.isLoading()) {
                finish();
                return;
            }
            updateHint();
            mHandler.postDelayed(this, 500);
        }
    };

    static void finishIfShowing() {
        LoadingActivity a = sInstance;
        if (a != null && !a.isFinishing()) {
            a.finish();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sInstance = this;
        // Below keyguard when locked so user can decrypt CE data.
        setShowWhenLocked(false);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        // Do not raise above keyguard — user must be able to unlock/decrypt CE data.
        setContentView(R.layout.activity_loading);

        ImageView icon = findViewById(R.id.icon);
        mHint = findViewById(R.id.hint);
        mDot0 = findViewById(R.id.dot0);
        mDot1 = findViewById(R.id.dot1);
        mDot2 = findViewById(R.id.dot2);
        bindManagerIcon(icon);
        updateHint();
    }

    @Override
    protected void onStart() {
        super.onStart();
        mAnimating = true;
        mHandler.post(mDotTick);
        mHandler.post(mStateTick);
    }

    @Override
    protected void onStop() {
        mAnimating = false;
        mHandler.removeCallbacks(mDotTick);
        mHandler.removeCallbacks(mStateTick);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (sInstance == this) {
            sInstance = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // Swallow — lockdown window.
    }

    private void bindManagerIcon(ImageView icon) {
        String pkg = LoadingProps.allowPkg();
        if (pkg.isEmpty()) {
            return;
        }
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            Drawable d = ai.loadIcon(pm);
            if (d != null) {
                icon.setImageDrawable(d);
            }
        } catch (Exception ignored) {
        }
    }

    private void updateHint() {
        UserManager um = getSystemService(UserManager.class);
        boolean unlocked = um == null || um.isUserUnlocked();
        mHint.setText(unlocked ? R.string.loading_hint : R.string.unlock_hint);
    }

    private static void setDot(View v, float alpha) {
        if (v != null) {
            v.setAlpha(alpha);
            v.setScaleX(0.85f + 0.15f * alpha);
            v.setScaleY(0.85f + 0.15f * alpha);
        }
    }
}
