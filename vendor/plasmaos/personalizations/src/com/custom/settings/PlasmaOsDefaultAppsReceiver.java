/*
 * Copyright (C) 2026 PlasmaOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import com.custom.settings.PlasmaOsInputMethodReceiver;

import com.android.internal.util.plasmaos.RomHideExcludeUtils;

import android.os.UserManager;
import android.content.pm.UserInfo;

/** Ensures Via browser stays enabled after boot; delegates IME setup to PlasmaOsInputMethodReceiver. */
public final class PlasmaOsDefaultAppsReceiver extends BroadcastReceiver {
    private static final String VIA_PACKAGE = "mark.via.gp";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_USER_UNLOCKED.equals(action)) {
            applyDefaultBrowser(context);
            PlasmaOsInputMethodReceiver.applyDefaultInputMethod(context);
            syncRomHideExcludeList(context);
            return;
        }
        if (Intent.ACTION_PACKAGE_ADDED.equals(action)
                || Intent.ACTION_PACKAGE_REPLACED.equals(action)) {
            String pkg = intent.getData() != null ? intent.getData().getSchemeSpecificPart() : null;
            if ("com.google.android.inputmethod.latin".equals(pkg)) {
                PlasmaOsInputMethodReceiver.applyDefaultInputMethod(context);
            }
        }
    }

    private static void applyDefaultBrowser(Context context) {
        PackageManager pm = context.getPackageManager();
        try {
            pm.getPackageInfo(VIA_PACKAGE, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return;
        }

        ComponentName roleHolder = ComponentName.unflattenFromString(
                VIA_PACKAGE + "/.activity.BrowserActivity");
        if (roleHolder == null) {
            return;
        }

        try {
            pm.setApplicationEnabledSetting(VIA_PACKAGE,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, 0);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static void syncRomHideExcludeList(Context context) {
        UserManager um = context.getSystemService(UserManager.class);
        if (um == null) {
            return;
        }
        for (UserInfo user : um.getUsers()) {
            RomHideExcludeUtils.seedDefaultsIfUnset(context.getContentResolver(), user.id);
        }
        RomHideExcludeUtils.syncRuntimeList(context.getContentResolver());
    }
}
