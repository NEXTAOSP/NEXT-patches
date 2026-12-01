/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.android.settings.core.BasePreferenceController;

public class AuroraAliveWallpaperPreferenceController extends BasePreferenceController
        implements Preference.OnPreferenceChangeListener {
    public AuroraAliveWallpaperPreferenceController(Context context, String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        return AuroraAliveSettingsObserver.isWallpaperSupported(mContext)
                ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public void updateState(Preference preference) {
        super.updateState(preference);
        final ListPreference list = (ListPreference) preference;
        final String value = Integer.toString(Settings.Secure.getInt(
                mContext.getContentResolver(), getPreferenceKey(), 0));
        list.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
        list.setValue(list.findIndexOfValue(value) >= 0 ? value : "0");
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object value) {
        if (!(value instanceof String selected)
                || ((ListPreference) preference).findIndexOfValue(selected) < 0) {
            return false;
        }
        final int parsed = Integer.parseInt(selected);
        if (parsed > 0 && AuroraAliveSettingsObserver.STYLE_KEY.equals(getPreferenceKey())) {
            try {
                final WallpaperManager wm = mContext.getSystemService(WallpaperManager.class);
                if (wm != null) {
                    final WallpaperInfo home = wm.getWallpaperInfo();
                    final WallpaperInfo lock = wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK);
                    if ((home != null && "org.aliveclean".equals(home.getPackageName()))
                            || (lock != null && "org.aliveclean".equals(lock.getPackageName()))) {
                        final ComponentName defaultComponent = wm.getDefaultWallpaperComponent(mContext);
                        if (defaultComponent != null) {
                            wm.setWallpaperComponentWithFlags(defaultComponent,
                                    WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                        } else {
                            wm.clear(WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            Settings.Secure.putInt(mContext.getContentResolver(),
                    Settings.Secure.DOZE_ALWAYS_ON_WALLPAPER_ENABLED, 1);
        }
        return Settings.Secure.putInt(mContext.getContentResolver(), getPreferenceKey(), parsed);
    }
}
