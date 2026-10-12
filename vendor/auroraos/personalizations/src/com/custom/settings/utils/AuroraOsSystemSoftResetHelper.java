/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.utils;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.IPackageDataObserver;
import android.content.pm.PackageManager;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Clears userdata for system packages only. User-installed app data is left intact.
 * Does not touch FBE keystores / locksettings files on disk.
 */
public final class AuroraOsSystemSoftResetHelper {
    private static final String TAG = "AuroraOsSoftReset";

    /** Cleared last so the UI / shell stay up during the wipe. */
    private static final String[] CLEAR_LAST = {
            "com.android.systemui",
            "com.android.settings",
            "com.android.shell",
    };

    /** Never clear — not real apps or wipe would break the in-progress flow uselessly. */
    private static final Set<String> SKIP = new HashSet<>();
    static {
        SKIP.add("android");
    }

    public interface ProgressListener {
        void onProgress(int done, int total, String packageName, boolean ok);
    }

    public static final class Result {
        public final int total;
        public final int cleared;
        public final int failed;

        public Result(int total, int cleared, int failed) {
            this.total = total;
            this.cleared = cleared;
            this.failed = failed;
        }
    }

    private AuroraOsSystemSoftResetHelper() {}

    public static List<String> listSystemPackages(Context context) {
        PackageManager pm = context.getPackageManager();
        List<ApplicationInfo> apps =
                pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS
                        | PackageManager.MATCH_UNINSTALLED_PACKAGES);
        List<String> out = new ArrayList<>();
        for (ApplicationInfo ai : apps) {
            if (ai == null || ai.packageName == null) {
                continue;
            }
            if (SKIP.contains(ai.packageName)) {
                continue;
            }
            final boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    || (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            if (!system) {
                continue;
            }
            out.add(ai.packageName);
        }
        Collections.sort(out, packageClearOrder());
        return out;
    }

    private static Comparator<String> packageClearOrder() {
        return (a, b) -> {
            int ia = indexInClearLast(a);
            int ib = indexInClearLast(b);
            if (ia >= 0 || ib >= 0) {
                if (ia < 0) {
                    return -1;
                }
                if (ib < 0) {
                    return 1;
                }
                return Integer.compare(ia, ib);
            }
            return a.compareTo(b);
        };
    }

    private static int indexInClearLast(String pkg) {
        for (int i = 0; i < CLEAR_LAST.length; i++) {
            if (CLEAR_LAST[i].equals(pkg)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Blocking. Call off the main thread.
     */
    public static Result clearSystemAppData(Context context, ProgressListener listener) {
        List<String> packages = listSystemPackages(context);
        final int total = packages.size();
        AtomicInteger cleared = new AtomicInteger(0);
        AtomicInteger failed = new AtomicInteger(0);
        ActivityManager am =
                (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) {
            Log.e(TAG, "ActivityManager missing");
            return new Result(total, 0, total);
        }

        int done = 0;
        for (String pkg : packages) {
            done++;
            boolean ok = clearOne(am, pkg);
            if (ok) {
                cleared.incrementAndGet();
            } else {
                failed.incrementAndGet();
            }
            if (listener != null) {
                listener.onProgress(done, total, pkg, ok);
            }
        }
        Log.i(TAG, "Soft reset finished: cleared=" + cleared.get()
                + " failed=" + failed.get() + " total=" + total
                + " user=" + UserHandle.myUserId());
        return new Result(total, cleared.get(), failed.get());
    }

    private static boolean clearOne(ActivityManager am, String packageName) {
        CountDownLatch latch = new CountDownLatch(1);
        final boolean[] success = {false};
        IPackageDataObserver observer = new IPackageDataObserver.Stub() {
            @Override
            public void onRemoveCompleted(String packageName, boolean succeeded)
                    throws RemoteException {
                success[0] = succeeded;
                latch.countDown();
            }
        };
        boolean accepted;
        try {
            accepted = am.clearApplicationUserData(packageName, observer);
        } catch (SecurityException e) {
            Log.w(TAG, "SecurityException clearing " + packageName, e);
            return false;
        } catch (Exception e) {
            Log.w(TAG, "Error clearing " + packageName, e);
            return false;
        }
        if (!accepted) {
            Log.w(TAG, "clearApplicationUserData rejected for " + packageName);
            return false;
        }
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) {
                Log.w(TAG, "Timeout clearing " + packageName);
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return success[0];
    }
}
