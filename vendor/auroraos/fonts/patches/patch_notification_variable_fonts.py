#!/usr/bin/env python3
"""Route notification small-text styles through system font overlay config strings."""
from __future__ import annotations

import sys
from pathlib import Path

STYLES = Path(
    "frameworks/base/core/res/res/values/styles_device_defaults.xml"
)

REPLACEMENTS = {
    "variable-body-small": "@string/config_bodyFontFamily",
    "variable-body-medium": "@string/config_bodyFontFamilyMedium",
    "variable-label-small-emphasized": "@string/config_bodyFontFamilyMedium",
    "variable-title-small-emphasized": "@string/config_headlineFontFamilyMedium",
}


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    path = Path(sys.argv[1]) / STYLES
    text = path.read_text(encoding="utf-8")
    if "Notification.Label" not in text:
        raise SystemExit(f"{path}: missing Notification.Label style")

    original = text
    for old, new in REPLACEMENTS.items():
        text = text.replace(old, new)

    if text == original:
        print(f"[artistos-fonts] already patched {path}")
        return

    path.write_text(text, encoding="utf-8")
    count = sum(original.count(old) for old in REPLACEMENTS)
    print(f"[artistos-fonts] patched {path} ({count} variable-* entries)")


if __name__ == "__main__":
    main()
