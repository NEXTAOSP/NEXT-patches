package org.auroraos.ksuloading;

import android.os.SystemProperties;

/** Props shared with aurora_ksu_grant.sh / ActivityStarter lockdown. */
public final class LoadingProps {
    public static final String LOADING = "sys.aurora.ksu.loading";
    public static final String LOCKDOWN = "sys.aurora.ksu.lockdown";
    public static final String ALLOW_PKG = "sys.aurora.ksu.allow_pkg";
    public static final String SELF_PKG = "org.auroraos.ksuloading";

    private LoadingProps() {}

    public static boolean isLoading() {
        return "1".equals(SystemProperties.get(LOADING, "0"));
    }

    public static boolean isLockdown() {
        return "1".equals(SystemProperties.get(LOCKDOWN, "0"));
    }

    public static String allowPkg() {
        return SystemProperties.get(ALLOW_PKG, "").trim();
    }
}
