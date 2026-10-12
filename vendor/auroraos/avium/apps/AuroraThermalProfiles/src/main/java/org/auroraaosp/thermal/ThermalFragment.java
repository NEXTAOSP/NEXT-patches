package org.auroraaosp.thermal;

import android.os.Bundle;
import android.os.SystemProperties;
import android.util.Log;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

public class ThermalFragment extends PreferenceFragmentCompat
        implements Preference.OnPreferenceChangeListener {
    private static final String TAG = "PlasmaThermal";
    private static final String KEY_PROFILE = "thermal_profile";
    private static final String PROP = "persist.sys.aurora.thermal_profile";
    private static final String XIAOMI_SCONFIG =
            "/sys/class/thermal/thermal_message/sconfig";

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.thermal_preferences, rootKey);
        ListPreference pref = findPreference(KEY_PROFILE);
        if (pref == null) {
            return;
        }
        String current = SystemProperties.get(PROP, "0");
        pref.setValue(current);
        pref.setSummary(pref.getEntry());
        pref.setOnPreferenceChangeListener(this);
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (!KEY_PROFILE.equals(preference.getKey())) {
            return false;
        }
        String value = String.valueOf(newValue);
        SystemProperties.set(PROP, value);
        maybeWriteSconfig(value);
        if (preference instanceof ListPreference) {
            ListPreference list = (ListPreference) preference;
            list.setValue(value);
            list.setSummary(list.getEntry());
        }
        return true;
    }

    private static void maybeWriteSconfig(String value) {
        File node = new File(XIAOMI_SCONFIG);
        if (!node.exists() || !node.canWrite()) {
            return;
        }
        try (FileWriter writer = new FileWriter(node)) {
            writer.write(value);
        } catch (IOException e) {
            Log.w(TAG, "sconfig write skipped", e);
        }
    }
}
