#!/usr/bin/env python3
"""Bump Rising/Axion Launcher3 minSdk to match Voltage SettingsLib (37)."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: Axion Launcher minSdk 37"


def patch_manifest(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text and 'minSdkVersion="37"' in text:
        print(f"[axion-minsdk] skip {path.name}")
        return
    new, n = re.subn(
        r'<uses-sdk\s+android:targetSdkVersion="\d+"\s+android:minSdkVersion="\d+"\s*/>',
        f'<uses-sdk android:targetSdkVersion="37" android:minSdkVersion="37"/><!-- {MARKER} -->',
        text,
        count=1,
    )
    if n != 1:
        raise SystemExit(f"{path}: uses-sdk anchor missing")
    path.write_text(new, encoding="utf-8")
    print(f"[axion-minsdk] patched {path}")


def patch_bp(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if 'min_launcher3_sdk_version = "37"' in text and MARKER in text:
        print(f"[axion-minsdk] skip {path.name}")
        return
    new, n = re.subn(
        r'min_launcher3_sdk_version = "\d+"',
        f'min_launcher3_sdk_version = "37"  // {MARKER}',
        text,
        count=1,
    )
    if n != 1:
        raise SystemExit(f"{path}: min_launcher3_sdk_version missing")
    path.write_text(new, encoding="utf-8")
    print(f"[axion-minsdk] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <Launcher3 root>")
    root = Path(sys.argv[1])
    patch_manifest(root / "AndroidManifest.xml")
    patch_bp(root / "Android.bp")


if __name__ == "__main__":
    main()
