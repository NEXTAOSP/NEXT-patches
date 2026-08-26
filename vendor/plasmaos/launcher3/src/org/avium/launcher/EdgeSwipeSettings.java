/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.avium.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import com.android.launcher3.LauncherFiles;

/** Edge-swipe app index modes stored in launcher preferences. */
public final class EdgeSwipeSettings {

    public static final String PREF_EDGE_SWIPE_LEFT = "pref_edge_swipe_left_mode";
    public static final String PREF_EDGE_SWIPE_RIGHT = "pref_edge_swipe_right_mode";

    public static final String MODE_DEFAULT = "default";
    public static final String MODE_OFF = "off";
    public static final String MODE_CHINESE = "chinese";
    public static final String MODE_ENGLISH = "english";
    public static final String MODE_COLOR = "color";

    private EdgeSwipeSettings() {}

    public static String getMode(Context context, boolean isLeftEdge) {
        SharedPreferences prefs = context.getSharedPreferences(
                LauncherFiles.SHARED_PREFERENCES_KEY, Context.MODE_PRIVATE);
        String key = isLeftEdge ? PREF_EDGE_SWIPE_LEFT : PREF_EDGE_SWIPE_RIGHT;
        return prefs.getString(key, MODE_DEFAULT);
    }

    public static boolean isEnabled(Context context, boolean isLeftEdge) {
        return !MODE_OFF.equals(getMode(context, isLeftEdge));
    }
}
