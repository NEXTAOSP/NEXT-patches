// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.digitalhealth;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class LaunchableApps {
    static final class App {
        final String packageName;
        final String label;
        final Drawable icon;

        App(String packageName, String label, Drawable icon) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
        }
    }

    private LaunchableApps() {}

    static List<App> load(Context context) {
        PackageManager pm = context.getPackageManager();
        Set<String> ignored = IgnoredPackages.load(context);
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL);
        HashSet<String> seen = new HashSet<>();
        ArrayList<App> apps = new ArrayList<>();
        if (resolved == null) {
            return apps;
        }
        for (ResolveInfo info : resolved) {
            if (info.activityInfo == null) {
                continue;
            }
            String pkg = info.activityInfo.packageName;
            if (!WatchlistStore.isValidPackage(pkg) || ignored.contains(pkg) || !seen.add(pkg)) {
                continue;
            }
            CharSequence label = info.loadLabel(pm);
            apps.add(new App(pkg, label == null ? pkg : label.toString(), info.loadIcon(pm)));
        }
        Collections.sort(apps, (left, right) -> left.label.compareToIgnoreCase(right.label));
        return apps;
    }

    static App resolve(Context context, String packageName) {
        for (App app : load(context)) {
            if (app.packageName.equals(packageName)) {
                return app;
            }
        }
        return new App(packageName, packageName, context.getPackageManager().getDefaultActivityIcon());
    }
}
