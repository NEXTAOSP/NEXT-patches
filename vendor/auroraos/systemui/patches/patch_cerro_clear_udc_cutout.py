#!/usr/bin/env python3
"""AuroraOS: clear cerro UDC DisplayCutout RectApproximation (landscape side gap).

Vendor RRO defines a ~68x93 top rect, which becomes a landscape side inset for ALL
windows (Settings/QS/status bar). UDC does not need that physical hole approximation.

Keep config_fillMainBuiltInDisplayCutout=true — SystemUI only draws
config_frontBuiltInDisplayCutoutProtection (black UDC circle) when that flag is true.
An earlier AuroraOS build wrongly flipped fill to false and broke front-camera protection.

Truth source applied into:
  device/nubia/sm8650-common/rro_overlays/FrameworksResTarget_Vendor/res/values/config.xml
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: clear UDC cutout rect approximation"


def ensure_fill_true(text: str) -> tuple[str, bool]:
    if 'config_fillMainBuiltInDisplayCutout">true</bool>' in text:
        return text, False
    new, n = re.subn(
        r'<bool name="config_fillMainBuiltInDisplayCutout">false</bool>',
        '<bool name="config_fillMainBuiltInDisplayCutout">true</bool>',
        text,
        count=1,
    )
    return new, n == 1


def patch_config(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    text, repaired = ensure_fill_true(text)
    if repaired:
        print(f"[plasma-cutout] restored fillMainBuiltInDisplayCutout=true in {path}")

    if MARKER in text:
        if repaired:
            path.write_text(text, encoding="utf-8")
        print(f"[plasma-cutout] already patched {path}")
        return

    text2, n1 = re.subn(
        r'(<string\s+translatable="false"\s+name="config_mainBuiltInDisplayCutoutRectApproximation">)'
        r'.*?(</string>)',
        rf'\1\n        <!-- {MARKER}: UDC — no landscape/app safe-inset hole -->\n'
        rf'\2',
        text,
        count=1,
        flags=re.S,
    )
    if n1 != 1:
        text2, n1 = re.subn(
            r'(<string\s+name="config_mainBuiltInDisplayCutoutRectApproximation"\s+translatable="false">)'
            r'.*?(</string>)',
            rf'\1\n        <!-- {MARKER}: UDC — no landscape/app safe-inset hole -->\n'
            rf'\2',
            text,
            count=1,
            flags=re.S,
        )
    if n1 != 1:
        raise SystemExit(f"[plasma-cutout] RectApproximation block not found in {path}")

    path.write_text(text2, encoding="utf-8")
    print(f"[plasma-cutout] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SOURCE_DIR>")
    root = Path(sys.argv[1])
    cfg = (
        root
        / "device/nubia/sm8650-common/rro_overlays/FrameworksResTarget_Vendor/res/values/config.xml"
    )
    if not cfg.is_file():
        raise SystemExit(f"missing {cfg}")
    patch_config(cfg)
