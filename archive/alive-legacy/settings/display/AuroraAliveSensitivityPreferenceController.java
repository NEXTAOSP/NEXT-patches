/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.core.SliderPreferenceController;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnStart;
import com.android.settingslib.core.lifecycle.events.OnStop;
import com.android.settingslib.widget.SliderPreference;

public class AuroraAliveSensitivityPreferenceController extends SliderPreferenceController
        implements LifecycleObserver, OnStart, OnStop {
    private SliderPreference mPreference;
    private final AuroraAliveSettingsObserver mObserver;

    public AuroraAliveSensitivityPreferenceController(@NonNull Context context,
            @NonNull String key) {
        super(context, key);
        mObserver = new AuroraAliveSettingsObserver(context, () -> {
            if (mPreference != null) updateState(mPreference);
        });
    }

    @Override
    public int getAvailabilityStatus() {
        return AuroraAliveSettingsObserver.isWallpaperSupported(mContext)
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
        if (mPreference != null) {
            mPreference.setMin(getMin());
            mPreference.setMax(getMax());
            mPreference.setSliderIncrement(1);
            mPreference.setHapticFeedbackMode(SliderPreference.HAPTIC_FEEDBACK_MODE_ON_ENDS);
        }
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
        final boolean enabled = AuroraAliveSettingsObserver.isStyleEnabled(mContext);
        preference.setEnabled(enabled);
        final int relative = AuroraAliveSettingsObserver.getRelativeSensitivity(mContext);
        final CharSequence label = formatRelative(enabled, relative);
        preference.setSummary(label);
        if (preference instanceof SliderPreference slider) {
            slider.setSliderStateDescription(formatSigned(relative));
        }
    }

    @Override
    public int getSliderPosition() {
        return AuroraAliveSettingsObserver.getRelativeSensitivity(mContext)
                + AuroraAliveSettingsObserver.SLIDER_OFFSET;
    }

    @Override
    public boolean setSliderPosition(int position) {
        final int relative = position - AuroraAliveSettingsObserver.SLIDER_OFFSET;
        final boolean saved = AuroraAliveSettingsObserver.setRelativeSensitivity(
                mContext, relative);
        if (saved && mPreference != null) {
            updateState(mPreference);
        }
        return saved;
    }

    @Override
    public int getMin() {
        return 0;
    }

    @Override
    public int getMax() {
        return AuroraAliveSettingsObserver.MAX_SENSITIVITY
                - AuroraAliveSettingsObserver.MIN_SENSITIVITY;
    }

    private CharSequence formatRelative(boolean enabled, int relative) {
        if (!enabled) {
            return mContext.getText(R.string.aurora_alive_wallpaper_sensitivity_disabled);
        }
        if (relative == 0) {
            return mContext.getText(R.string.aurora_alive_wallpaper_sensitivity_default);
        }
        return formatSigned(relative);
    }

    private static String formatSigned(int relative) {
        return relative > 0 ? "+" + relative : Integer.toString(relative);
    }
}
