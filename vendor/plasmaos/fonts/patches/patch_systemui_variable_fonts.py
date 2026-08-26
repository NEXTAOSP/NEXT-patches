#!/usr/bin/env python3
"""Route SystemUI QS/header compose typography through overlay font config."""
from __future__ import annotations

import sys
from pathlib import Path

SYSTEMUI_STYLES = Path(
    "frameworks/base/packages/SystemUI/res/values/styles.xml"
)
TYPEFACE_TOKENS = Path(
    "frameworks/base/packages/SystemUI/compose/core/src/com/android/compose/theme/typography/TypefaceTokens.kt"
)

STYLE_REPLACEMENTS = {
    "variable-body-medium-emphasized": "@*android:string/config_bodyFontFamilyMedium",
}

TYPEFACE_TOKENS_SRC = r'''/*
 * Copyright (C) 2022 The Android Open Source Project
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

@file:OptIn(ExperimentalTextApi::class)

package com.android.compose.theme.typography

import android.content.Context
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

internal class TypefaceTokens(typefaceNames: TypefaceNames) {
    companion object {
        val WeightMedium = FontWeight.Medium
        val WeightRegular = FontWeight.Normal
    }

    private val brandFont = DeviceFontFamilyName(typefaceNames.brand)
    private val plainFont = DeviceFontFamilyName(typefaceNames.plain)

    val brand =
        FontFamily(
            Font(brandFont, weight = WeightMedium),
            Font(brandFont, weight = WeightRegular),
        )
    val plain =
        FontFamily(
            Font(plainFont, weight = WeightMedium),
            Font(plainFont, weight = WeightRegular),
        )

    // Emphasized styles follow the active system font overlay instead of GSF variable fonts.
    val displayLargeEmphasized = FontFamily(Font(brandFont, weight = WeightMedium))
    val displayMediumEmphasized = FontFamily(Font(brandFont, weight = WeightMedium))
    val displaySmallEmphasized = FontFamily(Font(brandFont, weight = WeightMedium))
    val headlineLargeEmphasized = FontFamily(Font(brandFont, weight = WeightMedium))
    val headlineMediumEmphasized = FontFamily(Font(brandFont, weight = WeightMedium))
    val headlineSmallEmphasized = FontFamily(Font(brandFont, weight = WeightMedium))
    val titleLargeEmphasized = FontFamily(Font(brandFont, weight = WeightMedium))
    val titleMediumEmphasized = FontFamily(Font(brandFont, weight = WeightMedium))
    val titleSmallEmphasized = FontFamily(Font(brandFont, weight = WeightMedium))
    val bodyLargeEmphasized = FontFamily(Font(plainFont, weight = WeightMedium))
    val bodyMediumEmphasized = FontFamily(Font(plainFont, weight = WeightMedium))
    val bodySmallEmphasized = FontFamily(Font(plainFont, weight = WeightMedium))
    val labelLargeEmphasized = FontFamily(Font(plainFont, weight = WeightMedium))
    val labelMediumEmphasized = FontFamily(Font(plainFont, weight = WeightMedium))
    val labelSmallEmphasized = FontFamily(Font(plainFont, weight = WeightMedium))
}

internal data class TypefaceNames
private constructor(
    val brand: String,
    val plain: String,
) {
    private enum class Config(val configName: String, val default: String) {
        Brand("config_headlineFontFamily", "sans-serif"),
        Plain("config_bodyFontFamily", "sans-serif"),
    }

    companion object {
        fun get(context: Context): TypefaceNames {
            return TypefaceNames(
                brand = getTypefaceName(context, Config.Brand),
                plain = getTypefaceName(context, Config.Plain),
            )
        }

        private fun getTypefaceName(context: Context, config: Config): String {
            return context
                .getString(context.resources.getIdentifier(config.configName, "string", "android"))
                .takeIf { it.isNotEmpty() }
                ?: config.default
        }
    }
}
'''


def patch_styles(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    original = text
    for old, new in STYLE_REPLACEMENTS.items():
        text = text.replace(old, new)
    if text == original:
        print(f"[artistos-fonts] already patched {path}")
        return
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-fonts] patched {path}")


def patch_typeface_tokens(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "Emphasized styles follow the active system font overlay" in text:
        print(f"[artistos-fonts] already patched {path}")
        return
    path.write_text(TYPEFACE_TOKENS_SRC, encoding="utf-8")
    print(f"[artistos-fonts] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    base = Path(sys.argv[1])
    patch_styles(base / SYSTEMUI_STYLES)
    patch_typeface_tokens(base / TYPEFACE_TOKENS)


if __name__ == "__main__":
    main()
