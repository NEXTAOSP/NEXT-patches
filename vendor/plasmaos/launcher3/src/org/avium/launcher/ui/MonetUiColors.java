/*
 * Copyright (C) 2026 The AviumUI Project
 */
package org.avium.launcher.ui;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;

import androidx.core.graphics.ColorUtils;

import com.android.launcher3.util.Themes;

/** Monet / wallpaper-derived accent colors for edge-swipe UI. */
public final class MonetUiColors {

    private static final int BACKGROUND_ALPHA = 200;

    private MonetUiColors() {}

    /** Primary Monet accent (follows wallpaper theme). */
    public static int getAccent(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return context.getColor(android.R.color.system_accent1_600);
        }
        return Themes.getColorAccent(context);
    }

    /** Semi-transparent accent for letter indicator backgrounds. */
    public static int getAccentBackground(Context context) {
        return ColorUtils.setAlphaComponent(getAccent(context), BACKGROUND_ALPHA);
    }

    /** Pick readable text color on top of the accent background. */
    public static int getOnAccentTextColor(Context context) {
        return ColorUtils.calculateLuminance(getAccent(context)) > 0.5
                ? Color.BLACK : Color.WHITE;
    }
}
