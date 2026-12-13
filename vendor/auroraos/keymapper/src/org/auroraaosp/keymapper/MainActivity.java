/*
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.auroraaosp.keymapper;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public final class MainActivity extends Activity {
    private static final int REQ_EXPORT = 100;
    private static final int REQ_IMPORT = 101;

    private static final int[] KEYS = {
            android.view.KeyEvent.KEYCODE_VOLUME_UP,
            android.view.KeyEvent.KEYCODE_VOLUME_DOWN,
            android.view.KeyEvent.KEYCODE_POWER,
            android.view.KeyEvent.KEYCODE_CAMERA,
            android.view.KeyEvent.KEYCODE_HEADSETHOOK,
    };
    private static final String[] GESTURES = {"short", "long", "double"};
    private static final String[] ACTIONS = {
            "none", "media_next", "media_prev", "media_play",
            "ringer_silent", "ringer_vibrate", "ringer_normal",
            "launch", "broadcast", "key",
    };

    private JSONObject mConfig;
    private LinearLayout mRulesBox;
    private CheckBox mFeedback;
    private SeekBar mIntensity;
    private Spinner mSide;
    private Spinner mAlert;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FeedbackService.start(this);
        mConfig = Config.load(this);
        setContentView(buildUi());
        bindValues();
        refreshRules();
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Aurora 按键映射");
        title.setTextSize(24);
        root.addView(title);

        TextView note = new TextView(this);
        note.setText("系统级拦截，不依赖无障碍；支持息屏。映射会消费原按键。");
        note.setAlpha(0.7f);
        root.addView(note);

        mFeedback = new CheckBox(this);
        mFeedback.setText("实体键按压边缘反馈");
        root.addView(mFeedback);

        TextView intensityLabel = new TextView(this);
        intensityLabel.setText("反馈强度");
        root.addView(intensityLabel);
        mIntensity = new SeekBar(this);
        mIntensity.setMax(100);
        root.addView(mIntensity);

        mSide = new Spinner(this);
        mSide.setAdapter(spinnerAdapter(new String[]{"右侧", "左侧"}));
        root.addView(mSide);

        TextView alertLabel = new TextView(this);
        alertLabel.setText("警报滑块（软件三态）");
        alertLabel.setPadding(0, dp(16), 0, 0);
        root.addView(alertLabel);
        mAlert = new Spinner(this);
        mAlert.setAdapter(spinnerAdapter(new String[]{"响铃", "振动", "静音"}));
        root.addView(mAlert);
        Button applyAlert = new Button(this);
        applyAlert.setText("应用警报模式");
        applyAlert.setOnClickListener(v -> applyAlertMode());
        root.addView(applyAlert);

        TextView rulesTitle = new TextView(this);
        rulesTitle.setText("按键规则");
        rulesTitle.setTextSize(18);
        rulesTitle.setPadding(0, dp(20), 0, 0);
        root.addView(rulesTitle);

        mRulesBox = new LinearLayout(this);
        mRulesBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(mRulesBox);

        Button add = new Button(this);
        add.setText("添加映射");
        add.setOnClickListener(v -> showAddDialog());
        root.addView(add);

        LinearLayout io = new LinearLayout(this);
        io.setOrientation(LinearLayout.HORIZONTAL);
        Button export = new Button(this);
        export.setText("导出");
        export.setOnClickListener(v -> exportConfig());
        Button importBtn = new Button(this);
        importBtn.setText("导入");
        importBtn.setOnClickListener(v -> importConfig());
        io.addView(export);
        io.addView(importBtn);
        root.addView(io);
        return scroll;
    }

    private void bindValues() {
        mFeedback.setChecked(mConfig.optBoolean("feedback", true));
        mFeedback.setOnCheckedChangeListener((b, checked) -> {
            put("feedback", checked);
            save();
        });
        mIntensity.setProgress((int) (mConfig.optDouble("feedbackIntensity", 0.65) * 100));
        mIntensity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                if (fromUser) {
                    put("feedbackIntensity", value / 100.0);
                    save();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        mSide.setSelection("left".equals(mConfig.optString("feedbackSide", "right")) ? 1 : 0);
        mSide.setOnItemSelectedListener(new SimpleItemSelected(position -> {
            put("feedbackSide", position == 1 ? "left" : "right");
            save();
        }));
        String mode = mConfig.optString("alertMode", "normal");
        mAlert.setSelection("silent".equals(mode) ? 2 : ("vibrate".equals(mode) ? 1 : 0));
    }

    private void refreshRules() {
        mRulesBox.removeAllViews();
        JSONArray rules = Config.rules(mConfig);
        if (rules.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("暂无映射");
            empty.setAlpha(0.6f);
            mRulesBox.addView(empty);
            return;
        }
        for (int i = 0; i < rules.length(); i++) {
            JSONObject rule = rules.optJSONObject(i);
            if (rule == null) {
                continue;
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView text = new TextView(this);
            text.setText(Config.keyLabel(rule.optInt("key"))
                    + " · " + Config.gestureLabel(rule.optString("gesture"))
                    + " → " + Config.actionLabel(rule.optString("action"))
                    + (rule.optString("arg", "").isEmpty() ? "" : " (" + rule.optString("arg") + ")"));
            text.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(text);
            Button del = new Button(this);
            del.setText("删除");
            final int index = i;
            del.setOnClickListener(v -> removeRule(index));
            row.addView(del);
            mRulesBox.addView(row);
        }
    }

    private void showAddDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        form.setPadding(pad, pad, pad, pad);

        Spinner key = new Spinner(this);
        String[] keyNames = new String[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            keyNames[i] = Config.keyLabel(KEYS[i]);
        }
        key.setAdapter(spinnerAdapter(keyNames));
        form.addView(key);

        Spinner gesture = new Spinner(this);
        String[] gestureNames = new String[GESTURES.length];
        for (int i = 0; i < GESTURES.length; i++) {
            gestureNames[i] = Config.gestureLabel(GESTURES[i]);
        }
        gesture.setAdapter(spinnerAdapter(gestureNames));
        form.addView(gesture);

        Spinner action = new Spinner(this);
        String[] actionNames = new String[ACTIONS.length];
        for (int i = 0; i < ACTIONS.length; i++) {
            actionNames[i] = Config.actionLabel(ACTIONS[i]);
        }
        action.setAdapter(spinnerAdapter(actionNames));
        form.addView(action);

        EditText arg = new EditText(this);
        arg.setHint("应用包名 / 广播 action / 按键码");
        arg.setInputType(InputType.TYPE_CLASS_TEXT);
        arg.setVisibility(View.GONE);
        form.addView(arg);
        action.setOnItemSelectedListener(new SimpleItemSelected(position -> {
            String a = ACTIONS[position];
            arg.setVisibility(("launch".equals(a) || "broadcast".equals(a) || "key".equals(a))
                    ? View.VISIBLE : View.GONE);
        }));

        new AlertDialog.Builder(this)
                .setTitle("添加按键映射")
                .setView(form)
                .setPositiveButton("添加", (d, w) -> {
                    int keyCode = KEYS[key.getSelectedItemPosition()];
                    String g = GESTURES[gesture.getSelectedItemPosition()];
                    String a = ACTIONS[action.getSelectedItemPosition()];
                    String extra = arg.getText().toString().trim();
                    JSONArray rules = Config.rules(mConfig);
                    for (int i = 0; i < rules.length(); i++) {
                        JSONObject existing = rules.optJSONObject(i);
                        if (existing != null && existing.optInt("key") == keyCode
                                && g.equals(existing.optString("gesture"))) {
                            Toast.makeText(this, "该按键/手势已有规则", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    try {
                        JSONObject rule = new JSONObject();
                        rule.put("key", keyCode);
                        rule.put("gesture", g);
                        rule.put("action", a);
                        rule.put("arg", extra);
                        rules.put(rule);
                        save();
                        refreshRules();
                    } catch (Exception e) {
                        Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void removeRule(int index) {
        JSONArray rules = Config.rules(mConfig);
        JSONArray next = new JSONArray();
        for (int i = 0; i < rules.length(); i++) {
            if (i != index) {
                next.put(rules.opt(i));
            }
        }
        try {
            mConfig.put("rules", next);
            save();
            refreshRules();
        } catch (Exception ignored) {
        }
    }

    private void applyAlertMode() {
        String mode = mAlert.getSelectedItemPosition() == 2 ? "silent"
                : (mAlert.getSelectedItemPosition() == 1 ? "vibrate" : "normal");
        put("alertMode", mode);
        save();
        AudioManager am = getSystemService(AudioManager.class);
        if (am != null) {
            try {
                am.setRingerMode("silent".equals(mode) ? AudioManager.RINGER_MODE_SILENT
                        : ("vibrate".equals(mode) ? AudioManager.RINGER_MODE_VIBRATE
                        : AudioManager.RINGER_MODE_NORMAL));
            } catch (Exception ignored) {
            }
        }
    }

    private void exportConfig() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "aurora-keymap.json");
        startActivityForResult(intent, REQ_EXPORT);
    }

    private void importConfig() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        startActivityForResult(intent, REQ_IMPORT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        try {
            if (requestCode == REQ_EXPORT) {
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out != null) {
                        out.write(mConfig.toString(2).getBytes(StandardCharsets.UTF_8));
                    }
                }
                Toast.makeText(this, "已导出", Toast.LENGTH_SHORT).show();
            } else if (requestCode == REQ_IMPORT) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in != null) {
                        byte[] chunk = new byte[4096];
                        int n;
                        while ((n = in.read(chunk)) > 0) {
                            buffer.write(chunk, 0, n);
                        }
                    }
                }
                JSONObject imported = new JSONObject(buffer.toString(StandardCharsets.UTF_8.name()));
                if (imported.optJSONArray("rules") == null) {
                    throw new IllegalArgumentException("missing rules");
                }
                mConfig = imported;
                Config.save(this, mConfig);
                bindValues();
                refreshRules();
                Toast.makeText(this, "已导入", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "操作失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void put(String key, Object value) {
        try {
            mConfig.put(key, value);
        } catch (Exception ignored) {
        }
    }

    private void save() {
        Config.save(this, mConfig);
    }

    private ArrayAdapter<String> spinnerAdapter(String[] values) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class SimpleItemSelected implements android.widget.AdapterView.OnItemSelectedListener {
        private final java.util.function.IntConsumer mConsumer;

        SimpleItemSelected(java.util.function.IntConsumer consumer) {
            mConsumer = consumer;
        }

        @Override
        public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
            mConsumer.accept(position);
        }

        @Override
        public void onNothingSelected(android.widget.AdapterView<?> parent) {
        }
    }
}
