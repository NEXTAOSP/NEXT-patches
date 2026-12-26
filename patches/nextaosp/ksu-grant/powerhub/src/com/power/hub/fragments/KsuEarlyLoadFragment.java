/*
 * Copyright (C) 2026 NEXTAOSP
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
package com.power.hub.fragments;

import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * KernelSU early-load (post-fs-data) configuration UI.
 * No hot-switch and no soft-reboot: switching or staging updates
 * /data/misc/auroraos/manager_pkg and stages the manager's ksud for the next
 * cold boot.
 */
public class KsuEarlyLoadFragment extends SettingsPreferenceFragment {

    private static final String KEY_ENABLED = "ksu_early_load_enabled";
    private static final String KEY_MANAGER = "ksu_early_load_manager";
    private static final String KEY_STAGE = "ksu_early_load_stage";
    private static final String KEY_CLEAR = "ksu_early_load_clear";
    private static final String KEY_STATUS = "ksu_early_load_status";

    private static final String PROP_ENABLED = "persist.sys.aurora.ksu.grant_enabled";
    private static final String PROP_MANAGER = "persist.sys.aurora.ksu.manager_pkg";
    private static final String PROP_RUN = "debug.aurora.ksu.grant.run";
    private static final String PROP_STATUS = "sys.aurora.ksu.grant.status";

    private static final File STATE_DIR = new File("/data/misc/auroraos");
    private static final File MANAGER_FILE = new File(STATE_DIR, "manager_pkg");
    private static final File MANAGER_LIB_FILE = new File(STATE_DIR, "manager_lib");

    // Fixed-name libs cannot cover SukiSU Nova (randomized per build) or the
    // repacked FinaSU layout (libsud.so). Known packages are always offered;
    // the init script picks the daemon from the selected native library dir.
    private static final Set<String> KNOWN_MANAGER_PACKAGES = new HashSet<>(Arrays.asList(
            "com.resukisu.resukisu", "com.resukisu.resukisu.pr",
            "org.bakasu.bakasu", "org.bakasu.bakasu.pr",
            "com.sukisu.ultra", "com.sukisu.ultra.pr",
            "com.sukisu.nova", "com.sukisu.nova.pr",
            "me.yuki.fina", "me.yuki.fina.pr",
            "me.weishu.kernelsu", "me.weishu.kernelsu.pr",
            "com.kowx712.supermanager"));

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private SwitchPreferenceCompat mEnabledPref;
    private Preference mManagerPref;
    private Preference mStagePref;
    private Preference mClearPref;
    private Preference mStatusPref;

    private int mPollLeft = 0;
    private final Runnable mPollRunnable = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            if (mPollLeft-- > 0 && isAdded()) {
                mHandler.postDelayed(this, 400);
            }
        }
    };

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        addPreferencesFromResource(R.xml.powerhub_ksu_early_load);

        mEnabledPref = findPreference(KEY_ENABLED);
        mManagerPref = findPreference(KEY_MANAGER);
        mStagePref = findPreference(KEY_STAGE);
        mClearPref = findPreference(KEY_CLEAR);
        mStatusPref = findPreference(KEY_STATUS);

        if (mEnabledPref != null) {
            boolean enabled = !"0".equals(SystemProperties.get(PROP_ENABLED, "1"));
            mEnabledPref.setChecked(enabled);
            mEnabledPref.setOnPreferenceChangeListener((pref, newValue) -> {
                boolean on = Boolean.TRUE.equals(newValue);
                SystemProperties.set(PROP_ENABLED, on ? "1" : "0");
                refreshState();
                return true;
            });
        }

        if (mManagerPref != null) {
            mManagerPref.setOnPreferenceClickListener(pref -> {
                showManagerPicker();
                return true;
            });
        }

        if (mStagePref != null) {
            mStagePref.setOnPreferenceClickListener(pref -> {
                String pkg = readManagerPkg();
                if (TextUtils.isEmpty(pkg)) {
                    Toast.makeText(getContext(),
                            R.string.ksu_early_load_manager_empty, Toast.LENGTH_SHORT).show();
                    return true;
                }
                String libDir = null;
                try {
                    ApplicationInfo ai = getContext().getPackageManager()
                            .getApplicationInfo(pkg, 0);
                    libDir = ai.nativeLibraryDir;
                } catch (PackageManager.NameNotFoundException ignored) {
                    // Let the init script search /data/app for the package.
                }
                writeManagerPkg(pkg, libDir);
                triggerAction("stage");
                Toast.makeText(getContext(),
                        R.string.ksu_early_load_stage_hint, Toast.LENGTH_LONG).show();
                return true;
            });
        }

        if (mClearPref != null) {
            mClearPref.setOnPreferenceClickListener(pref -> {
                triggerAction("clear");
                Toast.makeText(getContext(),
                        R.string.ksu_early_load_clear_done, Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        refreshState();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshState();
    }

    @Override
    public void onDestroyView() {
        mHandler.removeCallbacks(mPollRunnable);
        super.onDestroyView();
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VOLTAGE;
    }

    private void triggerAction(String action) {
        // Alternate between two values so repeating the same action still
        // changes the property and fires the init trigger every time.
        String current = SystemProperties.get(PROP_RUN, "");
        String next = action;
        if ("stage".equals(action)) {
            next = "stage".equals(current) ? "stage2" : "stage";
        } else if ("clear".equals(action)) {
            next = "clear".equals(current) ? "clear2" : "clear";
        }
        SystemProperties.set(PROP_RUN, next);
        mHandler.removeCallbacks(mPollRunnable);
        mPollLeft = 10;
        mHandler.postDelayed(mPollRunnable, 300);
    }

    private void refreshState() {
        String pkg = readManagerPkg();
        if (mManagerPref != null) {
            if (TextUtils.isEmpty(pkg)) {
                mManagerPref.setSummary(R.string.ksu_early_load_manager_empty);
            } else {
                String label = resolveLabel(pkg);
                mManagerPref.setSummary(label + " (" + pkg + ")");
            }
        }
        refreshStatus();
    }

    private void refreshStatus() {
        if (mStatusPref == null) {
            return;
        }
        String raw = SystemProperties.get(PROP_STATUS, "");
        if (TextUtils.isEmpty(raw)) {
            mStatusPref.setSummary("—");
            return;
        }
        mStatusPref.setSummary(formatStatus(raw));
    }

    private String formatStatus(String raw) {
        switch (raw) {
            case "early_module_live":
                return getString(R.string.ksu_early_load_status_live) + " (" + raw + ")";
            case "staged_ready_reboot":
                return getString(R.string.ksu_early_load_status_staged) + " (" + raw + ")";
            case "cleared_next_boot":
                return getString(R.string.ksu_early_load_status_cleared) + " (" + raw + ")";
            case "disabled":
                return getString(R.string.ksu_early_load_status_disabled) + " (" + raw + ")";
            case "not_staged":
                return getString(R.string.ksu_early_load_status_not_staged) + " (" + raw + ")";
            case "missing_manager":
                return getString(R.string.ksu_early_load_manager_empty) + " (" + raw + ")";
            case "missing_ksud":
                return getString(R.string.ksu_early_load_status_missing_ksud) + " (" + raw + ")";
            case "late_load_fail":
            case "stale_staged":
                return getString(R.string.ksu_early_load_status_fail) + " (" + raw + ")";
            default:
                return raw;
        }
    }

    private String readManagerPkg() {
        String prop = SystemProperties.get(PROP_MANAGER, "").trim();
        if (!TextUtils.isEmpty(prop)) {
            return prop;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(MANAGER_FILE), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            if (line != null && !TextUtils.isEmpty(line.trim())) {
                return line.trim();
            }
        } catch (IOException ignored) {
            // Fall back to the property only.
        }
        return "";
    }

    private void writeManagerPkg(String pkg, String nativeLibDir) {
        SystemProperties.set(PROP_MANAGER, pkg);
        if (!STATE_DIR.exists()) {
            STATE_DIR.mkdirs();
        }
        writeTextFile(MANAGER_FILE, pkg + "\n");
        if (!TextUtils.isEmpty(nativeLibDir)) {
            writeTextFile(MANAGER_LIB_FILE, nativeLibDir + "\n");
        }
    }

    private void writeTextFile(File file, String content) {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (IOException ignored) {
            // init `stage` reads persist.sys.aurora.ksu.manager_pkg as fallback.
        }
        file.setReadable(true, false);
    }

    private String resolveLabel(String pkg) {
        Context ctx = getContext();
        if (ctx == null) {
            return pkg;
        }
        PackageManager pm = ctx.getPackageManager();
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(ai);
            if (!TextUtils.isEmpty(label)) {
                return label.toString();
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return pkg;
    }

    private void showManagerPicker() {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        PackageManager pm = ctx.getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        List<Candidate> withKsud = new ArrayList<>();
        for (ApplicationInfo ai : apps) {
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                continue;
            }
            if (!hasManagerLib(ai)) {
                continue;
            }
            CharSequence cs = pm.getApplicationLabel(ai);
            String label = TextUtils.isEmpty(cs) ? ai.packageName : cs.toString();
            withKsud.add(new Candidate(label, ai.packageName, ai.nativeLibraryDir));
        }
        List<Candidate> display = withKsud;
        if (display.isEmpty()) {
            Toast.makeText(ctx, R.string.ksu_early_load_no_candidates, Toast.LENGTH_SHORT).show();
            return;
        }
        Collections.sort(display, Comparator.comparing(c -> c.label.toLowerCase()));

        String current = readManagerPkg();
        int checked = -1;
        CharSequence[] items = new CharSequence[display.size()];
        for (int i = 0; i < display.size(); i++) {
            Candidate c = display.get(i);
            items[i] = c.label + "\n" + c.pkg;
            if (c.pkg.equals(current)) {
                checked = i;
            }
        }

        new AlertDialog.Builder(ctx)
                .setTitle(R.string.ksu_early_load_manager_title)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    Candidate picked = display.get(which);
                    writeManagerPkg(picked.pkg, picked.nativeLibDir);
                    triggerAction("stage");
                    refreshState();
                    Toast.makeText(ctx, R.string.ksu_early_load_stage_hint,
                            Toast.LENGTH_LONG).show();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private boolean hasManagerLib(ApplicationInfo ai) {
        if (ai.nativeLibraryDir == null) {
            return false;
        }
        // Known managers may use a randomized daemon name (SukiSU Nova) or a
        // repacked name (libsud.so); offer them and let the init script resolve
        // the actual daemon. Other apps need a conventional ksud name.
        if (KNOWN_MANAGER_PACKAGES.contains(ai.packageName)) {
            return new File(ai.nativeLibraryDir).isDirectory();
        }
        return new File(ai.nativeLibraryDir, "libksud.so").isFile()
                || new File(ai.nativeLibraryDir, "libsud.so").isFile();
    }

    private static final class Candidate {
        final String label;
        final String pkg;
        final String nativeLibDir;

        Candidate(String label, String pkg, String nativeLibDir) {
            this.label = label;
            this.pkg = pkg;
            this.nativeLibDir = nativeLibDir;
        }
    }
}
