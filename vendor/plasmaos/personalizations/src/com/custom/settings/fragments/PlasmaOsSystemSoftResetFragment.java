/*
 * Copyright (C) 2026 PlasmaOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.fragments;

import android.app.KeyguardManager;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.UserManager;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.custom.settings.utils.PlasmaOsSystemSoftResetHelper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SearchIndexable
public class PlasmaOsSystemSoftResetFragment extends SettingsPreferenceFragment
        implements Preference.OnPreferenceClickListener {

    private static final String TAG = "PlasmaOsSoftReset";
    private static final String KEY_START = "plasma_system_soft_reset_start";
    private static final int REQUEST_CONFIRM_CREDENTIAL = 7101;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    @Nullable private ProgressDialog mProgressDialog;
    private boolean mRunning;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.plasma_system_soft_reset, rootKey);
        Preference start = findPreference(KEY_START);
        if (start != null) {
            start.setOnPreferenceClickListener(this);
            if (isFactoryResetDisabled()) {
                start.setEnabled(false);
                start.setSummary(R.string.plasma_system_soft_reset_disabled_by_admin);
            }
        }
    }

    @Override
    public boolean onPreferenceClick(Preference preference) {
        if (!KEY_START.equals(preference.getKey()) || mRunning) {
            return true;
        }
        if (isFactoryResetDisabled()) {
            Toast.makeText(getContext(), R.string.plasma_system_soft_reset_disabled_by_admin,
                    Toast.LENGTH_LONG).show();
            return true;
        }
        showFirstWarning();
        return true;
    }

    private boolean isFactoryResetDisabled() {
        Context context = getContext();
        if (context == null) {
            return true;
        }
        UserManager um = context.getSystemService(UserManager.class);
        return um != null && um.hasUserRestriction(UserManager.DISALLOW_FACTORY_RESET);
    }

    private void showFirstWarning() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        new AlertDialog.Builder(context)
                .setTitle(R.string.plasma_system_soft_reset_confirm_title)
                .setMessage(R.string.plasma_system_soft_reset_confirm_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.plasma_system_soft_reset_confirm_continue,
                        (d, w) -> confirmCredentialOrRun())
                .show();
    }

    private void confirmCredentialOrRun() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        KeyguardManager km = context.getSystemService(KeyguardManager.class);
        if (km != null && km.isDeviceSecure()) {
            Intent intent = km.createConfirmDeviceCredentialIntent(
                    getString(R.string.plasma_system_soft_reset_title),
                    getString(R.string.plasma_system_soft_reset_credential_description));
            if (intent != null) {
                startActivityForResult(intent, REQUEST_CONFIRM_CREDENTIAL);
                return;
            }
        }
        showFinalWarning();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CONFIRM_CREDENTIAL
                && resultCode == android.app.Activity.RESULT_OK) {
            showFinalWarning();
        }
    }

    private void showFinalWarning() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        int count = PlasmaOsSystemSoftResetHelper.listSystemPackages(context).size();
        String message = getString(R.string.plasma_system_soft_reset_final_message, count);
        new AlertDialog.Builder(context)
                .setTitle(R.string.plasma_system_soft_reset_final_title)
                .setMessage(message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.plasma_system_soft_reset_execute,
                        (d, w) -> startSoftReset())
                .show();
    }

    private void startSoftReset() {
        Context context = getContext();
        if (context == null || mRunning) {
            return;
        }
        mRunning = true;
        final Context appContext = context.getApplicationContext();
        mProgressDialog = new ProgressDialog(context);
        mProgressDialog.setTitle(R.string.plasma_system_soft_reset_progress_title);
        mProgressDialog.setMessage(getString(R.string.plasma_system_soft_reset_progress_preparing));
        mProgressDialog.setCancelable(false);
        mProgressDialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        mProgressDialog.setIndeterminate(false);
        mProgressDialog.setMax(1);
        mProgressDialog.setProgress(0);
        mProgressDialog.show();

        mExecutor.execute(() -> {
            PlasmaOsSystemSoftResetHelper.Result result =
                    PlasmaOsSystemSoftResetHelper.clearSystemAppData(appContext,
                            (done, total, pkg, ok) -> {
                                if (getActivity() == null) {
                                    return;
                                }
                                getActivity().runOnUiThread(() -> {
                                    if (mProgressDialog == null) {
                                        return;
                                    }
                                    mProgressDialog.setMax(Math.max(total, 1));
                                    mProgressDialog.setProgress(done);
                                    mProgressDialog.setMessage(pkg);
                                });
                            });
            if (getActivity() == null) {
                reboot(appContext);
                return;
            }
            getActivity().runOnUiThread(() -> {
                if (mProgressDialog != null) {
                    try {
                        mProgressDialog.dismiss();
                    } catch (Exception ignored) {
                    }
                    mProgressDialog = null;
                }
                Toast.makeText(appContext,
                        getString(R.string.plasma_system_soft_reset_done_toast,
                                result.cleared, result.failed),
                        Toast.LENGTH_LONG).show();
                reboot(appContext);
            });
        });
    }

    private static void reboot(Context context) {
        try {
            PowerManager pm = context.getSystemService(PowerManager.class);
            if (pm != null) {
                pm.reboot("plasma_system_soft_reset");
                return;
            }
        } catch (Exception e) {
            Log.e(TAG, "reboot failed", e);
        }
        Log.e(TAG, "PowerManager unavailable; soft reset finished without reboot");
    }

    @Override
    public void onDestroy() {
        mExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.plasma_system_soft_reset);
}
