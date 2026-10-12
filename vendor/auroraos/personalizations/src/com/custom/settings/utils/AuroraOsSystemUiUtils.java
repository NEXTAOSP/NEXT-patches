/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.utils;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.IActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.ServiceManager;
import android.util.Log;
import android.widget.Toast;

import com.android.internal.statusbar.IStatusBarService;
import com.android.settings.R;

import java.util.List;

/**
 * Soft-restart SystemUI from Settings / Plus.
 *
 * SystemUI is a persistent process: {@code am force-stop} and cross-UID
 * {@link Process#killProcess} are unreliable. The working path is
 * {@link IStatusBarService#restartSystemUI()} so SystemUI kills itself via
 * PhoneStatusBarPolicy. Always fall through to an ActivityManager kill as well.
 */
public final class AuroraOsSystemUiUtils {
    private static final String TAG = "AuroraOsSystemUiUtils";
    private static final String SYSTEMUI_PKG = "com.android.systemui";

    private AuroraOsSystemUiUtils() {}

    public static void showRestartDialog(Context context) {
        final Context appCtx = context.getApplicationContext();
        new AlertDialog.Builder(context)
                .setTitle(R.string.aurora_systemui_restart_title)
                .setMessage(R.string.aurora_systemui_restart_message)
                .setPositiveButton(R.string.aurora_systemui_restart_yes, (d, w) ->
                        restartSystemUI(appCtx))
                .setNegativeButton(R.string.aurora_systemui_restart_no, null)
                .show();
    }

    public static void restartSystemUI(Context context) {
        final Context appCtx = context.getApplicationContext();
        Toast.makeText(appCtx, R.string.aurora_systemui_restarting, Toast.LENGTH_LONG).show();
        new Handler(Looper.getMainLooper()).postDelayed(() -> doRestart(appCtx), 400);
    }

    private static void doRestart(Context context) {
        // Binder first: SystemUI self-kill. Do not early-return — also attempt AM kill.
        restartViaStatusBar();
        killSystemUiProcess(context);
    }

    private static boolean restartViaStatusBar() {
        try {
            IStatusBarService bar = IStatusBarService.Stub.asInterface(
                    ServiceManager.getService(Context.STATUS_BAR_SERVICE));
            if (bar == null) {
                return false;
            }
            bar.restartSystemUI();
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "IStatusBarService.restartSystemUI failed", t);
            return false;
        }
    }

    private static boolean killSystemUiProcess(Context context) {
        boolean killed = false;
        try {
            ActivityManager am = context.getSystemService(ActivityManager.class);
            if (am != null) {
                List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
                if (procs != null) {
                    IActivityManager ams = ActivityManager.getService();
                    for (ActivityManager.RunningAppProcessInfo proc : procs) {
                        if (proc == null) {
                            continue;
                        }
                        if (SYSTEMUI_PKG.equals(proc.processName)
                                || (proc.pkgList != null && java.util.Arrays.asList(proc.pkgList)
                                        .contains(SYSTEMUI_PKG))) {
                            try {
                                if (ams != null) {
                                    ams.killApplicationProcess(proc.processName, proc.uid);
                                    killed = true;
                                }
                            } catch (Throwable t) {
                                Log.w(TAG, "killApplicationProcess failed", t);
                            }
                            try {
                                Process.killProcess(proc.pid);
                                killed = true;
                            } catch (Throwable t) {
                                Log.w(TAG, "Process.killProcess failed", t);
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "killSystemUiProcess failed", t);
        }
        return killed;
    }
}
