#!/usr/bin/env python3
"""Disable vendor/voltage Launcher3 overlay so Axion/Rising UI is not overwritten."""
from __future__ import annotations

import sys
from pathlib import Path


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    overlay = source / "vendor/voltage/overlay/common/packages/apps/Launcher3"
    disabled = overlay.with_name("Launcher3.voltage-plasma-disabled")
    if overlay.is_dir():
        overlay.rename(disabled)
        print(f"[plasma-axion-launcher] disabled Voltage Launcher3 overlay -> {disabled.name}")
    elif disabled.is_dir():
        print("[plasma-axion-launcher] Voltage Launcher3 overlay already disabled")
    else:
        print("[plasma-axion-launcher] Voltage Launcher3 overlay absent (ok after sync)")


if __name__ == "__main__":
    main()
