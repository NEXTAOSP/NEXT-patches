/*
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.auroraaosp.keymapper;

import android.content.Context;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

final class Config {
    static final String SETTING = "aurora_keymap";

    static JSONObject load(Context context) {
        try {
            String raw = Settings.Secure.getString(context.getContentResolver(), SETTING);
            if (raw != null && !raw.isEmpty()) {
                return new JSONObject(raw);
            }
        } catch (Exception ignored) {
        }
        return defaults();
    }

    static JSONObject defaults() {
        JSONObject root = new JSONObject();
        try {
            root.put("version", 1);
            root.put("feedback", true);
            root.put("feedbackSide", "right");
            root.put("feedbackIntensity", 0.65);
            root.put("alertMode", "normal");
            root.put("rules", new JSONArray());
        } catch (Exception ignored) {
        }
        return root;
    }

    static void save(Context context, JSONObject root) {
        try {
            Settings.Secure.putString(context.getContentResolver(), SETTING, root.toString());
        } catch (Exception ignored) {
        }
    }

    static JSONArray rules(JSONObject root) {
        JSONArray rules = root.optJSONArray("rules");
        if (rules == null) {
            rules = new JSONArray();
            try {
                root.put("rules", rules);
            } catch (Exception ignored) {
            }
        }
        return rules;
    }

    static String keyLabel(int keyCode) {
        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_VOLUME_UP:
                return "音量 +";
            case android.view.KeyEvent.KEYCODE_VOLUME_DOWN:
                return "音量 -";
            case android.view.KeyEvent.KEYCODE_POWER:
                return "电源";
            case android.view.KeyEvent.KEYCODE_CAMERA:
                return "相机";
            case android.view.KeyEvent.KEYCODE_HEADSETHOOK:
                return "耳机键";
            default:
                return "Key " + keyCode;
        }
    }

    static String gestureLabel(String gesture) {
        switch (gesture) {
            case "long":
                return "长按";
            case "double":
                return "双击";
            default:
                return "短按";
        }
    }

    static String actionLabel(String action) {
        switch (action) {
            case "media_next":
                return "下一曲";
            case "media_prev":
                return "上一曲";
            case "media_play":
                return "播放/暂停";
            case "launch":
                return "启动应用";
            case "broadcast":
                return "发送广播";
            case "key":
                return "发送按键";
            case "ringer_silent":
                return "静音";
            case "ringer_vibrate":
                return "振动";
            case "ringer_normal":
                return "响铃";
            default:
                return "无动作";
        }
    }
}
