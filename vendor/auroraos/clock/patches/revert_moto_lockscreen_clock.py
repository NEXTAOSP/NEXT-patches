#!/usr/bin/env python3
"""Revert AuroraOS Moto lockscreen clock style defaults (idempotent)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: default Moto lockscreen clock"
MOTO_STYLE = 7


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-clock] reverted {path}")


def revert_clock_style(source: Path) -> None:
    path = source / "frameworks/base/packages/SystemUI/src/com/android/systemui/clocks/ClockStyle.kt"
    if not path.is_file():
        return
    text = read(path)
    old = f"        // {MARKER}\n        private const val DEFAULT_STYLE = {MOTO_STYLE}"
    if old in text:
        write(path, text.replace(old, "        private const val DEFAULT_STYLE = 0", 1))
    elif MARKER in text:
        print(f"[artistos-clock] skip {path.name} (manual revert needed)")


def revert_keyguard_clock_style_section(source: Path) -> None:
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/sections/KeyguardClockStyleSection.kt"
    )
    if not path.is_file():
        return
    text = read(path)
    needle = f"ClockStyle.CLOCK_STYLE_KEY, {MOTO_STYLE}, UserHandle.USER_CURRENT  // {MARKER}"
    if needle in text:
        write(path, text.replace(needle, "ClockStyle.CLOCK_STYLE_KEY, 0, UserHandle.USER_CURRENT", 1))


def revert_clock_section(source: Path) -> None:
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/sections/ClockSection.kt"
    )
    if not path.is_file():
        return
    text = read(path)
    old = (
        "                    Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE,\n"
        f"                    {MOTO_STYLE},  // {MARKER}\n"
        "                    UserHandle.USER_CURRENT"
    )
    new = (
        "                    Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE,\n"
        "                    0,\n"
        "                    UserHandle.USER_CURRENT"
    )
    if old in text:
        write(path, text.replace(old, new, 1))


def revert_blueprint(path: Path) -> None:
    """Blueprint wiring for KeyguardClockStyleSection is intentional; only revert style defaults."""
    if not path.is_file():
        return
    text = read(path)
    if MARKER not in text:
        print(f"[artistos-clock] skip {path.name}")
        return
    text = text.replace(f"// {MARKER}\n", "", 1)
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1])
    revert_clock_style(source)
    revert_keyguard_clock_style_section(source)
    revert_clock_section(source)
    revert_blueprint(
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/blueprints/DefaultKeyguardBlueprint.kt"
    )
    revert_blueprint(
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/blueprints/SplitShadeKeyguardBlueprint.kt"
    )


if __name__ == "__main__":
    main()
