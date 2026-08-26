#!/usr/bin/env python3
"""Route SettingsLib API 36 expressive typography through system font overlays."""
from __future__ import annotations

import re
import sys
from pathlib import Path

CONFIG_SNIPPET = """    <string name="settingslib_config_bodyFontFamily" translatable="false">@*android:string/config_bodyFontFamily</string>
    <string name="settingslib_config_bodyFontFamilyMedium" translatable="false">@*android:string/config_bodyFontFamilyMedium</string>
    <string name="settingslib_config_headlineFontFamilyMedium" translatable="false">@*android:string/config_headlineFontFamilyMedium</string>
"""

VARIABLE_RE = re.compile(
    r'(<item name="android:fontFamily">)variable-([a-z]+)-[a-z]+(-emphasized)?</item>'
)


def map_variable(match: re.Match[str]) -> str:
    prefix = match.group(1)
    role = match.group(2)
    emphasized = match.group(3) is not None
    if role in ("display", "headline", "title"):
        family = (
            "@string/settingslib_config_headlineFontFamilyMedium"
            if emphasized
            else "@string/settingslib_config_headlineFontFamily"
        )
    else:
        family = (
            "@string/settingslib_config_bodyFontFamilyMedium"
            if emphasized
            else "@string/settingslib_config_bodyFontFamily"
        )
    return f"{prefix}{family}</item>"


def patch_config(config_xml: Path) -> None:
    text = config_xml.read_text(encoding="utf-8")
    if "settingslib_config_bodyFontFamily" in text:
        print(f"[artistos-fonts] already patched {config_xml}")
        return
    needle = "settingslib_config_headlineFontFamily"
    if needle not in text:
        raise SystemExit(f"{config_xml}: missing {needle}")
    text = text.replace(
        f'    <string name="{needle}"',
        CONFIG_SNIPPET + f'    <string name="{needle}"',
        1,
    )
    config_xml.write_text(text, encoding="utf-8")
    print(f"[artistos-fonts] patched {config_xml}")


def patch_v36_styles(styles_xml: Path) -> None:
    text = styles_xml.read_text(encoding="utf-8")
    if "variable-body-medium" not in text and "variable-title-medium" not in text:
        print(f"[artistos-fonts] already patched {styles_xml}")
        return
    new_text, count = VARIABLE_RE.subn(map_variable, text)
    if count == 0:
        raise SystemExit(f"{styles_xml}: no variable-* fontFamily entries found")
    styles_xml.write_text(new_text, encoding="utf-8")
    print(f"[artistos-fonts] patched {styles_xml} ({count} fontFamily entries)")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    base = (
        Path(sys.argv[1])
        / "frameworks/base/packages/SettingsLib/SettingsTheme/res"
    )
    patch_config(base / "values/config.xml")
    patch_v36_styles(base / "values-v36/styles_expressive.xml")


if __name__ == "__main__":
    main()
