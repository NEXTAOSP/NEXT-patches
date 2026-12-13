/*
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.auroraaosp.keymapper;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;

public final class FeedbackService extends Service {
    private static final String TAG = "AuroraKeyFeedback";
    private static final String CHANNEL = "keymapper";
    private static final int NOTIFICATION_ID = 0x4b4d;

    private WindowManager mWm;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private EdgeBulgeView mView;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!AuroraActions.ACTION_FEEDBACK.equals(intent.getAction())) {
                return;
            }
            final String side = intent.getStringExtra("side");
            final float intensity = intent.getFloatExtra("intensity", 0.65f);
            showBulge("left".equals(side), intensity);
        }
    };

    static void start(Context context) {
        Intent intent = new Intent(context, FeedbackService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mWm = getSystemService(WindowManager.class);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "Key feedback", NotificationManager.IMPORTANCE_LOW));
        }
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_keymapper)
                .setContentTitle(getString(R.string.app_name))
                .setContentText("按键反馈服务运行中")
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        IntentFilter filter = new IntentFilter(AuroraActions.ACTION_FEEDBACK);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(mReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(mReceiver, filter);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(mReceiver);
        } catch (Exception ignored) {
        }
        removeView();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void showBulge(boolean left, float intensity) {
        if (mWm == null) {
            return;
        }
        removeView();
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(72), dp(300),
                WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY,
                flags, PixelFormat.TRANSLUCENT);
        lp.gravity = (left ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL;

        EdgeBulgeView view = new EdgeBulgeView(this, left, intensity);
        try {
            mWm.addView(view, lp);
        } catch (Exception e) {
            Log.w(TAG, "system overlay denied, fallback", e);
            lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
            try {
                mWm.addView(view, lp);
            } catch (Exception e2) {
                Log.w(TAG, "overlay unavailable", e2);
                return;
            }
        }
        mView = view;
        view.setAlpha(0f);
        view.setScaleX(0.15f);
        view.setScaleY(0.85f);
        view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(90)
                .withEndAction(() -> view.animate().alpha(0f).scaleX(1.06f).scaleY(1.04f)
                        .setDuration(130)
                        .withEndAction(this::removeView)
                        .start())
                .start();
        // Safety net: never leave a stuck overlay.
        mHandler.removeCallbacksAndMessages(null);
        mHandler.postDelayed(this::removeView, 600);
    }

    private void removeView() {
        if (mView != null) {
            try {
                mWm.removeView(mView);
            } catch (Exception ignored) {
            }
            mView = null;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
