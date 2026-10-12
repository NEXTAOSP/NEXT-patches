/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

/**
 * Sets Gboard as the default IME after boot. SettingsProvider overlay defaults for
 * {@code def_default_input_method} are no longer read on Android 15+.
 */
public final class AuroraOsInputMethodReceiver extends BroadcastReceiver {
    private static final String GBOARD_PACKAGE = "com.google.android.inputmethod.latin";
    private static final ComponentName GBOARD_IME = ComponentName.unflattenFromString(
            "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME");

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || GBOARD_IME == null) {
            return;
        }
        final String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_USER_UNLOCKED.equals(action)) {
            scheduleApply(context, 0);
            scheduleApply(context, 3000);
            scheduleApply(context, 15000);
            return;
        }
        if (Intent.ACTION_PACKAGE_ADDED.equals(action)
                || Intent.ACTION_PACKAGE_REPLACED.equals(action)) {
            final String pkg = intent.getData() != null
                    ? intent.getData().getSchemeSpecificPart() : null;
            if (GBOARD_PACKAGE.equals(pkg)) {
                scheduleApply(context, 1000);
            }
        }
    }

    private static void scheduleApply(Context context, long delayMs) {
        Context app = context.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> applyDefaultInputMethod(app), delayMs);
    }

    static void applyDefaultInputMethod(Context context) {
        if (GBOARD_IME == null) {
            return;
        }
        Context ctx = context.createDeviceProtectedStorageContext();
        PackageManager pm = ctx.getPackageManager();
        try {
            pm.getPackageInfo(GBOARD_PACKAGE, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return;
        }

        InputMethodManager imm = ctx.getSystemService(InputMethodManager.class);
        if (imm == null) {
            return;
        }

        boolean installed = false;
        for (InputMethodInfo info : imm.getInputMethodList()) {
            if (GBOARD_IME.equals(info.getComponent())) {
                installed = true;
                break;
            }
        }
        if (!installed) {
            return;
        }

        final String imeId = GBOARD_IME.flattenToShortString();
        String enabled = Settings.Secure.getString(ctx.getContentResolver(),
                Settings.Secure.ENABLED_INPUT_METHODS);
        if (enabled == null || !enabled.contains(imeId)) {
            final String merged = (enabled == null || enabled.isEmpty())
                    ? imeId : enabled + ":" + imeId;
            Settings.Secure.putString(ctx.getContentResolver(),
                    Settings.Secure.ENABLED_INPUT_METHODS, merged);
        }

        final String current = Settings.Secure.getString(ctx.getContentResolver(),
                Settings.Secure.DEFAULT_INPUT_METHOD);
        if (!imeId.equals(current)) {
            Settings.Secure.putString(ctx.getContentResolver(),
                    Settings.Secure.DEFAULT_INPUT_METHOD, imeId);
        }
    }
}
