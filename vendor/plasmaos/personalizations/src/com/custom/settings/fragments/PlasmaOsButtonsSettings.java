/*
 * Copyright (C) 2026 PlasmaAOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.fragments;

import android.content.Intent;
import android.os.Bundle;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

/**
 * Gateway to Lunaris Singularity button and gesture customization (Evolver-style).
 */
@SearchIndexable
public class PlasmaOsButtonsSettings extends SettingsPreferenceFragment {

    private static final String KEY_OPEN_LUNARIS = "plasma_open_lunaris_buttons";

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.plasma_buttons, rootKey);

        Preference openLunaris = findPreference(KEY_OPEN_LUNARIS);
        if (openLunaris != null) {
            openLunaris.setOnPreferenceClickListener(pref -> {
                Intent intent = new Intent();
                intent.setClassName(
                        "com.android.settings",
                        "com.android.settings.Settings$LunarisSettingsActivity");
                intent.putExtra(":settings:show_fragment",
                        "org.lunaris.settings.fragments.ButtonSettings");
                try {
                    startActivity(intent);
                } catch (Exception e) {
                    Intent fallback = new Intent(Intent.ACTION_MAIN);
                    fallback.setClassName(
                            "com.android.settings",
                            "com.android.settings.Settings$LunarisSettingsActivity");
                    startActivity(fallback);
                }
                return true;
            });
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.plasma_buttons);
}
