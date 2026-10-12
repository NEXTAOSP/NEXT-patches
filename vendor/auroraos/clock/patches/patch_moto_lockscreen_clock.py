#!/usr/bin/env python3
"""Default lockscreen clock to Lunaris Moto style (idempotent)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: default Moto lockscreen clock"
MOTO_STYLE = 7


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-clock] patched {path}")


def replace_int_default(text: str, old: str, new: str, label: str) -> str:
    if new in text and MARKER in text:
        return text
    if old not in text:
        raise SystemExit(f"{label}: anchor not found: {old!r}")
    return text.replace(old, new, 1)


def patch_clock_style(source: Path) -> None:
    path = source / "frameworks/base/packages/SystemUI/src/com/android/systemui/clocks/ClockStyle.kt"
    text = read(path)
    if MARKER in text:
        print(f"[artistos-clock] skip {path.name} (already patched)")
        return
    text = text.replace(
        "        private const val DEFAULT_STYLE = 0",
        f"        // {MARKER}\n        private const val DEFAULT_STYLE = {MOTO_STYLE}",
        1,
    )
    write(path, text)


def patch_keyguard_clock_style_section(source: Path) -> None:
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/sections/KeyguardClockStyleSection.kt"
    )
    text = read(path)
    if MARKER in text:
        print(f"[artistos-clock] skip {path.name} (already patched)")
        return
    text = text.replace(
        "                ClockStyle.CLOCK_STYLE_KEY, 0, UserHandle.USER_CURRENT",
        f"                ClockStyle.CLOCK_STYLE_KEY, {MOTO_STYLE}, UserHandle.USER_CURRENT  // {MARKER}",
    )
    write(path, text)


def patch_clock_section(source: Path) -> None:
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/sections/ClockSection.kt"
    )
    text = read(path)
    if MARKER in text:
        print(f"[artistos-clock] skip {path.name} (already patched)")
        return
    text = text.replace(
        "                    Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE,\n"
        "                    0,\n"
        "                    UserHandle.USER_CURRENT",
        "                    Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE,\n"
        f"                    {MOTO_STYLE},  // {MARKER}\n"
        "                    UserHandle.USER_CURRENT",
        1,
    )
    write(path, text)


def patch_default_blueprint(source: Path) -> None:
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/blueprints/DefaultKeyguardBlueprint.kt"
    )
    text = read(path)
    if MARKER in text:
        print(f"[artistos-clock] skip {path.name} (already patched)")
        return

    if "KeyguardClockStyleSection" not in text:
        text = text.replace(
            "import com.android.systemui.keyguard.ui.view.layout.sections.ClockSection\n",
            "import com.android.systemui.keyguard.ui.view.layout.sections.ClockSection\n"
            "import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardClockStyleSection\n",
            1,
        )
        text = text.replace(
            "    private val clockSection: ClockSection,\n",
            "    private val clockSection: ClockSection,\n"
            "    private val keyguardClockStyleSection: KeyguardClockStyleSection,\n",
            1,
        )
        text = text.replace(
            "                    clockSection,\n"
            "                    keyguardSliceViewSection,\n",
            "                    clockSection,\n"
            "                    keyguardClockStyleSection,\n"
            "                    keyguardSliceViewSection,\n",
            1,
        )

    if "it is KeyguardClockStyleSection" not in text:
        text = text.replace(
            "                    it is ClockSection ||\n"
            "                        it is SmartspaceSection ||\n",
            "                    it is ClockSection ||\n"
            "                        it is KeyguardClockStyleSection ||\n"
            "                        it is SmartspaceSection ||\n",
            1,
        )

    if MARKER not in text:
        text = text.replace(
            "class DefaultKeyguardBlueprint\n",
            f"// {MARKER}\nclass DefaultKeyguardBlueprint\n",
            1,
        )
    write(path, text)


def patch_split_shade_blueprint(source: Path) -> None:
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/blueprints/SplitShadeKeyguardBlueprint.kt"
    )
    text = read(path)
    if MARKER in text:
        print(f"[artistos-clock] skip {path.name} (already patched)")
        return

    if "KeyguardClockStyleSection" not in text:
        text = text.replace(
            "import com.android.systemui.keyguard.ui.view.layout.sections.ClockSection\n",
            "import com.android.systemui.keyguard.ui.view.layout.sections.ClockSection\n"
            "import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardClockStyleSection\n",
            1,
        )
        text = text.replace(
            "    clockSection: ClockSection,\n",
            "    clockSection: ClockSection,\n"
            "    keyguardClockStyleSection: KeyguardClockStyleSection,\n",
            1,
        )
        text = text.replace(
            "            clockSection,\n"
            "            keyguardSliceViewSection,\n",
            "            clockSection,\n"
            "            keyguardClockStyleSection,\n"
            "            keyguardSliceViewSection,\n",
            1,
        )

    if "it is KeyguardClockStyleSection" not in text:
        text = text.replace(
            "                it is ClockSection ||\n"
            "                    it is SmartspaceSection ||\n",
            "                it is ClockSection ||\n"
            "                    it is KeyguardClockStyleSection ||\n"
            "                    it is SmartspaceSection ||\n",
            1,
        )

    if MARKER not in text:
        text = text.replace(
            "class SplitShadeKeyguardBlueprint\n",
            f"// {MARKER}\nclass SplitShadeKeyguardBlueprint\n",
            1,
        )
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1])
    patch_clock_style(source)
    patch_keyguard_clock_style_section(source)
    patch_clock_section(source)
    patch_default_blueprint(source)
    patch_split_shade_blueprint(source)


if __name__ == "__main__":
    main()
