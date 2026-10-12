package com.custom.settings.fragments;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.SystemProperties;
import android.provider.Settings;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

@SearchIndexable
public class PlasmaInstallDebugFragment extends SettingsPreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    public static final String SECURE_STEALTH_APPS = "plasma_privexec_stealth_apps";
    private static final String KEY_ADB_ROOT = "plasma_adb_root_ok";
    private static final String KEY_ADD_APP = "plasma_privexec_add_stealth_app";
    private static final String KEY_LIST = "plasma_privexec_stealth_list";

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.plasma_install_debug_settings, rootKey);

        SwitchPreferenceCompat adbRoot = findPreference(KEY_ADB_ROOT);
        if (adbRoot != null) {
            adbRoot.setChecked("1".equals(SystemProperties.get("persist.sys.adb.root_ok", "1")));
            adbRoot.setOnPreferenceChangeListener(this);
        }
        Preference add = findPreference(KEY_ADD_APP);
        if (add != null) {
            add.setOnPreferenceClickListener(p -> {
                showAddAppDialog();
                return true;
            });
        }
        refreshListSummary();
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (KEY_ADB_ROOT.equals(preference.getKey())) {
            boolean on = Boolean.TRUE.equals(newValue);
            try {
                SystemProperties.set("persist.sys.adb.root_ok", on ? "1" : "0");
            } catch (Exception e) {
                Toast.makeText(getContext(), e.getMessage(), Toast.LENGTH_SHORT).show();
                return false;
            }
            return true;
        }
        return false;
    }

    private void refreshListSummary() {
        Preference list = findPreference(KEY_LIST);
        if (list == null) {
            return;
        }
        JSONArray arr = loadApps();
        if (arr.length() == 0) {
            list.setSummary(R.string.plasma_privexec_stealth_empty);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(o.optString("pkg")).append(" (").append(o.optString("mode", "ask")).append(')');
        }
        list.setSummary(sb.toString());
        list.setOnPreferenceClickListener(p -> {
            showManageListDialog();
            return true;
        });
    }

    private JSONArray loadApps() {
        String raw = Settings.Secure.getString(getContentResolver(), SECURE_STEALTH_APPS);
        if (raw == null || raw.isEmpty()) {
            return new JSONArray();
        }
        try {
            return new JSONArray(raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void saveApps(JSONArray arr) {
        Settings.Secure.putString(getContentResolver(), SECURE_STEALTH_APPS, arr.toString());
        refreshListSummary();
    }

    private void showAddAppDialog() {
        PackageManager pm = getContext().getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(launcher, 0);
        List<String> labels = new ArrayList<>();
        List<String> pkgs = new ArrayList<>();
        String self = getContext().getPackageName();
        for (ResolveInfo ri : infos) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(self)
                    || pkg.equals("org.plasmaos.privexec")
                    || pkg.startsWith("com.android.systemui")) {
                continue;
            }
            if (pkgs.contains(pkg)) continue;
            pkgs.add(pkg);
            CharSequence label = ri.loadLabel(pm);
            labels.add(label + " (" + pkg + ")");
        }
        final boolean[] checked = new boolean[pkgs.size()];
        new AlertDialog.Builder(getContext())
                .setTitle(R.string.plasma_privexec_add_app_title)
                .setMultiChoiceItems(labels.toArray(new CharSequence[0]), checked,
                        (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    JSONArray arr = loadApps();
                    for (int i = 0; i < checked.length; i++) {
                        if (!checked[i]) continue;
                        String pkg = pkgs.get(i);
                        boolean exists = false;
                        for (int j = 0; j < arr.length(); j++) {
                            JSONObject o = arr.optJSONObject(j);
                            if (o != null && pkg.equals(o.optString("pkg"))) {
                                exists = true;
                                break;
                            }
                        }
                        if (!exists) {
                            try {
                                JSONObject o = new JSONObject();
                                o.put("pkg", pkg);
                                o.put("mode", "ask");
                                arr.put(o);
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    saveApps(arr);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showManageListDialog() {
        JSONArray arr = loadApps();
        if (arr.length() == 0) {
            Toast.makeText(getContext(), R.string.plasma_privexec_stealth_empty, Toast.LENGTH_SHORT)
                    .show();
            return;
        }
        CharSequence[] items = new CharSequence[arr.length()];
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            items[i] = (o == null) ? "" : (o.optString("pkg") + " [" + o.optString("mode") + "]");
        }
        new AlertDialog.Builder(getContext())
                .setTitle(R.string.plasma_privexec_stealth_list_title)
                .setItems(items, (d, which) -> showModeDialog(which))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showModeDialog(int index) {
        JSONArray arr = loadApps();
        JSONObject o = arr.optJSONObject(index);
        if (o == null) return;
        String[] modes = {"ask", "pause", "keep"};
        String[] labels = {
                getString(R.string.plasma_privexec_mode_ask),
                getString(R.string.plasma_privexec_mode_pause),
                getString(R.string.plasma_privexec_mode_keep)
        };
        new AlertDialog.Builder(getContext())
                .setTitle(o.optString("pkg"))
                .setItems(labels, (d, which) -> {
                    try {
                        o.put("mode", modes[which]);
                        arr.put(index, o);
                        saveApps(arr);
                    } catch (Exception ignored) {
                    }
                })
                .setNeutralButton(R.string.plasma_privexec_remove, (d, w) -> {
                    JSONArray next = new JSONArray();
                    for (int i = 0; i < arr.length(); i++) {
                        if (i == index) continue;
                        next.put(arr.opt(i));
                    }
                    saveApps(next);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.plasma_install_debug_settings);
}
