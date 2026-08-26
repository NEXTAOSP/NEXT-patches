#!/usr/bin/env python3
"""Extend Lunaris FontController for full system font overlay coverage."""
from __future__ import annotations

import sys
from pathlib import Path

FONT_CONTROLLER = Path(
    "frameworks/base/core/java/com/android/internal/util/lunaris/FontController.java"
)
THEME_UTILS = Path(
    "frameworks/base/core/java/com/android/internal/util/lunaris/ThemeUtils.java"
)

FONT_CONTROLLER_SRC = r'''/*
 * Copyright (C) 2025-2026 AxionOS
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
package com.android.internal.util.lunaris;

import android.app.ActivityThread;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.os.SystemProperties;
import android.util.ArrayMap;
import android.util.Log;
import android.util.LruCache;

import com.android.internal.R;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class FontController {

    private static final String TAG = "FontController";

    private static FontController sInstance;

    public static final String GSF_FONT = "google-sans-flex";
    public static final String PROP_DEFAULT_FONT = "persist.sys.ax_default_font";
    public static final String PROP_OVERLAY_FONTS = "persist.sys.ax_overlay_fonts";
    private static final String SEPARATOR = ":";

    private volatile String[] mFontConfig;
    private volatile String mRawProp;
    private volatile String mResourceCacheKey;

    private static final int IDX_BODY = 0;
    private static final int IDX_BODY_MEDIUM = 1;
    private static final int IDX_HEADLINE = 2;
    private static final int IDX_HEADLINE_MEDIUM = 3;
    private static final int FIELD_COUNT = 4;

    private final LruCache<String, Typeface> mCache = new LruCache<>(64);

    private static final Set<String> EXCLUDED_APPS = new HashSet<>(Arrays.asList(
            "it.subito",
            "tv.arte.plus7",
            "com.google.android.gm"
    ));

    private static final Set<String> WHITELIST_FONTS = new HashSet<>(Arrays.asList(
            "serif",
            "monospace",
            "cursive",
            "NotoSansSC",
            "NotoSansTC",
            "NotoSansJP",
            "NotoSansKR",
            "NotoColorEmoji",
            "NotoColorEmojiFlags",
            "NotoSansMono",
            "RobotoMono",
            "DroidSansMono",
            "CutiveMono",
            "CarroisGothicSC",
            "source-code-pro",
            "gs-clock",
            "google-sans-flex-clock"
    ));

    private static final Set<String> DEFAULT_BODY_FONTS = new HashSet<>(Arrays.asList(
            GSF_FONT,
            "sans-serif",
            "google-sans",
            "google-sans-text",
            "google-sans-flex"
    ));

    private static final String[][] WEIGHT_KEYWORDS = {
            {"thin", "100"},
            {"extralight", "200"},
            {"light", "300"},
            {"semibold", "600"},
            {"extrabold", "800"},
            {"bold", "700"},
            {"medium", "500"},
            {"black", "900"},
    };

    private static final Map<String, Integer> VARIABLE_WEIGHT_MAP = new ArrayMap<>();
    static {
        VARIABLE_WEIGHT_MAP.put("variable-display-large", 400);
        VARIABLE_WEIGHT_MAP.put("variable-display-medium", 400);
        VARIABLE_WEIGHT_MAP.put("variable-display-small", 400);
        VARIABLE_WEIGHT_MAP.put("variable-headline-large", 400);
        VARIABLE_WEIGHT_MAP.put("variable-headline-medium", 400);
        VARIABLE_WEIGHT_MAP.put("variable-headline-small", 400);
        VARIABLE_WEIGHT_MAP.put("variable-title-large", 400);
        VARIABLE_WEIGHT_MAP.put("variable-title-medium", 500);
        VARIABLE_WEIGHT_MAP.put("variable-title-small", 500);
        VARIABLE_WEIGHT_MAP.put("variable-label-large", 500);
        VARIABLE_WEIGHT_MAP.put("variable-label-medium", 500);
        VARIABLE_WEIGHT_MAP.put("variable-label-small", 500);
        VARIABLE_WEIGHT_MAP.put("variable-body-large", 400);
        VARIABLE_WEIGHT_MAP.put("variable-body-medium", 400);
        VARIABLE_WEIGHT_MAP.put("variable-body-small", 400);
        VARIABLE_WEIGHT_MAP.put("variable-display-large-emphasized", 500);
        VARIABLE_WEIGHT_MAP.put("variable-display-medium-emphasized", 500);
        VARIABLE_WEIGHT_MAP.put("variable-display-small-emphasized", 500);
        VARIABLE_WEIGHT_MAP.put("variable-headline-large-emphasized", 500);
        VARIABLE_WEIGHT_MAP.put("variable-headline-medium-emphasized", 500);
        VARIABLE_WEIGHT_MAP.put("variable-headline-small-emphasized", 500);
        VARIABLE_WEIGHT_MAP.put("variable-title-large-emphasized", 500);
        VARIABLE_WEIGHT_MAP.put("variable-title-medium-emphasized", 600);
        VARIABLE_WEIGHT_MAP.put("variable-title-small-emphasized", 600);
        VARIABLE_WEIGHT_MAP.put("variable-label-large-emphasized", 600);
        VARIABLE_WEIGHT_MAP.put("variable-label-medium-emphasized", 600);
        VARIABLE_WEIGHT_MAP.put("variable-label-small-emphasized", 600);
        VARIABLE_WEIGHT_MAP.put("variable-body-large-emphasized", 500);
        VARIABLE_WEIGHT_MAP.put("variable-body-medium-emphasized", 500);
        VARIABLE_WEIGHT_MAP.put("variable-body-small-emphasized", 500);
    }

    public static FontController get() {
        if (sInstance == null) {
            sInstance = new FontController();
        }
        return sInstance;
    }

    private FontController() {}

    public static String getBodyFont() {
        return get().resolveConfig()[IDX_BODY];
    }

    public static String getBodyFontMedium() {
        return get().resolveConfig()[IDX_BODY_MEDIUM];
    }

    public static String getHeadlineFont() {
        return get().resolveConfig()[IDX_HEADLINE];
    }

    public static String getHeadlineFontMedium() {
        return get().resolveConfig()[IDX_HEADLINE_MEDIUM];
    }

    public static boolean isCustomFontActive() {
        String body = getBodyFont();
        return body != null && !DEFAULT_BODY_FONTS.contains(body);
    }

    public static boolean isExcludedApp() {
        String pkg = getCurrentPackageName();
        return pkg != null && EXCLUDED_APPS.contains(pkg);
    }

    public static boolean isFontWhitelisted(String familyName) {
        if (familyName == null) return false;
        for (String wl : WHITELIST_FONTS) {
            if (familyName.contains(wl)) return true;
        }
        return false;
    }

    public static void syncOverlayFontProperty(Resources overlayRes, String overlayPackage,
            boolean disable) {
        if (disable) {
            SystemProperties.set(PROP_OVERLAY_FONTS, "");
        } else {
            String body = readOverlayString(overlayRes, overlayPackage, "config_bodyFontFamily");
            String bodyMedium = readOverlayString(overlayRes, overlayPackage,
                    "config_bodyFontFamilyMedium");
            String headline = readOverlayString(overlayRes, overlayPackage,
                    "config_headlineFontFamily");
            String headlineMedium = readOverlayString(overlayRes, overlayPackage,
                    "config_headlineFontFamilyMedium");
            SystemProperties.set(PROP_OVERLAY_FONTS,
                    body + SEPARATOR + bodyMedium + SEPARATOR + headline + SEPARATOR
                            + headlineMedium);
        }
        clearCaches();
    }

    private static String readOverlayString(Resources overlayRes, String overlayPackage,
            String configName) {
        try {
            int resId = overlayRes.getIdentifier(configName, "string", overlayPackage);
            if (resId == 0) {
                return overlayPackage;
            }
            return overlayRes.getString(resId);
        } catch (Exception e) {
            return overlayPackage;
        }
    }

    public static Typeface getOverrideTypeface(String familyName) {
        if (familyName == null) return null;
        if (isExcludedApp()) return null;
        if (isFontWhitelisted(familyName)) return null;
        if (!isCustomFontActive()) return null;

        FontController fc = get();
        String[] config = fc.resolveConfig();

        if (familyName.equals(config[IDX_BODY])
                || familyName.equals(config[IDX_HEADLINE])
                || familyName.equals(config[IDX_BODY_MEDIUM])
                || familyName.equals(config[IDX_HEADLINE_MEDIUM])) {
            Typeface tf = Typeface.lookupSystemFontMapOnly(familyName);
            return tf != Typeface.DEFAULT ? tf : null;
        }

        if (!familyName.startsWith("variable-") && !isRedirectableSystemFamily(familyName)) {
            return null;
        }

        String baseName = pickConfigFamily(config, familyName, resolveWeight(familyName));
        Typeface cached = fc.mCache.get(familyName);
        if (cached != null) return cached;

        Typeface result = Typeface.lookupSystemFontMapOnly(baseName);
        if (result == null || result == Typeface.DEFAULT) {
            return null;
        }
        fc.mCache.put(familyName, result);
        return result;
    }

    private static boolean isRedirectableSystemFamily(String name) {
        if ("sans-serif".equals(name) || name.startsWith("sans-serif-")
                || "font-family-flex-device-default".equals(name)) {
            return true;
        }
        return name.startsWith("google-sans") && !name.contains("clock");
    }

    private static String pickConfigFamily(String[] config, String name, int weight) {
        if (name.startsWith("variable-headline")
                || name.startsWith("google-sans") && !name.contains("text")) {
            return weight >= 500 ? config[IDX_HEADLINE_MEDIUM] : config[IDX_HEADLINE];
        }
        return weight >= 500 ? config[IDX_BODY_MEDIUM] : config[IDX_BODY];
    }

    private static int resolveWeight(String name) {
        if (name.startsWith("variable-")) {
            Integer exact = VARIABLE_WEIGHT_MAP.get(name);
            if (exact != null) return exact;
            return name.endsWith("-emphasized") ? 500 : 400;
        }

        for (String[] entry : WEIGHT_KEYWORDS) {
            if (name.contains(entry[0])) return Integer.parseInt(entry[1]);
        }
        return 400;
    }

    public static void clearCaches() {
        FontController fc = get();
        fc.mCache.evictAll();
        fc.mFontConfig = null;
        fc.mRawProp = null;
        fc.mResourceCacheKey = null;
    }

    private String[] resolveConfig() {
        String defaultFont = SystemProperties.get(PROP_DEFAULT_FONT, GSF_FONT);
        String raw = SystemProperties.get(PROP_OVERLAY_FONTS, "");
        String[] fromResources = readConfigFromResources();
        String resourceKey = fromResources == null ? "" : String.join(SEPARATOR, fromResources);

        if (raw.equals(mRawProp) && resourceKey.equals(mResourceCacheKey) && mFontConfig != null) {
            return mFontConfig;
        }

        String[] config;
        if (!raw.isEmpty()) {
            String[] parts = raw.split(SEPARATOR, -1);
            config = new String[FIELD_COUNT];
            for (int i = 0; i < FIELD_COUNT; i++) {
                config[i] = (i < parts.length && !parts[i].isEmpty())
                        ? parts[i] : defaultFont;
            }
        } else if (fromResources != null && isCustomFontName(fromResources[IDX_BODY])) {
            config = fromResources;
        } else {
            config = new String[] { defaultFont, defaultFont, defaultFont, defaultFont };
        }

        mRawProp = raw;
        mResourceCacheKey = resourceKey;
        mFontConfig = config;
        logger("Font config: body=" + config[IDX_BODY]
                + " bodyMed=" + config[IDX_BODY_MEDIUM]
                + " headline=" + config[IDX_HEADLINE]
                + " headlineMed=" + config[IDX_HEADLINE_MEDIUM]);
        return config;
    }

    private static boolean isCustomFontName(String body) {
        return body != null && !DEFAULT_BODY_FONTS.contains(body);
    }

    private static String[] readConfigFromResources() {
        try {
            Resources res = Resources.getSystem();
            return new String[] {
                    res.getString(R.string.config_bodyFontFamily),
                    res.getString(R.string.config_bodyFontFamilyMedium),
                    res.getString(R.string.config_headlineFontFamily),
                    res.getString(R.string.config_headlineFontFamilyMedium),
            };
        } catch (Exception e) {
            return null;
        }
    }

    private static String getCurrentPackageName() {
        try {
            return ActivityThread.currentPackageName();
        } catch (Exception e) {
            return null;
        }
    }

    private static void logger(String msg) {
        if (SystemProperties.getBoolean("persist.sys.ax_font_debug", false)) {
            Log.d(TAG, msg);
        }
    }
}
'''

THEME_UTILS_IMPORT = (
    "import com.android.internal.util.lunaris.FontController;\n"
    "import android.graphics.Typeface;\n"
)
THEME_UTILS_HOOK = '''
            if (FONT_KEY.equals(category)) {
                try {
                    if (target.equals(packageName)) {
                        FontController.syncOverlayFontProperty(null, null, true);
                    } else {
                        Resources overlayRes = pm.getResourcesForApplication(packageName);
                        FontController.syncOverlayFontProperty(overlayRes, packageName, false);
                    }
                    Typeface.changeFont();
                } catch (Exception e) {
                    Log.e(TAG, "Failed to sync font overlay property", e);
                }
            }

'''


TYPEFACE = Path("frameworks/base/graphics/java/android/graphics/Typeface.java")


def patch_font_controller(source: Path) -> None:
    path = source / FONT_CONTROLLER
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(FONT_CONTROLLER_SRC, encoding="utf-8")
    print(f"[artistos-fonts] patched {path}")


def patch_typeface(source: Path) -> None:
    path = source / TYPEFACE
    text = path.read_text(encoding="utf-8")
    lookup_hook = """    /** @hide */
    public static Typeface lookupSystemFontMapOnly(@NonNull String familyName) {
        Typeface tf = sSystemFontMap.get(familyName);
        return tf == null ? Typeface.DEFAULT : tf;
    }

    /** @hide */
    public static Typeface getSystemDefaultTypeface(@NonNull String familyName) {
        if (DEFAULT.mPendingTypeface != null && DEFAULT.mPendingTypeface.get() == null) {
            return lookupSystemFontMapOnly(familyName);
        }
        Typeface tf = FontController.getOverrideTypeface(familyName);
        if (tf != null) {
            return tf;
        }
        return lookupSystemFontMapOnly(familyName);
    }"""
    plain_lookup = """    /** @hide */
    public static Typeface getSystemDefaultTypeface(@NonNull String familyName) {
        Typeface tf = sSystemFontMap.get(familyName);
        return tf == null ? Typeface.DEFAULT : tf;
    }"""
    if "lookupSystemFontMapOnly" in text and "FontController.getOverrideTypeface(familyName)" in text:
        print(f"[artistos-fonts] already patched {path}")
        return
    if plain_lookup in text:
        text = text.replace(plain_lookup, lookup_hook, 1)
        path.write_text(text, encoding="utf-8")
        print(f"[artistos-fonts] patched {path}")
        return
    if "lookupSystemFontMapOnly" in text:
        print(f"[artistos-fonts] {path}: unexpected Typeface layout, skipped")
        return
    raise SystemExit(f"{path}: getSystemDefaultTypeface anchor not found")


def patch_theme_utils(source: Path) -> None:
    path = source / THEME_UTILS
    text = path.read_text(encoding="utf-8")
    if "FontController.syncOverlayFontProperty" in text:
        print(f"[artistos-fonts] already patched {path}")
        return
    if "import com.android.internal.util.lunaris.FontController;" not in text:
        text = text.replace(
            "import com.android.internal.util.lunaris.ThemeUtils;",
            "import com.android.internal.util.lunaris.FontController;\n",
            1,
        )
    if "import android.graphics.Typeface;" not in text:
        text = text.replace(
            "import android.graphics.Typeface;\nimport android.graphics.drawable.Drawable;\n",
            "import android.graphics.Typeface;\nimport android.graphics.drawable.Drawable;\n",
            1,
        )
        if "import android.graphics.Typeface;" not in text:
            text = text.replace(
                "import android.graphics.drawable.Drawable;\n",
                "import android.graphics.Typeface;\nimport android.graphics.drawable.Drawable;\n",
                1,
            )
    anchor = "        } catch (RemoteException e) {\n            Log.e(TAG, \"RemoteException while setting overlay: \" + e.getMessage(), e);\n        }"
    if anchor not in text:
        raise SystemExit(f"{path}: setOverlayEnabled anchor not found")
    text = text.replace(
        anchor,
        THEME_UTILS_HOOK + anchor,
        1,
    )
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-fonts] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    patch_font_controller(source)
    patch_typeface(source)
    patch_theme_utils(source)


if __name__ == "__main__":
    main()
