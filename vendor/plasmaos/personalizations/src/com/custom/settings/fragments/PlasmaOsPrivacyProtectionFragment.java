/*
 * Copyright (C) 2026 PlasmaOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.fragments;

import android.os.Bundle;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

@SearchIndexable
public class PlasmaOsPrivacyProtectionFragment extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private static final String KEY_APP_JUMP_PROMPT = "plasma_app_jump_prompt";

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.plasma_privacy_protection, rootKey);
        SwitchPreferenceCompat toggle = findPreference(KEY_APP_JUMP_PROMPT);
        if (toggle != null) {
            toggle.setChecked(isAppJumpPromptEnabled());
            toggle.setOnPreferenceChangeListener(this);
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (KEY_APP_JUMP_PROMPT.equals(preference.getKey())) {
            Settings.Secure.putInt(getContentResolver(), Settings.Secure.APP_JUMP_PROMPT_ENABLED,
                    (Boolean) newValue ? 1 : 0);
            return true;
        }
        return false;
    }

    private boolean isAppJumpPromptEnabled() {
        return Settings.Secure.getInt(getContentResolver(), Settings.Secure.APP_JUMP_PROMPT_ENABLED,
                1) == 1;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.plasma_privacy_protection);
}
