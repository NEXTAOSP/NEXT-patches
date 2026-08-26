/*
 * PlasmaOS Plus — power menu style and action toggles.
 */
package com.custom.settings.fragments;

import android.content.Context;
import android.os.Bundle;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.SwitchPreference;

import com.android.internal.custom.app.LineageGlobalActions;
import com.android.internal.logging.nano.MetricsProto;
import com.android.internal.util.voltage.PowerMenuConstants;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

@SearchIndexable
public class PlasmaOsPowerMenuSettingsFragment extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    public static final String SECURE_STYLE = "plasma_powermenu_style";

    private LineageGlobalActions mLineageGlobalActions;
    private ListPreference mStylePref;
    private PreferenceCategory mActionsCategory;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.plasma_powermenu_settings, rootKey);
        mLineageGlobalActions = getContext().getSystemService(LineageGlobalActions.class);
        mStylePref = findPreference("plasma_powermenu_style");
        mActionsCategory = findPreference("plasma_powermenu_actions_category");
        if (mStylePref != null) {
            mStylePref.setOnPreferenceChangeListener(this);
            syncStyleSummary();
        }
        buildActionToggles();
    }

    private void buildActionToggles() {
        if (mActionsCategory == null || mLineageGlobalActions == null) {
            return;
        }
        mActionsCategory.removeAll();
        Context ctx = getContext();
        for (String action : PowerMenuConstants.getAllActions()) {
            if (PowerMenuConstants.GLOBAL_ACTION_KEY_POWER.equals(action)
                    || PowerMenuConstants.GLOBAL_ACTION_KEY_RESTART.equals(action)
                    || PowerMenuConstants.GLOBAL_ACTION_KEY_EMERGENCY.equals(action)
                    || PowerMenuConstants.GLOBAL_ACTION_KEY_LOCKDOWN.equals(action)) {
                continue;
            }
            SwitchPreference pref = new SwitchPreference(ctx);
            pref.setKey("pm_action_" + action);
            pref.setTitle(actionLabel(action));
            pref.setChecked(mLineageGlobalActions.userConfigContains(action));
            pref.setOnPreferenceChangeListener(this);
            mActionsCategory.addPreference(pref);
        }
    }

    private CharSequence actionLabel(String action) {
        switch (action) {
            case PowerMenuConstants.GLOBAL_ACTION_KEY_SCREENSHOT:
                return getString(R.string.plasma_powermenu_action_screenshot);
            case PowerMenuConstants.GLOBAL_ACTION_KEY_AIRPLANE:
                return getString(R.string.plasma_powermenu_action_airplane);
            case PowerMenuConstants.GLOBAL_ACTION_KEY_USERS:
                return getString(R.string.plasma_powermenu_action_users);
            case PowerMenuConstants.GLOBAL_ACTION_KEY_BUGREPORT:
                return getString(R.string.plasma_powermenu_action_bugreport);
            case PowerMenuConstants.GLOBAL_ACTION_KEY_DEVICECONTROLS:
                return getString(R.string.plasma_powermenu_action_devicecontrols);
            case PowerMenuConstants.GLOBAL_ACTION_KEY_SETTINGS:
                return getString(R.string.plasma_powermenu_action_settings);
            default:
                return action;
        }
    }

    private void syncStyleSummary() {
        if (mStylePref == null) {
            return;
        }
        CharSequence entry = mStylePref.getEntry();
        if (entry != null) {
            mStylePref.setSummary(getString(R.string.plasma_powermenu_style_summary_fmt, entry));
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        final String key = preference.getKey();
        if ("plasma_powermenu_style".equals(key)) {
            int style = Integer.parseInt((String) newValue);
            Settings.Secure.putInt(getContentResolver(), SECURE_STYLE, style);
            syncStyleSummary();
            return true;
        }
        if (key != null && key.startsWith("pm_action_") && mLineageGlobalActions != null) {
            String action = key.substring("pm_action_".length());
            mLineageGlobalActions.updateUserConfig((Boolean) newValue, action);
            return true;
        }
        return false;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mStylePref != null) {
            int style = Settings.Secure.getInt(getContentResolver(), SECURE_STYLE, 5);
            mStylePref.setValue(String.valueOf(style));
            syncStyleSummary();
        }
        buildActionToggles();
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.plasma_powermenu_settings);
}
