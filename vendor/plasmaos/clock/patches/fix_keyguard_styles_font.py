#!/usr/bin/env python3
"""Fix corrupted TextAppearance.Keyguard fontFamily entries (idempotent)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: fix keyguard TextAppearance.Keyguard fonts"

BROKEN = (
    '        <item name="android:fontFamily">variable-title-small</item>\n'
    '        <item name="android:fontFamily"></item>\n'
)

FIXED = (
    f"        <!-- {MARKER} -->\n"
    '        <item name="android:fontFamily">@*android:string/config_headlineFontFamily</item>\n'
)

EMPTY_TAIL = '        <item name="android:fontFamily"></item>\n'


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    path = (
        Path(sys.argv[1])
        / "frameworks/base/packages/SystemUI/res-keyguard/values/styles.xml"
    )
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[artistos-clock] skip {path.name} (already fixed)")
        return
    if BROKEN in text:
        text = text.replace(BROKEN, FIXED, 1)
    elif EMPTY_TAIL in text and "featureFlag=\"com.android.systemui.lockscreen_font\"" in text:
        text = text.replace(EMPTY_TAIL, "", 1)
        if MARKER not in text:
            text = text.replace(
                "<style name=\"TextAppearance.Keyguard\">",
                f"<style name=\"TextAppearance.Keyguard\">\n        <!-- {MARKER} -->",
                1,
            )
    else:
        print(f"[artistos-clock] skip {path.name} (no broken fontFamily block)")
        return
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-clock] fixed {path}")


if __name__ == "__main__":
    main()
