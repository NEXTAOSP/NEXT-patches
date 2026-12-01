// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.digitalhealth;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;
import android.text.TextUtils;

import java.util.LinkedHashSet;

final class AccessibilityEnabler {
    private AccessibilityEnabler() {}

    static ComponentName component(Context context) {
        return new ComponentName(context, IntentWatchService.class);
    }

    static boolean isEnabled(Context context) {
        String enabled = Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return contains(enabled, component(context));
    }

    static void setEnabled(Context context, boolean enable) {
        ContentResolver resolver = context.getContentResolver();
        String current = Settings.Secure.getString(
                resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        LinkedHashSet<String> services = new LinkedHashSet<>();
        if (!TextUtils.isEmpty(current)) {
            for (String piece : current.split(":")) {
                if (!TextUtils.isEmpty(piece)) {
                    services.add(piece);
                }
            }
        }
        ComponentName want = component(context);
        String flat = want.flattenToString();
        String shortFlat = want.flattenToShortString();
        services.remove(flat);
        services.remove(shortFlat);
        if (enable) {
            services.add(flat);
        }
        Settings.Secure.putString(
                resolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                TextUtils.join(":", services));
        if (!services.isEmpty()) {
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        } else if (TextUtils.isEmpty(current) || contains(current, want)) {
            // Only clear the global flag when this service was the remaining entry.
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0);
        }
    }

    private static boolean contains(String enabled, ComponentName want) {
        if (TextUtils.isEmpty(enabled)) {
            return false;
        }
        for (String piece : enabled.split(":")) {
            ComponentName found = ComponentName.unflattenFromString(piece);
            if (want.equals(found)) {
                return true;
            }
        }
        return false;
    }
}
