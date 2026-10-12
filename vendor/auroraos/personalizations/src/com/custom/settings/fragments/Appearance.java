/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.custom.settings.fragments;

import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

@SearchIndexable
public class Appearance extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.aurora_appearance, rootKey);
        Preference animStyle = findPreference("system_animation_style");
        if (animStyle != null) {
            animStyle.setOnPreferenceChangeListener(this);
        }
        Preference bubbles = findPreference("aurora_notif_bubbles");
        if (bubbles != null) {
            bubbles.setOnPreferenceChangeListener(this);
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if ("system_animation_style".equals(preference.getKey())) {
            Toast.makeText(
                    getContext(),
                    R.string.system_animation_style_applied_hint,
                    Toast.LENGTH_LONG).show();
        }
        if ("aurora_notif_bubbles".equals(preference.getKey()) && Boolean.TRUE.equals(newValue)) {
            Settings.Secure.putInt(getContentResolver(), Settings.Secure.NOTIFICATION_BUBBLES, 1);
        }
        return true;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.aurora_appearance);
}
