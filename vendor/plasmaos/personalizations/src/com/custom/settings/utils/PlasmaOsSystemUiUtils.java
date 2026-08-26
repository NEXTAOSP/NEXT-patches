/*
 * Copyright (C) 2026 PlasmaOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.utils;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.android.settings.R;

public final class PlasmaOsSystemUiUtils {

    private PlasmaOsSystemUiUtils() {}

    public static void showRestartDialog(Context context) {
        new AlertDialog.Builder(context)
                .setTitle(R.string.plasma_systemui_restart_title)
                .setMessage(R.string.plasma_systemui_restart_message)
                .setPositiveButton(R.string.plasma_systemui_restart_yes, (d, w) ->
                        restartSystemUI(context))
                .setNegativeButton(R.string.plasma_systemui_restart_no, null)
                .show();
    }

    public static void restartSystemUI(Context context) {
        Toast.makeText(context, R.string.plasma_systemui_restarting, Toast.LENGTH_LONG).show();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                Runtime.getRuntime().exec(new String[]{
                        "cmd", "activity", "restart-process",
                        "--package", "com.android.systemui", "--user", "0"});
            } catch (Exception ignored) {
            }
            try {
                Runtime.getRuntime().exec(new String[]{"killall", "com.android.systemui"});
            } catch (Exception ignored) {
            }
        }, 500);
    }
}
