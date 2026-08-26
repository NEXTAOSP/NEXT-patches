/*
 * Copyright (C) 2026 PlasmaOS
 */
package com.custom.settings.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.UserManager;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.custom.settings.utils.PlasmaOsRootHelper;

@SearchIndexable
public class PlasmaOsRootSettingsFragment extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener, Preference.OnPreferenceClickListener {

    private static final String KEY_ROOT_ENABLED = "plasma_root_enabled";
    private static final String KEY_ADB_ROOT = "plasma_root_adb_root";
    private static final String KEY_MANAGER = "plasma_root_open_manager";

    private SwitchPreferenceCompat mRootEnabled;
    private SwitchPreferenceCompat mAdbRoot;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.plasma_root_settings, rootKey);

        mRootEnabled = findPreference(KEY_ROOT_ENABLED);
        if (mRootEnabled != null) {
            mRootEnabled.setChecked(PlasmaOsRootHelper.isRootEnabled(requireContext()));
            mRootEnabled.setOnPreferenceChangeListener(this);
            UserManager um = requireContext().getSystemService(UserManager.class);
            if (um != null && um.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES)) {
                mRootEnabled.setEnabled(false);
            }
        }

        mAdbRoot = findPreference(KEY_ADB_ROOT);
        if (mAdbRoot != null) {
            mAdbRoot.setChecked(PlasmaOsRootHelper.isAdbRootEnabled(requireContext()));
            mAdbRoot.setOnPreferenceChangeListener(this);
        }

        Preference manager = findPreference(KEY_MANAGER);
        if (manager != null) {
            manager.setOnPreferenceClickListener(this);
        }

        updateChildPreferencesEnabled();
        updateManagerSummary();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mRootEnabled != null) {
            mRootEnabled.setChecked(PlasmaOsRootHelper.isRootEnabled(requireContext()));
        }
        if (mAdbRoot != null) {
            mAdbRoot.setChecked(PlasmaOsRootHelper.isAdbRootEnabled(requireContext()));
        }
        PlasmaOsRootHelper.ensureManagerHiddenFromDetection(requireContext());
        updateChildPreferencesEnabled();
        updateManagerSummary();
    }

    private void updateChildPreferencesEnabled() {
        boolean rootOn = PlasmaOsRootHelper.isRootEnabled(requireContext());
        if (mAdbRoot != null) {
            mAdbRoot.setEnabled(rootOn);
        }
        Preference manager = findPreference(KEY_MANAGER);
        if (manager != null) {
            manager.setEnabled(rootOn);
        }
    }

    private void updateManagerSummary() {
        Preference manager = findPreference(KEY_MANAGER);
        if (manager == null) {
            return;
        }
        if (PlasmaOsRootHelper.isManagerInstalled(requireContext())) {
            manager.setSummary(R.string.plasma_root_open_manager_summary_installed);
        } else {
            manager.setSummary(R.string.plasma_root_open_manager_summary_download);
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (KEY_ROOT_ENABLED.equals(preference.getKey())) {
            boolean enabled = (Boolean) newValue;
            showRootRebootDialog(enabled);
            return false;
        }
        if (KEY_ADB_ROOT.equals(preference.getKey())) {
            boolean enabled = (Boolean) newValue;
            PlasmaOsRootHelper.setAdbRootEnabled(requireContext(), enabled);
            Toast.makeText(requireContext(),
                    enabled ? R.string.plasma_root_adb_root_enabled_toast
                            : R.string.plasma_root_adb_root_disabled_toast,
                    Toast.LENGTH_SHORT).show();
            return true;
        }
        return false;
    }

    private void showRootRebootDialog(boolean enabled) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.plasma_root_master_reboot_title)
                .setMessage(enabled
                        ? R.string.plasma_root_master_enable_reboot_message
                        : R.string.plasma_root_master_disable_reboot_message)
                .setPositiveButton(R.string.plasma_root_master_reboot_now, (dialog, which) -> {
                    PlasmaOsRootHelper.setRootEnabled(requireContext(), enabled);
                    if (mRootEnabled != null) {
                        mRootEnabled.setChecked(enabled);
                    }
                    updateChildPreferencesEnabled();
                    PowerManager pm = requireContext().getSystemService(PowerManager.class);
                    if (pm != null) {
                        pm.reboot(null);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public boolean onPreferenceClick(Preference preference) {
        if (KEY_MANAGER.equals(preference.getKey())) {
            if (PlasmaOsRootHelper.isManagerInstalled(requireContext())) {
                PlasmaOsRootHelper.ensureManagerHiddenFromDetection(requireContext());
                startActivity(PlasmaOsRootHelper.managerIntent(requireContext()));
            } else {
                try {
                    startActivity(PlasmaOsRootHelper.managerDownloadIntent());
                } catch (Exception e) {
                    Toast.makeText(requireContext(), R.string.plasma_root_manager_download_failed,
                            Toast.LENGTH_LONG).show();
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.plasma_root_settings);
}
