// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.digitalhealth;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class IgnoredPackages {
    private IgnoredPackages() {}

    static Set<String> load(Context context) {
        HashSet<String> ignored = new HashSet<>();
        ignored.add(context.getPackageName());
        ignored.add("android");
        ignored.add("com.android.systemui");
        ignored.add("com.android.intentresolver");
        ignored.add("com.android.permissioncontroller");
        ignored.add("com.google.android.permissioncontroller");
        ignored.add("com.android.packageinstaller");
        ignored.add("com.google.android.packageinstaller");
        ignored.add("com.android.settings");
        ignored.add("com.android.settings.intelligence");

        PackageManager pm = context.getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> homes = pm.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY);
        if (homes != null) {
            for (ResolveInfo info : homes) {
                if (info.activityInfo != null) {
                    ignored.add(info.activityInfo.packageName);
                }
            }
        }

        InputMethodManager imm = context.getSystemService(InputMethodManager.class);
        if (imm != null) {
            List<InputMethodInfo> methods = imm.getInputMethodList();
            if (methods != null) {
                for (InputMethodInfo method : methods) {
                    ignored.add(method.getPackageName());
                }
            }
        }

        String defaultIme = Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (defaultIme != null && defaultIme.contains("/")) {
            ignored.add(defaultIme.substring(0, defaultIme.indexOf('/')));
        }
        return Collections.unmodifiableSet(ignored);
    }
}
