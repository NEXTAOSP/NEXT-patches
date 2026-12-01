/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.content.Context;

import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.core.BasePreferenceController;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnStart;
import com.android.settingslib.core.lifecycle.events.OnStop;

public class AuroraAliveResetSensitivityPreferenceController extends BasePreferenceController
        implements LifecycleObserver, OnStart, OnStop {
    private Preference mPreference;
    private final AuroraAliveSettingsObserver mObserver;

    public AuroraAliveResetSensitivityPreferenceController(Context context, String key) {
        super(context, key);
        mObserver = new AuroraAliveSettingsObserver(context, () -> {
            if (mPreference != null) updateState(mPreference);
        });
    }

    @Override
    public int getAvailabilityStatus() {
        return AuroraAliveSettingsObserver.isWallpaperSupported(mContext)
                ? AVAILABLE_UNSEARCHABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        mPreference = screen.findPreference(getPreferenceKey());
    }

    @Override
    public void onStart() {
        mObserver.register();
    }

    @Override
    public void onStop() {
        mObserver.unregister();
    }

    @Override
    public void updateState(Preference preference) {
        super.updateState(preference);
        preference.setEnabled(AuroraAliveSettingsObserver.isStyleEnabled(mContext)
                && AuroraAliveSettingsObserver.getRelativeSensitivity(mContext) != 0);
    }

    @Override
    public boolean handlePreferenceTreeClick(Preference preference) {
        if (!getPreferenceKey().equals(preference.getKey())) {
            return super.handlePreferenceTreeClick(preference);
        }
        AuroraAliveSettingsObserver.setRelativeSensitivity(mContext, 0);
        updateState(preference);
        return true;
    }
}
