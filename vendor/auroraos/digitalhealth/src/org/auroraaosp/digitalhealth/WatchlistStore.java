// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.digitalhealth;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

final class WatchlistStore {
    static final String PREFS = "digital_health";
    static final String KEY_ENABLED = "enabled";
    static final String KEY_PACKAGES = "packages";
    static final String KEY_CHIP_X = "chip_x";
    static final String KEY_CHIP_Y = "chip_y";
    static final String KEY_LAST_PURPOSE_PREFIX = "last_purpose.";

    private static final Pattern PACKAGE_NAME =
            Pattern.compile("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$");

    private WatchlistStore() {}

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    static Set<String> packages(Context context) {
        Set<String> stored = prefs(context).getStringSet(KEY_PACKAGES, Collections.emptySet());
        LinkedHashSet<String> cleaned = new LinkedHashSet<>();
        if (stored == null) {
            return cleaned;
        }
        for (String pkg : stored) {
            if (isValidPackage(pkg)) {
                cleaned.add(pkg);
            }
        }
        return cleaned;
    }

    static void setPackages(Context context, Set<String> packages) {
        LinkedHashSet<String> cleaned = new LinkedHashSet<>();
        for (String pkg : packages) {
            if (isValidPackage(pkg)) {
                cleaned.add(pkg);
            }
        }
        prefs(context).edit().putStringSet(KEY_PACKAGES, cleaned).apply();
    }

    static void addPackage(Context context, String pkg) {
        if (!isValidPackage(pkg)) {
            return;
        }
        Set<String> next = packages(context);
        next.add(pkg);
        setPackages(context, next);
    }

    static void removePackage(Context context, String pkg) {
        Set<String> next = packages(context);
        next.remove(pkg);
        setPackages(context, next);
    }

    static boolean isValidPackage(String pkg) {
        return pkg != null && PACKAGE_NAME.matcher(pkg).matches();
    }

    static String lastPurpose(Context context, String pkg) {
        if (!isValidPackage(pkg)) {
            return "";
        }
        return prefs(context).getString(KEY_LAST_PURPOSE_PREFIX + pkg, "");
    }

    static void setLastPurpose(Context context, String pkg, String purpose) {
        if (!isValidPackage(pkg)) {
            return;
        }
        prefs(context).edit().putString(KEY_LAST_PURPOSE_PREFIX + pkg, purpose).apply();
    }

    static int chipX(Context context, int fallback) {
        return prefs(context).getInt(KEY_CHIP_X, fallback);
    }

    static int chipY(Context context, int fallback) {
        return prefs(context).getInt(KEY_CHIP_Y, fallback);
    }

    static void setChipPosition(Context context, int x, int y) {
        prefs(context).edit().putInt(KEY_CHIP_X, x).putInt(KEY_CHIP_Y, y).apply();
    }
}
