/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.utils;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Color;
import android.os.UserHandle;
import android.provider.Settings;

public final class AuroraOsQsStylePreset {

    public static final String KEY_INFINITY_QS_STYLE = "infinity_revamped_qs";
    public static final String KEY_SPLIT_QS_ENABLED = "qs_split_shade";

    private static final String KEY_QS_TILE_GRADIENT = "qs_tile_gradient";
    private static final String KEY_CUSTOM_GRADIENT_COLOR_MODE = "custom_gradient_color_mode";
    private static final String KEY_CUSTOM_GRADIENT_START_COLOR = "custom_gradient_start_color";
    private static final String KEY_CUSTOM_GRADIENT_END_COLOR = "custom_gradient_end_color";
    private static final String KEY_QS_PANEL_STYLE = "qs_panel_style";
    private static final String KEY_QS_TILE_LABEL_HIDE = "qs_tile_label_hide";

    public static final int QS_STYLE_STOCK = 0;
    public static final int QS_STYLE_INFINITY_X = 1;
    public static final int QS_STYLE_HYPEROS = 2;
    public static final int QS_STYLE_OXYGENOS = 3;

    private static final String DEFAULT_GRADIENT = "#ff0000";
    private static final String HYPEROS_GRADIENT = "#0a84ff";

    private AuroraOsQsStylePreset() {}

    public static int sanitize(int style) {
        if (style < QS_STYLE_STOCK || style > QS_STYLE_OXYGENOS) {
            return QS_STYLE_STOCK;
        }
        return style;
    }

    public static void apply(Context context, int style) {
        style = sanitize(style);
        ContentResolver resolver = context.getContentResolver();

        Settings.System.putIntForUser(
                resolver, KEY_INFINITY_QS_STYLE, style, UserHandle.USER_CURRENT);

        final int panelStyle;
        final boolean tileLabelHide;
        // qs_split_shade: 1=landscape split, 0=force off, -1/unset=AOSP defaultBehavior.
        // STOCK/Infinity must NOT write 0 — that killed native landscape QS|notif split.
        final int splitQsValue;
        final int showBrightnessSlider;

        switch (style) {
            case QS_STYLE_HYPEROS:
                panelStyle = 1;
                tileLabelHide = true;
                splitQsValue = 1;
                showBrightnessSlider = 0;
                applyHyperOsGradient(resolver);
                Settings.System.putIntForUser(
                        resolver, Settings.System.STATUS_BAR_QUICK_QS_PULLDOWN, 1,
                        UserHandle.USER_CURRENT);
                break;
            case QS_STYLE_OXYGENOS:
                panelStyle = 1;
                tileLabelHide = true;
                // Default ON for every panel style (landscape split).
                splitQsValue = 1;
                showBrightnessSlider = 0;
                applyHyperOsGradient(resolver);
                break;
            case QS_STYLE_INFINITY_X:
                panelStyle = 0;
                tileLabelHide = false;
                splitQsValue = 1;
                showBrightnessSlider = 0;
                clearGradient(resolver);
                break;
            case QS_STYLE_STOCK:
            default:
                panelStyle = 0;
                tileLabelHide = false;
                splitQsValue = 1;
                showBrightnessSlider = 1;
                clearGradient(resolver);
                break;
        }

        Settings.System.putIntForUser(resolver, KEY_QS_PANEL_STYLE, panelStyle,
                UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver, KEY_QS_TILE_LABEL_HIDE,
                tileLabelHide ? 1 : 0, UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver, KEY_SPLIT_QS_ENABLED,
                splitQsValue, UserHandle.USER_CURRENT);
        Settings.Secure.putIntForUser(resolver, Settings.Secure.QS_SHOW_BRIGHTNESS_SLIDER,
                showBrightnessSlider, UserHandle.USER_CURRENT);
    }

    private static void applyHyperOsGradient(ContentResolver resolver) {
        int gradient = Color.parseColor(HYPEROS_GRADIENT);
        Settings.System.putIntForUser(resolver, KEY_CUSTOM_GRADIENT_COLOR_MODE, 1,
                UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver, KEY_QS_TILE_GRADIENT, 1,
                UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver, KEY_CUSTOM_GRADIENT_START_COLOR, gradient,
                UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver, KEY_CUSTOM_GRADIENT_END_COLOR, gradient,
                UserHandle.USER_CURRENT);
    }

    private static void clearGradient(ContentResolver resolver) {
        int gradient = Color.parseColor(DEFAULT_GRADIENT);
        Settings.System.putIntForUser(resolver, KEY_CUSTOM_GRADIENT_COLOR_MODE, 0,
                UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver, KEY_QS_TILE_GRADIENT, 0,
                UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver, KEY_CUSTOM_GRADIENT_START_COLOR, gradient,
                UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver, KEY_CUSTOM_GRADIENT_END_COLOR, gradient,
                UserHandle.USER_CURRENT);
    }
}
