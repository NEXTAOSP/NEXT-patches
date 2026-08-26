/*
 * Copyright (C) 2026 PlasmaOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.fragments;

import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.custom.settings.utils.PlasmaOsQsStylePreset;
import com.custom.settings.utils.PlasmaOsSystemUiUtils;

@SearchIndexable
public class QuickSettings extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private static final String KEY_INFINITY_QS_STYLE = "infinity_revamped_qs";
    private static final String KEY_SPLIT_QS = "qs_split_shade";
    private static final String KEY_QS_PANEL_STYLE = "qs_panel_style";
    private static final String KEY_QS_TILE_LABEL_HIDE = "qs_tile_label_hide";

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.plasma_quicksettings, rootKey);
        Preference stylePref = findPreference(KEY_INFINITY_QS_STYLE);
        if (stylePref != null) {
            stylePref.setOnPreferenceChangeListener(this);
        }
        Preference labelHide = findPreference(KEY_QS_TILE_LABEL_HIDE);
        if (labelHide != null) {
            labelHide.setOnPreferenceChangeListener(this);
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (KEY_INFINITY_QS_STYLE.equals(preference.getKey())) {
            int style = PlasmaOsQsStylePreset.sanitize(
                    Integer.parseInt(String.valueOf(newValue)));
            PlasmaOsQsStylePreset.apply(requireContext(), style);
            syncStyleDependentPrefs(style);
            PlasmaOsSystemUiUtils.restartSystemUI(getContext());
            return true;
        }
        if (KEY_QS_TILE_LABEL_HIDE.equals(preference.getKey())) {
            PlasmaOsSystemUiUtils.restartSystemUI(getContext());
            return true;
        }
        if ("qs_tile_alternate_color".equals(preference.getKey())
                || "dual_target_tile_style".equals(preference.getKey())
                || "single_qs_tone_enabled".equals(preference.getKey())
                || KEY_QS_PANEL_STYLE.equals(preference.getKey())) {
            PlasmaOsSystemUiUtils.showRestartDialog(getContext());
        }
        return true;
    }

    private void syncStyleDependentPrefs(int style) {
        SwitchPreferenceCompat split = findPreference(KEY_SPLIT_QS);
        SwitchPreferenceCompat labelHide = findPreference(KEY_QS_TILE_LABEL_HIDE);
        Preference panelStyle = findPreference(KEY_QS_PANEL_STYLE);

        if (split != null) {
            split.setChecked(style == PlasmaOsQsStylePreset.QS_STYLE_HYPEROS);
        }
        if (labelHide != null) {
            boolean hide = style == PlasmaOsQsStylePreset.QS_STYLE_HYPEROS
                    || style == PlasmaOsQsStylePreset.QS_STYLE_OXYGENOS;
            labelHide.setChecked(hide);
        }
        if (panelStyle != null) {
            int panel = (style == PlasmaOsQsStylePreset.QS_STYLE_HYPEROS
                    || style == PlasmaOsQsStylePreset.QS_STYLE_OXYGENOS) ? 1 : 0;
            panelStyle.setSummary(getResources().getStringArray(
                    R.array.qs_panel_style_entries)[panel]);
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.plasma_quicksettings);
}
