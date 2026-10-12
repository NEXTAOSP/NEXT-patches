/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.fragments;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SearchIndexable
public class AuroraOsPrivacyProtectionFragment extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private static final String KEY_APP_JUMP_PROMPT = "aurora_app_jump_prompt";
    private static final String KEY_KEYBOX_IMPORT = "aurora_keybox_import";
    private static final String KEY_KEYBOX_FETCH = "aurora_keybox_fetch_community";

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private KeyboxDataPreference mKeyboxPref;
    private Preference mFetchPref;
    private boolean mFetching;

    private final ActivityResultLauncher<Intent> mKeyboxPicker =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null
                        && mKeyboxPref != null) {
                    mKeyboxPref.handleFileSelected(result.getData().getData());
                    refreshKeyboxSummaries();
                }
            });

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.aurora_privacy_protection, rootKey);
        SwitchPreferenceCompat toggle = findPreference(KEY_APP_JUMP_PROMPT);
        if (toggle != null) {
            toggle.setChecked(isAppJumpPromptEnabled());
            toggle.setOnPreferenceChangeListener(this);
        }

        mKeyboxPref = findPreference(KEY_KEYBOX_IMPORT);
        if (mKeyboxPref != null) {
            mKeyboxPref.setFilePickerLauncher(mKeyboxPicker);
            mKeyboxPref.setOnPreferenceChangeListener((preference, newValue) -> {
                refreshKeyboxSummaries();
                return true;
            });
        }

        mFetchPref = findPreference(KEY_KEYBOX_FETCH);
        if (mFetchPref != null) {
            mFetchPref.setOnPreferenceClickListener(preference -> {
                fetchCommunityKeybox();
                return true;
            });
        }

        refreshKeyboxSummaries();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshKeyboxSummaries();
    }

    @Override
    public void onDestroy() {
        mExecutor.shutdownNow();
        super.onDestroy();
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

    private void fetchCommunityKeybox() {
        if (mFetching || mFetchPref == null) {
            return;
        }
        // Class only present when AURORA_BKA_HIDE applied KeyboxDataPreference.
        if (findPreference(KEY_KEYBOX_IMPORT) == null) {
            return;
        }
        mFetching = true;
        mFetchPref.setEnabled(false);
        mFetchPref.setSummary(R.string.aurora_keybox_fetching);

        final android.content.Context appCtx = requireContext().getApplicationContext();
        mExecutor.execute(() -> {
            String error = null;
            boolean ok = false;
            try {
                String xml = KeyboxDataPreference.fetchCommunityKeyboxXml();
                if (xml != null && KeyboxDataPreference.applyXmlIfValid(appCtx, xml)) {
                    ok = true;
                } else {
                    error = appCtx.getString(R.string.aurora_keybox_fetch_invalid);
                }
            } catch (Exception e) {
                error = appCtx.getString(R.string.aurora_keybox_fetch_failed,
                        e.getMessage() != null ? e.getMessage() : "error");
            }
            final boolean success = ok;
            final String errMsg = error;
            Activity activity = getActivity();
            if (activity == null) {
                return;
            }
            activity.runOnUiThread(() -> {
                mFetching = false;
                if (mFetchPref != null) {
                    mFetchPref.setEnabled(true);
                }
                if (success) {
                    Toast.makeText(appCtx, R.string.aurora_keybox_fetch_ok, Toast.LENGTH_SHORT).show();
                } else if (errMsg != null) {
                    Toast.makeText(appCtx, errMsg, Toast.LENGTH_LONG).show();
                }
                refreshKeyboxSummaries();
            });
        });
    }

    private void refreshKeyboxSummaries() {
        if (mKeyboxPref == null && mFetchPref == null) {
            return;
        }
        boolean has = KeyboxDataPreference.hasKeybox(requireContext());
        if (mKeyboxPref != null) {
            mKeyboxPref.setSummary(has
                    ? R.string.aurora_keybox_loaded_summary
                    : R.string.aurora_keybox_import_summary);
        }
        if (mFetchPref != null && !mFetching) {
            mFetchPref.setSummary(has
                    ? R.string.aurora_keybox_fetch_community_summary_loaded
                    : R.string.aurora_keybox_fetch_community_summary);
        }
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
            new BaseSearchIndexProvider(R.xml.aurora_privacy_protection);
}
