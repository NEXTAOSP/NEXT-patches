#!/usr/bin/env python3
"""Fix launcher grid customization API for AlphaThemePicker / WallpaperPicker."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: grid is_default by name"

OLD_GRID = (
    "                            .add(KEY_IS_DEFAULT, mIdp.numColumns == gridOption.numColumns\n"
    "                                    && mIdp.numRows == gridOption.numRows)"
)

NEW_GRID = f"""                            // {MARKER}
                            .add(KEY_IS_DEFAULT, TextUtils.equals(
                                    mPrefs.get(LauncherPrefs.GRID_NAME), gridOption.name))"""


def patch_file(path: Path) -> bool:
    if not path.is_file():
        return False
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma-grid] skip {path} (already patched)")
        return True
    if OLD_GRID not in text:
        print(f"[plasma-grid] WARN: anchor missing in {path}")
        return False
    path.write_text(text.replace(OLD_GRID, NEW_GRID, 1), encoding="utf-8")
    print(f"[plasma-grid] patched {path}")
    return True


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    root = Path(__file__).resolve().parents[2]
    targets = [
        source / "packages/apps/Launcher3/src/com/android/launcher3/graphics/GridCustomizationsProxy.java",
        root
        / "nothing-interrupt/AuroraNothingLauncher/src/com/android/launcher3/graphics/GridCustomizationsProxy.java",
    ]
    ok = False
    for t in targets:
        if patch_file(t):
            ok = True
    if not ok:
        raise SystemExit("patch_launcher_grid_customization: no targets patched")
    print("[plasma-grid] done")


if __name__ == "__main__":
    main()
