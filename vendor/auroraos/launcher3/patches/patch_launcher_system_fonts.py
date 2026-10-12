#!/usr/bin/env python3
"""Use system config fonts in Launcher3 instead of Google Sans variable families."""
from __future__ import annotations

import re
import sys
from pathlib import Path

REPLACEMENTS = {
    "variable-headline-small-emphasized": "@*android:string/config_headlineFontFamilyMedium",
    "variable-headline-small": "@*android:string/config_headlineFontFamily",
    "variable-title-medium-emphasized": "@*android:string/config_headlineFontFamilyMedium",
    "variable-title-medium": "@*android:string/config_headlineFontFamily",
    "variable-title-small-emphasized": "@*android:string/config_headlineFontFamilyMedium",
    "variable-title-small": "@*android:string/config_headlineFontFamily",
    "variable-label-large-emphasized": "@*android:string/config_bodyFontFamilyMedium",
    "variable-label-large": "@*android:string/config_bodyFontFamily",
    "variable-body-large": "@*android:string/config_bodyFontFamily",
    "variable-body-medium-emphasized": "@*android:string/config_bodyFontFamilyMedium",
    "variable-body-medium": "@*android:string/config_bodyFontFamily",
    "variable-body-small": "@*android:string/config_bodyFontFamily",
}


def patch_styles(styles_xml: Path) -> None:
    text = styles_xml.read_text(encoding="utf-8")
    original = text
    for old, new in REPLACEMENTS.items():
        text = text.replace(
            f'<item name="android:fontFamily">{old}</item>',
            f'<item name="android:fontFamily">{new}</item>',
        )
    if text == original:
        print(f"[artistos-fonts] no launcher font changes needed in {styles_xml}")
        return
    styles_xml.write_text(text, encoding="utf-8")
    print(f"[artistos-fonts] patched {styles_xml}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    styles = Path(sys.argv[1]) / "packages/apps/Launcher3/res/values/styles.xml"
    patch_styles(styles)


if __name__ == "__main__":
    main()
