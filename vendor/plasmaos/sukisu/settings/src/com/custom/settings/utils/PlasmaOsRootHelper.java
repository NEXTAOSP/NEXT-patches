/*
 * Copyright (C) 2026 PlasmaOS
 */
package com.custom.settings.utils;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;

/**
 * Bridge for PlasmaOS built-in root (ReSukiSU kernel + ksud/libadbroot).
 * Official Manager ({@link #MANAGER_PACKAGE}) is not preinstalled; user installs from GitHub.
 */
public final class PlasmaOsRootHelper {
    private static final String TAG = "PlasmaOsRoot";

    /** Settings.Global: 1 = built-in root enabled (default). */
    public static final String GLOBAL_ROOT_ENABLED = "plasma_root_enabled";

    /** Settings.Global: 1 = ADB root enabled (default when root is on). */
    public static final String GLOBAL_ADB_ROOT = "plasma_adb_root";

    /** Official ReSukiSU Manager (user-installed). */
    public static final String MANAGER_PACKAGE = "com.resukisu.resukisu";
    public static final String MANAGER_MAIN_ACTIVITY = "com.resukisu.resukisu.ui.MainActivity";

    /** GitHub releases page for the official Manager APK. */
    public static final String MANAGER_DOWNLOAD_URL =
            "https://github.com/ReSukiSU/ReSukiSU/releases";

    private PlasmaOsRootHelper() {}

    public static boolean isRootEnabled(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), GLOBAL_ROOT_ENABLED, 1) == 1;
    }

    /**
     * Master switch: disables su_compat (and ADB root) when off. Caller should reboot.
     */
    public static void setRootEnabled(Context context, boolean enabled) {
        Settings.Global.putInt(context.getContentResolver(), GLOBAL_ROOT_ENABLED, enabled ? 1 : 0);
        try {
            SystemProperties.set("persist.plasma.root_enabled", enabled ? "1" : "0");
        } catch (Exception e) {
            Log.w(TAG, "set prop persist.plasma.root_enabled failed", e);
        }
        applySuCompatFeature(enabled);
        if (!enabled) {
            setAdbRootEnabled(context, false, false);
        } else {
            boolean adb = SystemProperties.get("persist.plasma.adb_root", "1").equals("1");
            applyAdbRootFeature(adb);
            restartAdbd();
        }
    }

    public static boolean isAdbRootEnabled(Context context) {
        if (!isRootEnabled(context)) {
            return false;
        }
        return Settings.Global.getInt(context.getContentResolver(), GLOBAL_ADB_ROOT, 1) == 1;
    }

    public static void setAdbRootEnabled(Context context, boolean enabled) {
        setAdbRootEnabled(context, enabled, true);
    }

    private static void setAdbRootEnabled(Context context, boolean enabled, boolean restartAdbd) {
        Settings.Global.putInt(context.getContentResolver(), GLOBAL_ADB_ROOT, enabled ? 1 : 0);
        try {
            SystemProperties.set("persist.plasma.adb_root", enabled ? "1" : "0");
        } catch (Exception e) {
            Log.w(TAG, "set prop persist.plasma.adb_root failed", e);
        }
        if (isRootEnabled(context)) {
            applyAdbRootFeature(enabled);
            if (restartAdbd) {
                restartAdbd();
            }
        }
    }

    public static boolean isAdbRootServicePresent() {
        return new File("/data/adb/ksu/lib/libadbroot.so").exists()
                || new File("/system_ext/lib64/libadbroot.so").exists()
                || new File("/system/lib64/libadbroot.so").exists();
    }

    public static boolean isKsuPresent() {
        return isAdbRootServicePresent()
                || new File("/data/adb/ksud").exists()
                || new File("/system/bin/ksud").exists()
                || new File("/system_ext/bin/ksud").exists()
                || new File("/dev/kernelsu").exists();
    }

    public static String getStatusSummary(Context context) {
        boolean rootOn = isRootEnabled(context);
        boolean svc = isAdbRootServicePresent();
        boolean mgr = isManagerInstalled(context);
        boolean adb = isAdbRootEnabled(context);
        String type = SystemProperties.get("ro.build.type", "?");
        String debuggable = SystemProperties.get("ro.debuggable", "?");
        return "root=" + (rootOn ? "on" : "off")
                + " build.type=" + type
                + " debuggable=" + debuggable
                + " manager=" + (mgr ? "yes" : "no")
                + " adbroot_svc=" + (svc ? "yes" : "pending")
                + " adb_root=" + (adb ? "on" : "off");
    }

    public static boolean isManagerInstalled(Context context) {
        try {
            context.getPackageManager().getPackageInfo(MANAGER_PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /**
     * Launch the user-installed official Manager via explicit component.
     */
    public static Intent managerIntent(Context context) {
        if (!isManagerInstalled(context)) {
            return null;
        }
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(MANAGER_PACKAGE, MANAGER_MAIN_ACTIVITY));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return intent;
    }

    /** Open the official ReSukiSU release page when Manager is not installed. */
    public static Intent managerDownloadIntent() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(MANAGER_DOWNLOAD_URL));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    /**
     * Hide the user-installed Manager from other apps (launcher + package queries).
     * Settings still opens it via explicit component. Re-applied on boot via plasma_sukisu_sync.sh.
     */
    public static void ensureManagerHiddenFromDetection(Context context) {
        if (!isManagerInstalled(context)) {
            return;
        }
        PackageManager pm = context.getPackageManager();
        UserHandle user = android.os.Process.myUserHandle();
        try {
            if (!pm.getApplicationHiddenSettingAsUser(MANAGER_PACKAGE, user)) {
                pm.setApplicationHiddenSettingAsUser(MANAGER_PACKAGE, true, user);
                Log.i(TAG, "hid manager package from detection: " + MANAGER_PACKAGE);
            }
        } catch (Exception e) {
            Log.w(TAG, "setApplicationHiddenSettingAsUser failed", e);
        }
        runPmHide(MANAGER_PACKAGE);
    }

    private static void runPmHide(String packageName) {
        try {
            java.lang.Process proc = new ProcessBuilder("pm", "hide", "--user", "0", packageName)
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                while (br.readLine() != null) {
                    // drain
                }
            }
            proc.waitFor();
        } catch (Exception e) {
            Log.w(TAG, "pm hide failed for " + packageName, e);
        }
    }

    private static void applySuCompatFeature(boolean enabled) {
        runKsudFeature("su_compat", enabled ? "1" : "0");
    }

    private static void applyAdbRootFeature(boolean enabled) {
        runKsudFeature("adb_root", enabled ? "1" : "0");
    }

    private static void runKsudFeature(String feature, String arg) {
        String[] candidates = {
                "/data/adb/ksud",
                "/system_ext/bin/ksud",
                "/system/bin/ksud",
        };
        for (String bin : candidates) {
            if (!new File(bin).exists()) {
                continue;
            }
            try {
                java.lang.Process proc = new ProcessBuilder(bin, "feature", "set", feature, arg)
                        .redirectErrorStream(true)
                        .start();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                    while (br.readLine() != null) {
                        // drain
                    }
                }
                proc.waitFor();
                Log.i(TAG, "ksud feature set " + feature + " " + arg + " via " + bin
                        + " exit=" + proc.exitValue());
                return;
            } catch (Exception e) {
                Log.w(TAG, "ksud failed via " + bin, e);
            }
        }
        Log.i(TAG, "ksud not installed yet; persist will apply when ksud starts");
    }

    private static void restartAdbd() {
        try {
            SystemProperties.set("ctl.restart", "adbd");
        } catch (Exception e) {
            Log.w(TAG, "restart adbd failed", e);
        }
    }
}
