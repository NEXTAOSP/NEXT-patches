#!/usr/bin/env python3
"""Fix Avium NPVC Dagger injection for Lunaris KeyguardTouchViewBinder."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: npvc keyguard touch factory"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[artistos-npvc] already patched {path}")
        return
    old_param = "KeyguardTouchHandlingViewModel keyguardTouchHandlingViewModel,"
    new_param = (
        "KeyguardTouchHandlingViewModel.Factory keyguardTouchHandlingViewModelFactory,"
    )
    old_bind = "                keyguardTouchHandlingViewModel,"
    new_bind = "                keyguardTouchHandlingViewModelFactory,"
    if old_param not in text or old_bind not in text:
        print(f"[artistos-npvc] skip {path}: Lunaris NPVC (no KeyguardTouchHandlingViewModel inject)")
        return
    text = text.replace(old_param, new_param, 1)
    text = text.replace(old_bind, new_bind, 1)
    text = text.replace(
        "        KeyguardTouchViewBinder.bind(",
        f"        // {MARKER}\n        KeyguardTouchViewBinder.bind(",
        1,
    )
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-npvc] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} NotificationPanelViewController.java")
    patch(Path(sys.argv[1]))
