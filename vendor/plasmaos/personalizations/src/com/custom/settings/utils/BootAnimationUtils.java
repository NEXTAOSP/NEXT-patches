/*
 * Copyright (C) 2026 PlasmaOS
 *
 * Licensed under the Apache License, Version 2.0
 */
package com.custom.settings.utils;

import android.content.Context;
import android.os.SystemProperties;

import java.io.File;

/** Evolution-X compatible boot animation style indices and paths. */
public final class BootAnimationUtils {

    public static final String PROP_STYLE = "persist.sys.bootanimation_style";
    public static final String ACTION_STYLE_CHANGED =
            "org.artistos.intent.action.BOOTANIM_STYLE_CHANGED";

    public static final int STYLE_DEFAULT = 0;
    public static final int STYLE_GOOGLE = 7;
    public static final int STYLE_GOOGLE_MONET = 8;
    public static final int STYLE_CUSTOM = 13;

    public static final String[] STYLE_FILES = {
            "/product/media/bootanimation.zip",
            "/product/media/bootanimation_evo_reveal.zip",
            "/product/media/bootanimation_aokp.zip",
            "/product/media/bootanimation_cm.zip",
            "/product/media/bootanimation_ctos.zip",
            "/product/media/bootanimation_cyberpunk.zip",
            "/product/media/bootanimation_du.zip",
            "/product/media/bootanimation_google.zip",
            "/product/media/bootanimation_google_monet.zip",
            "/product/media/bootanimation_pac.zip",
            "/product/media/bootanimation_rr.zip",
            "/product/media/bootanimation_slim.zip",
            "/product/media/bootanimation_valorant.zip",
            "/data/misc/bootanim/bootanimation.zip",
    };

    public static final String CUSTOM_BOOTANIMATION_FILE = STYLE_FILES[STYLE_CUSTOM];

    private BootAnimationUtils() {}

    public static boolean isSelectorEnabled() {
        return SystemProperties.getBoolean("ro.boot.custom_bootanim", true);
    }

    public static int getStyle() {
        try {
            return Integer.parseInt(SystemProperties.get(PROP_STYLE, "0"));
        } catch (NumberFormatException e) {
            return STYLE_DEFAULT;
        }
    }

    public static void setStyle(int style) {
        if (style < 0 || style >= STYLE_FILES.length) {
            style = STYLE_DEFAULT;
        }
        SystemProperties.set(PROP_STYLE, Integer.toString(style));
    }

    public static String getSelectedPath() {
        int style = getStyle();
        if (style >= 0 && style < STYLE_FILES.length) {
            return STYLE_FILES[style];
        }
        return STYLE_FILES[STYLE_DEFAULT];
    }

    public static boolean isStyleAvailable(int style) {
        if (style < 0 || style >= STYLE_FILES.length) {
            return false;
        }
        return new File(STYLE_FILES[style]).canRead();
    }

    public static String getStyleLabel(Context context, int style) {
        String[] entries = context.getResources().getStringArray(
                com.android.settings.R.array.plasma_boot_animation_entries);
        if (style >= 0 && style < entries.length) {
            return entries[style];
        }
        return Integer.toString(style);
    }
}
