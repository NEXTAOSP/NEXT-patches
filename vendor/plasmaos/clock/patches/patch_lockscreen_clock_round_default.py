#!/usr/bin/env python3
"""Default lockscreen flex clock to non-round glyphs (Lunaris/stock preset look)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: lockscreen clock ROND default 0"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-clock] patched {path}")


def patch_flex_clock(source: Path) -> None:
    path = (
        source
        / "frameworks/base/packages/SystemUI/customization/src/com/android/systemui/"
        "shared/clocks/FlexClockController.kt"
    )
    if not path.is_file():
        print(f"[artistos-clock] skip {path.name} (missing)")
        return
    text = read(path)
    if MARKER in text:
        print(f"[artistos-clock] skip {path.name} (already patched)")
        return

    old_axes = (
        "                GSFAxes.ROUND.toClockAxis(\n"
        "                    type = AxisType.Boolean,\n"
        "                    currentValue = 100f,\n"
    )
    new_axes = (
        f"                // {MARKER}\n"
        "                GSFAxes.ROUND.toClockAxis(\n"
        "                    type = AxisType.Boolean,\n"
        "                    currentValue = 0f,\n"
    )
    if old_axes not in text:
        raise SystemExit(f"{path}: ROUND axis anchor missing")
    text = text.replace(old_axes, new_axes, 1)

    old_legacy = "            put(GSFAxes.ROUND, 100f)"
    new_legacy = f"            put(GSFAxes.ROUND, 0f)  // {MARKER}"
    if old_legacy not in text:
        raise SystemExit(f"{path}: LEGACY_FLEX_SETTINGS anchor missing")
    text = text.replace(old_legacy, new_legacy, 1)
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    patch_flex_clock(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
