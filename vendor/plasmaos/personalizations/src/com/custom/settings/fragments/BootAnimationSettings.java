/*
 * Copyright (C) 2026 PlasmaOS
 *
 * Licensed under the Apache License, Version 2.0
 */
package com.custom.settings.fragments;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.custom.settings.utils.BootAnimationUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

@SearchIndexable
public class BootAnimationSettings extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private static final String KEY_STYLE = "boot_animation_style";
    private static final String KEY_CUSTOM = "boot_animation_custom";

    private ListPreference mStylePreference;
    private ActivityResultLauncher<String[]> mPickZipLauncher;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mPickZipLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                this::onCustomZipPicked);
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        if (!BootAnimationUtils.isSelectorEnabled()) {
            getPreferenceScreen().removeAll();
            Toast.makeText(getContext(), R.string.plasma_boot_animation_disabled, Toast.LENGTH_LONG)
                    .show();
            return;
        }

        setPreferencesFromResource(R.xml.plasma_boot_animation, rootKey);
        requireActivity().setTitle(R.string.plasma_boot_animation_title);

        mStylePreference = findPreference(KEY_STYLE);
        if (mStylePreference != null) {
            filterAvailableStyles();
            mStylePreference.setOnPreferenceChangeListener(this);
            updateStyleSummary();
        }

        Preference custom = findPreference(KEY_CUSTOM);
        if (custom != null) {
            custom.setOnPreferenceClickListener(pref -> {
                mPickZipLauncher.launch(new String[] {"application/zip", "application/x-zip-compressed"});
                return true;
            });
        }
    }

    private void filterAvailableStyles() {
        CharSequence[] entries = mStylePreference.getEntries();
        CharSequence[] values = mStylePreference.getEntryValues();
        List<CharSequence> filteredEntries = new ArrayList<>();
        List<CharSequence> filteredValues = new ArrayList<>();

        for (int i = 0; i < values.length; i++) {
            int style = Integer.parseInt(values[i].toString());
            if (style == BootAnimationUtils.STYLE_CUSTOM
                    || BootAnimationUtils.isStyleAvailable(style)) {
                filteredEntries.add(entries[i]);
                filteredValues.add(values[i]);
            }
        }

        mStylePreference.setEntries(filteredEntries.toArray(new CharSequence[0]));
        mStylePreference.setEntryValues(filteredValues.toArray(new CharSequence[0]));
        mStylePreference.setValue(Integer.toString(BootAnimationUtils.getStyle()));
    }

    private void updateStyleSummary() {
        if (mStylePreference == null) {
            return;
        }
        int style = BootAnimationUtils.getStyle();
        mStylePreference.setSummary(BootAnimationUtils.getStyleLabel(getContext(), style));
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (!KEY_STYLE.equals(preference.getKey())) {
            return true;
        }
        int style = Integer.parseInt((String) newValue);
        BootAnimationUtils.setStyle(style);
        requireContext().sendBroadcast(new Intent(BootAnimationUtils.ACTION_STYLE_CHANGED));
        updateStyleSummary();
        Toast.makeText(getContext(), R.string.plasma_boot_animation_applied, Toast.LENGTH_LONG)
                .show();
        return true;
    }

    private void onCustomZipPicked(@Nullable Uri uri) {
        if (uri == null || getContext() == null) {
            return;
        }
        File dest = new File(BootAnimationUtils.CUSTOM_BOOTANIMATION_FILE);
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (InputStream in = getContext().getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(dest)) {
            if (in == null) {
                throw new IllegalStateException("cannot open zip");
            }
            byte[] buf = new byte[8192];
            int read;
            while ((read = in.read(buf)) != -1) {
                out.write(buf, 0, read);
            }
            dest.setReadable(true, false);
        } catch (Exception e) {
            Toast.makeText(getContext(), R.string.plasma_boot_animation_apply_error,
                    Toast.LENGTH_LONG).show();
            return;
        }

        BootAnimationUtils.setStyle(BootAnimationUtils.STYLE_CUSTOM);
        requireContext().sendBroadcast(new Intent(BootAnimationUtils.ACTION_STYLE_CHANGED));
        if (mStylePreference != null) {
            filterAvailableStyles();
            mStylePreference.setValue(Integer.toString(BootAnimationUtils.STYLE_CUSTOM));
            updateStyleSummary();
        }
        Toast.makeText(getContext(), R.string.plasma_boot_animation_applied, Toast.LENGTH_LONG)
                .show();
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.plasma_boot_animation);
}
