/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.fragments;

import android.content.ContentResolver;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.custom.settings.utils.AuroraOsQsStylePreset;
import com.custom.settings.utils.AuroraOsSystemUiUtils;

@SearchIndexable
public class QuickSettings extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    public static final String KEY_QS_FRAMEWORK = "aurora_qs_framework";
    /** 0=AOSP/Voltage, 1=InfinityX Plus, 2=Rising/Alpha UI Styles, 3=EvolutionX */
    public static final int FRAMEWORK_AOSP = 0;
    public static final int FRAMEWORK_INFINITY = 1;
    public static final int FRAMEWORK_RISING = 2;
    public static final int FRAMEWORK_EVOLUTION = 3;

    private static final String KEY_INFINITY_QS_STYLE = "infinity_revamped_qs";
    private static final String KEY_SPLIT_QS = "qs_split_shade";
    private static final String KEY_QS_PANEL_STYLE = "qs_panel_style";
    private static final String KEY_QS_TILE_LABEL_HIDE = "qs_tile_label_hide";
    private static final String KEY_INFINITY_CATEGORY = "aurora_qs_infinity_category";
    private static final String KEY_EVOLUTION_CATEGORY = "aurora_qs_evolution_category";
    private static final String KEY_SPLIT_CATEGORY = "aurora_qs_split_category";
    private static final String KEY_DUAL_SHADE_PORTRAIT = "aurora_dual_shade_portrait";
    private static final String KEY_DUAL_SHADE_LANDSCAPE = "aurora_dual_shade_landscape";
    private static final String KEY_AOSP_HINT = "aurora_qs_framework_aosp_hint";
    private static final String KEY_RISING_HINT = "aurora_qs_framework_rising_hint";

    private static final String[] EVOLUTION_RESTART_KEYS = {
        "qs_tile_shape",
        "qs_tile_icon_shape",
        "qs_tile_animation_style",
        "qs_tile_label_hide",
        "qs_tile_haptic",
        "qs_footer_show_edit",
        "qs_footer_show_power_menu",
        "qs_footer_show_settings",
        "qs_show_data_usage",
        "qs_show_brightness_slider",
        "qs_show_volume_slider",
        "qs_brightness_slider_shape",
        "qs_brightness_slider_position",
        "qs_brightness_slider_haptic",
        "qs_show_auto_brightness",
        "qs_show_ringer_mode",
        "media_squiggle_animation",
        "qs_compact_media_player_mode",
        "qs_show_media_player",
        "notification_bg_alternate_color",
        "enable_lockscreen_quick_settings",
        "qstile_requires_unlocking",
        "status_bar_custom_header",
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.aurora_quicksettings, rootKey);
        Preference framework = findPreference(KEY_QS_FRAMEWORK);
        if (framework != null) {
            framework.setOnPreferenceChangeListener(this);
        }
        Preference stylePref = findPreference(KEY_INFINITY_QS_STYLE);
        if (stylePref != null) {
            stylePref.setOnPreferenceChangeListener(this);
        }
        Preference labelHide = findPreference(KEY_QS_TILE_LABEL_HIDE);
        if (labelHide != null) {
            labelHide.setOnPreferenceChangeListener(this);
        }
        Preference panelStyle = findPreference(KEY_QS_PANEL_STYLE);
        if (panelStyle != null) {
            panelStyle.setOnPreferenceChangeListener(this);
        }
        Preference split = findPreference(KEY_SPLIT_QS);
        if (split != null) {
            split.setOnPreferenceChangeListener(this);
        }
        Preference portraitDual = findPreference(KEY_DUAL_SHADE_PORTRAIT);
        if (portraitDual != null) {
            portraitDual.setOnPreferenceChangeListener(this);
        }
        Preference landscapeDual = findPreference(KEY_DUAL_SHADE_LANDSCAPE);
        if (landscapeDual != null) {
            landscapeDual.setOnPreferenceChangeListener(this);
        }
        for (String key : EVOLUTION_RESTART_KEYS) {
            Preference evolutionPref = findPreference(key);
            if (evolutionPref != null) {
                evolutionPref.setOnPreferenceChangeListener(this);
            }
        }
        applyFrameworkVisibility(readFramework());
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (KEY_QS_FRAMEWORK.equals(preference.getKey())) {
            int framework = sanitizeFramework(Integer.parseInt(String.valueOf(newValue)));
            ContentResolver cr = requireContext().getContentResolver();
            Settings.System.putIntForUser(
                    cr, KEY_QS_FRAMEWORK, framework, UserHandle.USER_CURRENT);
            if (framework == FRAMEWORK_EVOLUTION) {
                applyEvolutionDualShadeDefaults(cr);
            }
            applyFrameworkVisibility(framework);
            AuroraOsSystemUiUtils.restartSystemUI(getContext());
            return true;
        }
        if (KEY_INFINITY_QS_STYLE.equals(preference.getKey())) {
            int style = AuroraOsQsStylePreset.sanitize(
                    Integer.parseInt(String.valueOf(newValue)));
            AuroraOsQsStylePreset.apply(requireContext(), style);
            syncStyleDependentPrefs(style);
            AuroraOsSystemUiUtils.restartSystemUI(getContext());
            return true;
        }
        if (KEY_QS_TILE_LABEL_HIDE.equals(preference.getKey())) {
            AuroraOsSystemUiUtils.restartSystemUI(getContext());
            return true;
        }
        if ("qs_widget_panel".equals(preference.getKey())
                || "qs_widget_ios_music".equals(preference.getKey())
                || "qs_widget_slider_corner".equals(preference.getKey())
                || KEY_DUAL_SHADE_PORTRAIT.equals(preference.getKey())
                || KEY_DUAL_SHADE_LANDSCAPE.equals(preference.getKey())) {
            AuroraOsSystemUiUtils.restartSystemUI(getContext());
            return true;
        }
        if (KEY_QS_PANEL_STYLE.equals(preference.getKey())
                || KEY_SPLIT_QS.equals(preference.getKey())
                || "qs_tile_alternate_color".equals(preference.getKey())
                || "dual_target_tile_style".equals(preference.getKey())
                || "single_qs_tone_enabled".equals(preference.getKey())) {
            AuroraOsSystemUiUtils.showRestartDialog(getContext());
            return true;
        }
        if (isEvolutionRestartKey(preference.getKey())) {
            AuroraOsSystemUiUtils.restartSystemUI(getContext());
            return true;
        }
        return true;
    }

    private static boolean isEvolutionRestartKey(String key) {
        for (String evolutionKey : EVOLUTION_RESTART_KEYS) {
            if (evolutionKey.equals(key)) {
                return true;
            }
        }
        return false;
    }

    private static void applyEvolutionDualShadeDefaults(ContentResolver cr) {
        Settings.System.putIntForUser(
                cr, KEY_DUAL_SHADE_PORTRAIT, 1, UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(
                cr, KEY_DUAL_SHADE_LANDSCAPE, 0, UserHandle.USER_CURRENT);
    }

    private int readFramework() {
        return sanitizeFramework(
                Settings.System.getIntForUser(
                        requireContext().getContentResolver(),
                        KEY_QS_FRAMEWORK,
                        FRAMEWORK_AOSP,
                        UserHandle.USER_CURRENT));
    }

    private static int sanitizeFramework(int value) {
        if (value < FRAMEWORK_AOSP || value > FRAMEWORK_EVOLUTION) {
            return FRAMEWORK_AOSP;
        }
        return value;
    }

    private void applyFrameworkVisibility(int framework) {
        PreferenceCategory infinity = findPreference(KEY_INFINITY_CATEGORY);
        PreferenceCategory evolution = findPreference(KEY_EVOLUTION_CATEGORY);
        PreferenceCategory splitCategory = findPreference(KEY_SPLIT_CATEGORY);
        Preference aospHint = findPreference(KEY_AOSP_HINT);
        Preference risingHint = findPreference(KEY_RISING_HINT);
        if (infinity != null) {
            infinity.setEnabled(framework == FRAMEWORK_INFINITY);
            infinity.setVisible(framework == FRAMEWORK_INFINITY);
        }
        if (evolution != null) {
            evolution.setEnabled(framework == FRAMEWORK_EVOLUTION);
            evolution.setVisible(framework == FRAMEWORK_EVOLUTION);
        }
        if (splitCategory != null) {
            boolean showSplit = framework != FRAMEWORK_EVOLUTION;
            splitCategory.setVisible(showSplit);
            splitCategory.setEnabled(showSplit);
        }
        if (aospHint != null) {
            aospHint.setVisible(framework == FRAMEWORK_AOSP);
        }
        if (risingHint != null) {
            risingHint.setVisible(framework == FRAMEWORK_RISING);
        }
    }

    private void syncStyleDependentPrefs(int style) {
        SwitchPreferenceCompat split = findPreference(KEY_SPLIT_QS);
        SwitchPreferenceCompat labelHide = findPreference(KEY_QS_TILE_LABEL_HIDE);
        ListPreference panelStyle = findPreference(KEY_QS_PANEL_STYLE);

        if (split != null) {
            split.setChecked(true);
        }
        if (labelHide != null) {
            boolean hide = style == AuroraOsQsStylePreset.QS_STYLE_HYPEROS
                    || style == AuroraOsQsStylePreset.QS_STYLE_OXYGENOS;
            labelHide.setChecked(hide);
        }
        if (panelStyle != null) {
            int panel = (style == AuroraOsQsStylePreset.QS_STYLE_HYPEROS
                    || style == AuroraOsQsStylePreset.QS_STYLE_OXYGENOS) ? 1 : 0;
            panelStyle.setValue(String.valueOf(panel));
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.aurora_quicksettings);
}
