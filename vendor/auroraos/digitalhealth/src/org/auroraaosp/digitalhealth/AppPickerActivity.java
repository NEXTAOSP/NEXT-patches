// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.digitalhealth;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class AppPickerActivity extends Activity {
    private final Set<String> mSelected = new HashSet<>();
    private List<LaunchableApps.App> mAll = new ArrayList<>();
    private PickerAdapter mAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_picker);
        mSelected.addAll(WatchlistStore.packages(this));
        mAll = LaunchableApps.load(this);
        mAdapter = new PickerAdapter();
        ListView list = findViewById(R.id.app_list);
        EditText search = findViewById(R.id.search);
        Button save = findViewById(R.id.save);
        list.setAdapter(mAdapter);
        mAdapter.filter("");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                mAdapter.filter(s == null ? "" : s.toString());
            }
        });
        save.setOnClickListener(v -> {
            WatchlistStore.setPackages(this, mSelected);
            finish();
        });
    }

    private final class PickerAdapter extends BaseAdapter {
        private final List<LaunchableApps.App> mVisible = new ArrayList<>();

        void filter(String query) {
            String needle = query.trim().toLowerCase(Locale.getDefault());
            mVisible.clear();
            for (LaunchableApps.App app : mAll) {
                if (needle.isEmpty()
                        || app.label.toLowerCase(Locale.getDefault()).contains(needle)
                        || app.packageName.toLowerCase(Locale.getDefault()).contains(needle)) {
                    mVisible.add(app);
                }
            }
            notifyDataSetChanged();
        }

        @Override public int getCount() { return mVisible.size(); }
        @Override public LaunchableApps.App getItem(int position) { return mVisible.get(position); }
        @Override public long getItemId(int position) { return mVisible.get(position).packageName.hashCode(); }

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
            CheckBox check = view.findViewById(R.id.check);
            ImageButton remove = view.findViewById(R.id.remove);
            remove.setVisibility(View.GONE);
            check.setVisibility(View.VISIBLE);
            icon.setImageDrawable(app.icon);
            label.setText(app.label);
            pkg.setText(app.packageName);
            check.setOnCheckedChangeListener(null);
            check.setClickable(false);
            check.setFocusable(false);
            check.setChecked(mSelected.contains(app.packageName));
            view.setOnClickListener(v -> {
                if (mSelected.contains(app.packageName)) {
                    mSelected.remove(app.packageName);
                } else {
                    mSelected.add(app.packageName);
                }
                check.setChecked(mSelected.contains(app.packageName));
            });
            return view;
        }
    }
}
