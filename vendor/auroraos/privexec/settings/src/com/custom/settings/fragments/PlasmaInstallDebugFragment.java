package com.custom.settings.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.SubSettings;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import org.json.JSONArray;
import org.json.JSONObject;

@SearchIndexable
public class PlasmaInstallDebugFragment extends SettingsPreferenceFragment {

    public static final String SECURE_STEALTH_APPS = "aurora_privexec_stealth_apps";
    public static final String SECURE_GRANTED_APPS = "aurora_privexec_granted";
    private static final String KEY_GRANT_LIST = "aurora_privexec_grant_list";
    private static final String KEY_KSU_PAGE = "aurora_ksu_grant_settings";

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.aurora_install_debug_settings, rootKey);
        Preference grant = findPreference(KEY_GRANT_LIST);
        if (grant != null) {
            grant.setOnPreferenceClickListener(p -> {
                openPicker(AuroraPrivexecAppPickerSettings.MODE_GRANT,
                        getString(R.string.aurora_privexec_grant_list_title));
                return true;
            });
        }
        Preference ksu = findPreference(KEY_KSU_PAGE);
        if (ksu != null) {
            ksu.setOnPreferenceClickListener(p -> {
                Intent intent = new Intent(getActivity(), SubSettings.class);
                intent.putExtra(":settings:show_fragment",
                        AuroraKsuGrantFragment.class.getName());
                intent.putExtra(":settings:show_fragment_title",
                        getString(R.string.aurora_ksu_grant_page_title));
                startActivity(intent);
                return true;
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshGrantSummary();
    }

    private void openPicker(String mode, String title) {
        Bundle args = new Bundle();
        args.putString(AuroraPrivexecAppPickerSettings.ARG_MODE, mode);
        Intent intent = new Intent(getActivity(), SubSettings.class);
        intent.putExtra(":settings:show_fragment",
                AuroraPrivexecAppPickerSettings.class.getName());
        intent.putExtra(":settings:show_fragment_title", title);
        intent.putExtra(":settings:show_fragment_args", args);
        startActivity(intent);
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    private void refreshGrantSummary() {
        Preference list = findPreference(KEY_GRANT_LIST);
        if (list == null) {
            return;
        }
        int n = countPkgs(Settings.Secure.getString(getContentResolver(), SECURE_GRANTED_APPS));
        list.setSummary(n == 0
                ? getString(R.string.aurora_privexec_grant_empty)
                : getString(R.string.hide_applist_selected_count, n));
    }

    private static int countPkgs(String raw) {
        if (raw == null || raw.isEmpty()) {
            return 0;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            int n = 0;
            for (int i = 0; i < arr.length(); i++) {
                Object v = arr.opt(i);
                if (v instanceof String && !((String) v).trim().isEmpty()) {
                    n++;
                } else if (v instanceof JSONObject) {
                    if (!((JSONObject) v).optString("pkg").trim().isEmpty()) {
                        n++;
                    }
                }
            }
            return n;
        } catch (Exception e) {
            return 0;
        }
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.aurora_install_debug_settings);
}
