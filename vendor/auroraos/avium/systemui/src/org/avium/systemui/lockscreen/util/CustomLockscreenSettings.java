/*
 * Copyright (C) 2025-2026 The AviumUI Project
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

package org.avium.systemui.lockscreen.util;

import android.os.SystemProperties;
import java.util.Locale;

/**
 * Reads custom lockscreen props.
 *
 * FeatureSettings shortens names past PROP_NAME_MAX to {@code persist.avium.clkscr.*}
 * (see apply_avium_apps.py). Prefer short keys; fall back to legacy long names.
 */
public class CustomLockscreenSettings {

    // Short keys (FeatureSettings / avium.mk)
    private static final String PROP_ENABLED = "persist.avium.clkscr.en";
    private static final String PROP_TYPE = "persist.avium.clkscr.type";
    private static final String PROP_COLOR = "persist.avium.clkscr.color";
    private static final String PROP_HOUR_COLOR = "persist.avium.clkscr.hour";
    private static final String PROP_MINUTE_COLOR = "persist.avium.clkscr.min";
    private static final String PROP_WEEKDAY_COLOR = "persist.avium.clkscr.weekday";
    private static final String PROP_MONTH_COLOR = "persist.avium.clkscr.month";
    private static final String PROP_DAY_COLOR = "persist.avium.clkscr.day";
    private static final String PROP_DOT_COLOR = "persist.avium.clkscr.dot";
    private static final String PROP_SHOW_LUNAR = "persist.avium.clkscr.lunar";

    // Legacy long keys (upstream AviumUI)
    private static final String LEGACY_ENABLED = "persist.avium.customlockscreen.enable";
    private static final String LEGACY_TYPE = "persist.avium.customlockscreen.type";
    private static final String LEGACY_COLOR = "persist.avium.customlockscreen.color";
    private static final String LEGACY_HOUR = "persist.avium.customlockscreen.hour.color";
    private static final String LEGACY_MINUTE = "persist.avium.customlockscreen.minute.color";
    private static final String LEGACY_WEEKDAY = "persist.avium.customlockscreen.weekday.color";
    private static final String LEGACY_MONTH = "persist.avium.customlockscreen.month.color";
    private static final String LEGACY_DAY = "persist.avium.customlockscreen.day.color";
    private static final String LEGACY_DOT = "persist.avium.customlockscreen.dot.color";
    private static final String LEGACY_LUNAR = "persist.avium.customlockscreen.show_lunar";

    private static String getProp(String primary, String legacy, String def) {
        String v = SystemProperties.get(primary, "");
        if (!v.isEmpty()) {
            return v;
        }
        return SystemProperties.get(legacy, def);
    }

    private static boolean getBoolean(String primary, String legacy, boolean def) {
        // SystemProperties.getBoolean only takes one key; emulate fallback.
        if (!SystemProperties.get(primary, "").isEmpty()) {
            return SystemProperties.getBoolean(primary, def);
        }
        if (!SystemProperties.get(legacy, "").isEmpty()) {
            return SystemProperties.getBoolean(legacy, def);
        }
        return def;
    }

    private static int getInt(String primary, String legacy, int def) {
        if (!SystemProperties.get(primary, "").isEmpty()) {
            return SystemProperties.getInt(primary, def);
        }
        if (!SystemProperties.get(legacy, "").isEmpty()) {
            return SystemProperties.getInt(legacy, def);
        }
        return def;
    }

    public static boolean isEnabled() {
        return getBoolean(PROP_ENABLED, LEGACY_ENABLED, false);
    }

    public static int getClockType() {
        return getInt(PROP_TYPE, LEGACY_TYPE, 0);
    }

    @Deprecated
    public static String getClockColor() {
        return getProp(PROP_COLOR, LEGACY_COLOR, "white");
    }

    public static String getHourColor() {
        String hourColor = getProp(PROP_HOUR_COLOR, LEGACY_HOUR, "");
        if (hourColor.isEmpty()) {
            hourColor = getProp(PROP_COLOR, LEGACY_COLOR, "white");
        }
        return hourColor;
    }

    public static String getMinuteColor() {
        String minuteColor = getProp(PROP_MINUTE_COLOR, LEGACY_MINUTE, "");
        if (minuteColor.isEmpty()) {
            minuteColor = getProp(PROP_COLOR, LEGACY_COLOR, "white");
        }
        return minuteColor;
    }

    public static String getWeekdayColor() {
        String weekdayColor = getProp(PROP_WEEKDAY_COLOR, LEGACY_WEEKDAY, "");
        if (weekdayColor.isEmpty()) {
            weekdayColor = "white";
        }
        return weekdayColor;
    }

    public static String getMonthColor() {
        String monthColor = getProp(PROP_MONTH_COLOR, LEGACY_MONTH, "");
        if (monthColor.isEmpty()) {
            monthColor = "white";
        }
        return monthColor;
    }

    public static String getDayColor() {
        String dayColor = getProp(PROP_DAY_COLOR, LEGACY_DAY, "");
        if (dayColor.isEmpty()) {
            dayColor = "white";
        }
        return dayColor;
    }

    public static String getDotColor() {
        String dotColor = getProp(PROP_DOT_COLOR, LEGACY_DOT, "");
        if (dotColor.isEmpty()) {
            dotColor = "white";
        }
        return dotColor;
    }

    public static boolean hasSeparateHourMinuteColors() {
        String hourColor = getProp(PROP_HOUR_COLOR, LEGACY_HOUR, "");
        String minuteColor = getProp(PROP_MINUTE_COLOR, LEGACY_MINUTE, "");
        return !hourColor.isEmpty() || !minuteColor.isEmpty();
    }

    public static boolean shouldShowLunar() {
        boolean showLunar = getBoolean(PROP_SHOW_LUNAR, LEGACY_LUNAR, true);
        boolean isChinese = Locale.getDefault().getLanguage().equals(Locale.CHINESE.getLanguage());
        return showLunar && isChinese;
    }
}
