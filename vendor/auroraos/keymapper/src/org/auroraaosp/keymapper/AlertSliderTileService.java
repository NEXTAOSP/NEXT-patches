/*
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.auroraaosp.keymapper;

import android.media.AudioManager;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import org.json.JSONObject;

/** Software equivalent of the OnePlus alert slider: silent / vibrate / ring. */
public final class AlertSliderTileService extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        JSONObject root = Config.load(this);
        String mode = root.optString("alertMode", "normal");
        switch (mode) {
            case "silent":
                mode = "vibrate";
                break;
            case "vibrate":
                mode = "normal";
                break;
            default:
                mode = "silent";
                break;
        }
        try {
            root.put("alertMode", mode);
        } catch (Exception ignored) {
        }
        Config.save(this, root);
        applyRinger(mode);
        updateTile();
    }

    private void applyRinger(String mode) {
        AudioManager am = getSystemService(AudioManager.class);
        if (am == null) {
            return;
        }
        try {
            switch (mode) {
                case "silent":
                    am.setRingerMode(AudioManager.RINGER_MODE_SILENT);
                    break;
                case "vibrate":
                    am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
                    break;
                default:
                    am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
                    break;
            }
        } catch (Exception ignored) {
        }
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        String mode = Config.load(this).optString("alertMode", "normal");
        switch (mode) {
            case "silent":
                tile.setLabel("静音");
                break;
            case "vibrate":
                tile.setLabel("振动");
                break;
            default:
                tile.setLabel("响铃");
                break;
        }
        tile.setState(Tile.STATE_ACTIVE);
        tile.updateTile();
    }
}
