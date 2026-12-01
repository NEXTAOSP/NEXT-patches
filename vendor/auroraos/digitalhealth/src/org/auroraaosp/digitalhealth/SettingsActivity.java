// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.digitalhealth;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class SettingsActivity extends Activity {
    private Switch mToggle;
    private TextView mSummary;
    private TextView mEmpty;
    private AppAdapter mAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        mToggle = findViewById(R.id.master_toggle);
        mSummary = findViewById(R.id.toggle_summary);
        mEmpty = findViewById(R.id.empty);
        ListView list = findViewById(R.id.app_list);
        Button add = findViewById(R.id.add_apps);
        mAdapter = new AppAdapter();
        list.setAdapter(mAdapter);
        add.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        bind();
    }

    private void bind() {
        boolean enabled = WatchlistStore.isEnabled(this);
        mToggle.setOnCheckedChangeListener(null);
        mToggle.setChecked(enabled);
        mToggle.setOnCheckedChangeListener((button, checked) -> {
            WatchlistStore.setEnabled(this, checked);
            AccessibilityEnabler.setEnabled(this, checked);
            bindSummary();
        });
        bindSummary();
        Set<String> packages = WatchlistStore.packages(this);
        ArrayList<LaunchableApps.App> apps = new ArrayList<>();
        for (String pkg : packages) {
            apps.add(LaunchableApps.resolve(this, pkg));
        }
        mAdapter.setApps(apps);
        mEmpty.setVisibility(apps.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void bindSummary() {
        boolean watching = WatchlistStore.isEnabled(this) && AccessibilityEnabler.isEnabled(this);
        mSummary.setText(watching ? R.string.master_toggle_summary : R.string.accessibility_needed);
    }

    private final class AppAdapter extends BaseAdapter {
        private final List<LaunchableApps.App> mApps = new ArrayList<>();

        void setApps(List<LaunchableApps.App> apps) {
            mApps.clear();
            mApps.addAll(apps);
            notifyDataSetChanged();
        }

        @Override public int getCount() { return mApps.size(); }
        @Override public LaunchableApps.App getItem(int position) { return mApps.get(position); }
        @Override public long getItemId(int position) { return mApps.get(position).packageName.hashCode(); }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_app, parent, false);
            }
            LaunchableApps.App app = getItem(position);
            ImageView icon = view.findViewById(R.id.icon);
            TextView label = view.findViewById(R.id.label);
            TextView pkg = view.findViewById(R.id.package_name);
            ImageButton remove = view.findViewById(R.id.remove);
            view.findViewById(R.id.check).setVisibility(View.GONE);
            icon.setImageDrawable(app.icon);
            label.setText(app.label);
            pkg.setText(app.packageName);
            remove.setOnClickListener(v -> {
                WatchlistStore.removePackage(SettingsActivity.this, app.packageName);
                bind();
            });
            return view;
        }
    }
}
