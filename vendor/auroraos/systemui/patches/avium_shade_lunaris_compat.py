#!/usr/bin/env python3
"""Rewire Avium shade/QS imports to Lunaris SystemUI package layout."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: avium shade lunaris compat"

REPLACEMENTS = (
    (
        "com.android.systemui.biometrics.domain.interactor.DisplayStateInteractor",
        "com.android.systemui.display.domain.interactor.DisplayStateInteractor",
    ),
    (
        "com.android.systemui.recents.LauncherProxyService.LauncherProxyListener",
        "com.android.systemui.LauncherProxyService.LauncherProxyListener",
    ),
    (
        "com.android.systemui.recents.LauncherProxyService",
        "com.android.systemui.LauncherProxyService",
    ),
)


def patch_file(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return False
    original = text
    for old, new in REPLACEMENTS:
        text = text.replace(old, new)
    if text == original:
        return False
    path.write_text(text, encoding="utf-8")
    return True


def patch_tree(root: Path) -> None:
    targets = [
        root / "src/com/android/systemui/shade",
        root / "src/com/android/systemui/qs/ui",
        root / "compose/features/src/com/android/systemui/qs",
        root / "compose/features/src/com/android/systemui/shade",
    ]
    changed = 0
    for base in targets:
        if not base.is_dir():
            continue
        for path in base.rglob("*"):
            if path.suffix not in {".kt", ".java"}:
                continue
            if patch_file(path):
                changed += 1
                print(f"[artistos-avium-compat] patched {path.relative_to(root)}")
    print(f"[artistos-avium-compat] {changed} file(s) updated under {root}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SystemUI-root>")
    patch_tree(Path(sys.argv[1]))
