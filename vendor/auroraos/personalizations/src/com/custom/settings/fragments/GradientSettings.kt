/*
 * SPDX-FileCopyrightText: crDroid Android Project / AuroraAOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.custom.settings.fragments

import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import androidx.preference.Preference
import com.android.internal.logging.nano.MetricsProto
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable

@SearchIndexable
class GradientSettings : SettingsPreferenceFragment() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.aurora_gradient_settings, rootKey)
        val modePref = findPreference<Preference>(KEY_MODE)
        modePref?.setOnPreferenceChangeListener { _, newValue ->
            updateCustomColorPrefs((newValue as? String)?.toIntOrNull() == 1)
            true
        }
        syncCustomColorPrefsFromSetting()
    }

    override fun onResume() {
        super.onResume()
        syncCustomColorPrefsFromSetting()
    }

    private fun syncCustomColorPrefsFromSetting() {
        val mode = Settings.System.getIntForUser(
            requireContext().contentResolver,
            KEY_MODE,
            0,
            UserHandle.USER_CURRENT,
        )
        updateCustomColorPrefs(mode == 1)
    }

    private fun updateCustomColorPrefs(enabled: Boolean) {
        findPreference<Preference>(KEY_START)?.isEnabled = enabled
        findPreference<Preference>(KEY_END)?.isEnabled = enabled
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.VIEW_UNKNOWN

    companion object {
        private const val KEY_MODE = "custom_gradient_color_mode"
        private const val KEY_START = "custom_gradient_start_color"
        private const val KEY_END = "custom_gradient_end_color"

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER = BaseSearchIndexProvider(R.xml.aurora_gradient_settings)
    }
}
