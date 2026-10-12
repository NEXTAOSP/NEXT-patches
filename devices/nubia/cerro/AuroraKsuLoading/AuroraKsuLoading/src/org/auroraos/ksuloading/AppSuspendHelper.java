package org.auroraos.ksuloading;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.SuspendDialogInfo;
import android.os.UserHandle;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * During KSU late-load lockdown: suspend + force-stop third-party apps so they
 * cannot stay in background or start. Always allow Manager + this loading UI.
 * Clear (unsuspend) only when lockdown prop is off — never during the load window.
 */
public final class AppSuspendHelper {
    private static final String TAG = "AuroraKsuLoading";

    private AppSuspendHelper() {}

    private static Set<String> exemptPkgs() {
        Set<String> exempt = new HashSet<>();
        exempt.add(LoadingProps.SELF_PKG);
        String allow = LoadingProps.allowPkg();
        if (!allow.isEmpty()) {
            exempt.add(allow);
        }
        return exempt;
    }

    private static boolean isUserApp(ApplicationInfo ai) {
        if (ai == null || ai.packageName == null) return false;
        if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) return false;
        if ((ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return false;
        if (UserHandle.getAppId(ai.uid) < 10000) return false;
        return true;
    }

    /** List third-party pkgs to freeze (excludes Manager + self). */
    public static ArrayList<String> collectUserApps(Context context) {
        PackageManager pm = context.getPackageManager();
        Set<String> exempt = exemptPkgs();
        ArrayList<String> out = new ArrayList<>();
        List<ApplicationInfo> apps;
        try {
            apps = pm.getInstalledApplications(PackageManager.MATCH_ALL);
        } catch (Exception e) {
            Log.w(TAG, "list apps failed", e);
            return out;
        }
        for (ApplicationInfo ai : apps) {
            if (!isUserApp(ai)) continue;
            if (exempt.contains(ai.packageName)) continue;
            out.add(ai.packageName);
        }
        return out;
    }

    /**
     * Lockdown on: suspend so they cannot be launched, then force-stop so nothing
     * stays running in the background for the permissive late-load window.
     */
    public static void applyLockdown(Context context) {
        PackageManager pm = context.getPackageManager();
        ArrayList<String> pkgs = collectUserApps(context);
        if (pkgs.isEmpty()) {
            return;
        }
        String allow = LoadingProps.allowPkg();
        try {
            pm.setPackagesSuspended(
                    pkgs.toArray(new String[0]),
                    true,
                    null,
                    null,
                    (SuspendDialogInfo) null);
            Log.i(TAG, "suspended " + pkgs.size() + " apps; allow=" + allow);
        } catch (Exception e) {
            Log.w(TAG, "setPackagesSuspended failed", e);
        }
        forceStopUserApps(context, pkgs);
    }

    /** Kill already-running user apps (idempotent; safe to call while lockdown stays on). */
    public static void forceStopUserApps(Context context, List<String> pkgs) {
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am == null) {
            Log.w(TAG, "ActivityManager null; skip force-stop");
            return;
        }
        int n = 0;
        for (String pkg : pkgs) {
            try {
                am.forceStopPackage(pkg);
                n++;
            } catch (Throwable t) {
                Log.w(TAG, "forceStopPackage failed: " + pkg, t);
            }
        }
        Log.i(TAG, "force-stopped " + n + "/" + pkgs.size() + " user apps");
    }

    public static void clearLockdown(Context context) {
        PackageManager pm = context.getPackageManager();
        List<ApplicationInfo> apps;
        try {
            apps = pm.getInstalledApplications(PackageManager.MATCH_ALL);
        } catch (Exception e) {
            Log.w(TAG, "list apps failed", e);
            return;
        }
        ArrayList<String> toUnsuspend = new ArrayList<>();
        for (ApplicationInfo ai : apps) {
            if (ai == null || ai.packageName == null) continue;
            if (UserHandle.getAppId(ai.uid) < 10000) continue;
            try {
                if (pm.isPackageSuspended(ai.packageName)) {
                    toUnsuspend.add(ai.packageName);
                }
            } catch (Exception ignored) {
            }
        }
        if (toUnsuspend.isEmpty()) {
            return;
        }
        try {
            pm.setPackagesSuspended(
                    toUnsuspend.toArray(new String[0]),
                    false,
                    null,
                    null,
                    (SuspendDialogInfo) null);
            Log.i(TAG, "unsuspended " + toUnsuspend.size() + " apps");
        } catch (Exception e) {
            Log.w(TAG, "unsuspend failed", e);
        }
    }
}
