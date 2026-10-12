/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.fragments;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.internal.util.lunaris.Utils;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.custom.settings.utils.AuroraOsUdfpsUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

@SearchIndexable
public class UdfpsCustomization extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private static final String TAG = "UdfpsCustomization";
    private static final String KEY_ICON_TYPE = "udfps_icon_type";
    private static final String KEY_ICON_AOD = "udfps_icon_aod";
    private static final String KEY_ICON_PICKER = "udfps_icon_picker";
    private static final String KEY_CUSTOM_ICON = "udfps_custom_icon_select";
    private static final int REQUEST_PICK_ICON = 10003;
    private static final int ICON_TYPE_PREBUILT = 0;
    private static final int ICON_TYPE_CUSTOM = 1;

    private ListPreference mIconType;
    private SwitchPreference mIconAod;
    private Preference mIconPicker;
    private Preference mCustomIconSelect;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.aurora_udfps, rootKey);

        mIconType = findPreference(KEY_ICON_TYPE);
        mIconAod = findPreference(KEY_ICON_AOD);
        mIconPicker = findPreference(KEY_ICON_PICKER);
        mCustomIconSelect = findPreference(KEY_CUSTOM_ICON);

        if (mIconType != null) {
            mIconType.setOnPreferenceChangeListener(this);
            int iconType = Settings.System.getIntForUser(
                    requireContext().getContentResolver(),
                    Settings.System.UDFPS_ICON_TYPE,
                    ICON_TYPE_PREBUILT,
                    UserHandle.USER_CURRENT);
            mIconType.setValue(String.valueOf(iconType));
            mIconType.setSummary(mIconType.getEntry());
        }

        if (mIconAod != null) {
            boolean aodEnabled = Settings.System.getIntForUser(
                    requireContext().getContentResolver(),
                    Settings.System.UDFPS_ICON_AOD,
                    0,
                    UserHandle.USER_CURRENT) != 0;
            mIconAod.setChecked(aodEnabled);
            mIconAod.setOnPreferenceChangeListener((preference, newValue) -> {
                Settings.System.putIntForUser(
                        requireContext().getContentResolver(),
                        Settings.System.UDFPS_ICON_AOD,
                        (Boolean) newValue ? 1 : 0,
                        UserHandle.USER_CURRENT);
                return true;
            });
        }

        boolean iconsPkgInstalled =
                Utils.isPackageInstalled(requireContext(), "com.lunaris.udfps.icons");
        if (!iconsPkgInstalled) {
            if (mIconType != null) {
                mIconType.setEnabled(false);
            }
            if (mIconAod != null) {
                mIconAod.setEnabled(false);
            }
            if (mIconPicker != null) {
                mIconPicker.setEnabled(false);
            }
            if (mCustomIconSelect != null) {
                mCustomIconSelect.setEnabled(false);
            }
        }

        updateForIconType(currentIconType());
    }

    private int currentIconType() {
        return Settings.System.getIntForUser(
                requireContext().getContentResolver(),
                Settings.System.UDFPS_ICON_TYPE,
                ICON_TYPE_PREBUILT,
                UserHandle.USER_CURRENT);
    }

    private void updateForIconType(int iconType) {
        boolean prebuilt = iconType == ICON_TYPE_PREBUILT;
        boolean custom = iconType == ICON_TYPE_CUSTOM;
        if (mIconPicker != null) {
            mIconPicker.setEnabled(prebuilt);
        }
        if (mCustomIconSelect != null) {
            mCustomIconSelect.setEnabled(custom);
            if (custom) {
                String path = Settings.System.getStringForUser(
                        requireContext().getContentResolver(),
                        Settings.System.UDFPS_CUSTOM_FP_ICON_PATH,
                        UserHandle.USER_CURRENT);
                mCustomIconSelect.setSummary(
                        path != null && !path.isEmpty()
                                ? R.string.aurora_udfps_custom_icon_selected
                                : R.string.aurora_udfps_custom_icon_select_summary);
            }
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        ContentResolver resolver = requireContext().getContentResolver();
        String key = preference.getKey();

        if (KEY_ICON_TYPE.equals(key)) {
            int value = Integer.parseInt(String.valueOf(newValue));
            Settings.System.putIntForUser(
                    resolver, Settings.System.UDFPS_ICON_TYPE, value, UserHandle.USER_CURRENT);
            if (mIconType != null) {
                int index = mIconType.findIndexOfValue(String.valueOf(newValue));
                if (index >= 0) {
                    mIconType.setSummary(mIconType.getEntries()[index]);
                }
            }
            updateForIconType(value);
            return true;
        }

        return true;
    }

    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        if (preference != null && KEY_CUSTOM_ICON.equals(preference.getKey())) {
            try {
                Intent intent = new Intent(Intent.ACTION_PICK);
                intent.setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
                intent.putExtra(Intent.EXTRA_MIME_TYPES,
                        new String[]{"image/gif", "image/webp", "image/png", "image/jpeg"});
                startActivityForResult(intent, REQUEST_PICK_ICON);
                return true;
            } catch (Exception e) {
                Log.e(TAG, "Failed to open picker", e);
                Toast.makeText(getContext(), R.string.aurora_udfps_picker_error, Toast.LENGTH_LONG)
                        .show();
                return true;
            }
        }
        return super.onPreferenceTreeClick(preference);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent result) {
        super.onActivityResult(requestCode, resultCode, result);
        if (requestCode != REQUEST_PICK_ICON) {
            return;
        }
        if (resultCode != Activity.RESULT_OK || result == null || result.getData() == null) {
            Toast.makeText(getContext(), R.string.aurora_udfps_custom_icon_error, Toast.LENGTH_SHORT)
                    .show();
            return;
        }

        Uri imageUri = result.getData();
        new Thread(() -> {
            String savedPath = AuroraOsUdfpsUtils.saveCustomIcon(requireContext(), imageUri);
            requireActivity().runOnUiThread(() -> {
                if (savedPath == null) {
                    Toast.makeText(getContext(), R.string.aurora_udfps_custom_icon_error,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                File file = new File(savedPath);
                if (!file.exists() || !file.canRead()) {
                    Toast.makeText(getContext(), R.string.aurora_udfps_custom_icon_error,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                Settings.System.putStringForUser(
                        requireContext().getContentResolver(),
                        Settings.System.UDFPS_CUSTOM_FP_ICON_PATH,
                        savedPath,
                        UserHandle.USER_CURRENT);
                if (mCustomIconSelect != null) {
                    mCustomIconSelect.setSummary(R.string.aurora_udfps_custom_icon_selected);
                }
                Toast.makeText(getContext(), R.string.aurora_udfps_custom_icon_success,
                        Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.aurora_udfps) {

                @Override
                public List<String> getNonIndexableKeys(Context context) {
                    List<String> keys = super.getNonIndexableKeys(context);
                    if (!Utils.isPackageInstalled(context, "com.lunaris.udfps.icons")) {
                        keys.add(KEY_ICON_TYPE);
                        keys.add(KEY_ICON_AOD);
                        keys.add(KEY_ICON_PICKER);
                        keys.add(KEY_CUSTOM_ICON);
                    }
                    return keys;
                }
            };
}
