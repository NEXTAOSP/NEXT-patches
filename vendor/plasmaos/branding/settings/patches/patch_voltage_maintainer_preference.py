#!/usr/bin/env python3
"""PlasmaOS: About Build status reads ro.plasma.build.status (e.g. 社区版)."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "// PlasmaOS: plasma build status"
PROP = "PLASMA_BUILD_STATUS_PROPERTY"
PROP_CONST = "const val PLASMA_BUILD_STATUS_PROPERTY: String = \"ro.plasma.build.status\""


def patch(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text and PROP in text:
        print(f"[plasma-brand] already patched {path}")
        return False

    if "class VoltageMaintainerPreference" not in text:
        print(f"[plasma-brand] skip {path}: VoltageMaintainerPreference missing")
        return False

    if PROP_CONST not in text:
        text = text.replace(
            "        const val BUILD_STATUS_PROPERTY: String = \"ro.voltage.build.status\"",
            "        const val BUILD_STATUS_PROPERTY: String = \"ro.voltage.build.status\"\n"
            f"        {PROP_CONST}",
        )

    old_get = """    private fun getBuildStatus(context: Context): String {
        val buildStatus = SystemProperties.get(BUILD_STATUS_PROPERTY, "")
        if (buildStatus.equals("OFFICIAL", ignoreCase = true) ||
            buildStatus.equals("UNOFFICIAL", ignoreCase = true)) {
            return buildStatus
        }
        return context.getString(R.string.unknown)
    }"""

    new_get = f"""    private fun getBuildStatus(context: Context): String {{
        {MARKER}
        val plasmaStatus = SystemProperties.get(PLASMA_BUILD_STATUS_PROPERTY, "")
        if (!plasmaStatus.isNullOrEmpty()) {{
            return plasmaStatus
        }}
        val buildStatus = SystemProperties.get(BUILD_STATUS_PROPERTY, "")
        if (buildStatus.equals("OFFICIAL", ignoreCase = true) ||
            buildStatus.equals("UNOFFICIAL", ignoreCase = true)) {{
            return buildStatus
        }}
        return context.getString(R.string.unknown)
    }}"""

    if old_get not in text:
        print(f"[plasma-brand] ERROR: getBuildStatus anchor missing in {path}")
        return False

    text = text.replace(old_get, new_get)
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-brand] patched {path}")
    return True


def main() -> None:
    if len(sys.argv) < 2:
        print("usage: patch_voltage_maintainer_preference.py <Settings tree or VoltageMaintainerPreference.kt>")
        sys.exit(1)
    root = Path(sys.argv[1])
    target = root
    if root.is_dir():
        target = root / "src/com/android/settings/deviceinfo/voltage/VoltageMaintainerPreference.kt"
    if not target.is_file():
        print(f"[plasma-brand] missing {target}")
        sys.exit(1)
    patch(target)


if __name__ == "__main__":
    main()
