/*
 * SPDX-FileCopyrightText: 2026 AuroraOS
 * SPDX-License-Identifier: Apache-2.0
 *
 * Ported from PixelMotionSuite (PoweredBySaintDiana) @ a44acb2.
 */
package com.android.launcher3.pixelmotion;

import android.content.Context;
import android.content.SharedPreferences;

import com.android.launcher3.LauncherFiles;

/** Launcher preference toggles for Pixel Motion Suite desktop animation. */
public final class PixelMotionPrefs {

    public static final String PREF_PIXEL_MOTION_ICON = "pref_pixel_motion_icon";
    public static final String PREF_PIXEL_MOTION_WORKSPACE = "pref_pixel_motion_workspace";
    public static final String PREF_PIXEL_MOTION_PAGE = "pref_pixel_motion_page";

    private PixelMotionPrefs() {}

    public static boolean iconEnabled(Context context) {
        return getPrefs(context).getBoolean(PREF_PIXEL_MOTION_ICON, true);
    }

    public static boolean workspaceEnabled(Context context) {
        return getPrefs(context).getBoolean(PREF_PIXEL_MOTION_WORKSPACE, true);
    }

    public static boolean pageEnabled(Context context) {
        return getPrefs(context).getBoolean(PREF_PIXEL_MOTION_PAGE, true);
    }

    private static SharedPreferences getPrefs(Context context) {
        return context.getSharedPreferences(
                LauncherFiles.SHARED_PREFERENCES_KEY, Context.MODE_PRIVATE);
    }
}