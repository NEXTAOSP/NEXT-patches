/*
 * AuroraOS: bind launcher misc burn-in preferences to Settings.Secure.
 */
package com.android.launcher3.settings;

import android.content.Context;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.SwitchPreferenceCompat;

import com.android.launcher3.settings.preferences.CustomSeekBarPreference;

public final class NavHandleBurnInPreferenceHelper {
    private static final String KEY_ENABLED = "pref_navbar_burn_in_protection";
    private static final String KEY_INTERVAL = "pref_navbar_burn_in_interval";
    private static final String SECURE_ENABLED = "pulse_stashed_handle_burn_in_enabled";
    private static final String SECURE_INTERVAL = "pulse_stashed_handle_burn_in_interval_sec";

    private NavHandleBurnInPreferenceHelper() {}

    public static void bind(Context context, PreferenceGroup screen) {
        SwitchPreferenceCompat enabled =
                (SwitchPreferenceCompat) screen.findPreference(KEY_ENABLED);
        CustomSeekBarPreference interval =
                (CustomSeekBarPreference) screen.findPreference(KEY_INTERVAL);
        if (enabled == null) {
            return;
        }

        boolean burnInEnabled = Settings.Secure.getInt(
                context.getContentResolver(), SECURE_ENABLED, 0) == 1;
        int intervalSec = Settings.Secure.getInt(
                context.getContentResolver(), SECURE_INTERVAL, 60);
        enabled.setChecked(burnInEnabled);
        if (interval != null) {
            interval.setValue(intervalSec);
            interval.setEnabled(burnInEnabled);
        }

        enabled.setOnPreferenceChangeListener((preference, newValue) -> {
            boolean on = (Boolean) newValue;
            Settings.Secure.putInt(context.getContentResolver(), SECURE_ENABLED, on ? 1 : 0);
            if (interval != null) {
                interval.setEnabled(on);
            }
            return true;
        });

        if (interval != null) {
            interval.setOnPreferenceChangeListener((preference, newValue) -> {
                int sec = (Integer) newValue;
                Settings.Secure.putInt(context.getContentResolver(), SECURE_INTERVAL, sec);
                return true;
            });
        }
    }
}
