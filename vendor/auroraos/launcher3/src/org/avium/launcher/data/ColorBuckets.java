/*
 * Copyright (C) 2026 The AviumUI Project
 */
package org.avium.launcher.data;

import android.graphics.Color;

/** HyperOS-style hue buckets for edge-swipe color app index. */
public final class ColorBuckets {

    public static final String[] KEYS = {"R", "O", "Y", "G", "C", "B", "P"};

    private static final int[] COLORS = {
            Color.parseColor("#E53935"), // red
            Color.parseColor("#FB8C00"), // orange
            Color.parseColor("#FDD835"), // yellow
            Color.parseColor("#43A047"), // green
            Color.parseColor("#00ACC1"), // cyan
            Color.parseColor("#1E88E5"), // blue
            Color.parseColor("#8E24AA"), // purple
    };

    private ColorBuckets() {}

    public static int getColor(String bucket) {
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(bucket)) {
                return COLORS[i];
            }
        }
        return COLORS[5];
    }

    public static String bucketForHue(float hue) {
        if (hue < 15 || hue >= 345) return "R";
        if (hue < 45) return "O";
        if (hue < 75) return "Y";
        if (hue < 165) return "G";
        if (hue < 200) return "C";
        if (hue < 260) return "B";
        return "P";
    }
}
