/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.content.Context;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.core.TogglePreferenceController;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnStart;
import com.android.settingslib.core.lifecycle.events.OnStop;

public class AuroraAliveAodMotionPreferenceController extends TogglePreferenceController
        implements LifecycleObserver, OnStart, OnStop {
    private Preference mPreference;
    private final AuroraAliveSettingsObserver mObserver;

    public AuroraAliveAodMotionPreferenceController(Context context, String key) {
        super(context, key);
        mObserver = new AuroraAliveSettingsObserver(context, () -> {
            if (mPreference != null) updateState(mPreference);
        });
    }

    @Override
    public int getAvailabilityStatus() {
        return AuroraAliveSettingsObserver.supportsAodWallpaper(mContext)
                ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public int getSliceHighlightMenuRes() {
        return R.string.menu_key_display;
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
    public boolean isChecked() {
        return Settings.Secure.getInt(mContext.getContentResolver(), getPreferenceKey(), 1) == 1;
    }

    @Override
    public boolean setChecked(boolean isChecked) {
        return Settings.Secure.putInt(mContext.getContentResolver(), getPreferenceKey(),
                isChecked ? 1 : 0);
    }

    @Override
    public void updateState(Preference preference) {
        super.updateState(preference);
        final boolean ready = AuroraAliveSettingsObserver.isStyleEnabled(mContext)
                && AuroraAliveSettingsObserver.isAodWallpaperActive(mContext);
        preference.setEnabled(ready);
        preference.setSummary(ready
                ? R.string.aurora_alive_wallpaper_aod_motion_summary
                : R.string.aurora_alive_wallpaper_aod_motion_unavailable);
    }
}
