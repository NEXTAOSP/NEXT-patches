package com.power.hub.fragments;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

/**
 * Settings screen for NEXTAOSP Daily Q&A toggles and home shortcut.
 */
public class DailyQaSettings extends SettingsPreferenceFragment {
    private static final String KEY_OPEN_HOME = "daily_qa_open_home";

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        addPreferencesFromResource(R.xml.powerhub_daily_qa);

        Preference open = findPreference(KEY_OPEN_HOME);
        if (open != null) {
            open.setOnPreferenceClickListener(p -> {
                Intent i = new Intent("org.nextaosp.dailyqa.ACTION_OPEN");
                i.setComponent(new ComponentName(
                        "org.nextaosp.dailyqa", "org.nextaosp.dailyqa.DailyQaActivity"));
                try {
                    startActivity(i);
                } catch (Throwable ignored) {
                }
                return true;
            });
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VOLTAGE;
    }
}
