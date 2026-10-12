#!/usr/bin/env python3
"""Allow screenshots when Avium FeatureSettings force-screenshot toggle is on."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: AviumForceScreenshot"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-force-screenshot] patched {path}")


def ensure_system_properties_import(text: str) -> str:
    if "import android.os.SystemProperties;" in text:
        return text
    anchor = "import android.os.SystemClock;\n"
    if anchor not in text:
        raise SystemExit("WindowState.java: SystemClock import anchor missing")
    return text.replace(
        anchor,
        anchor + "import android.os.SystemProperties;\n",
        1,
    )


def patch_window_state(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/WindowState.java"
    text = read(path)
    changed = False

    new_text = ensure_system_properties_import(text)
    if new_text != text:
        text = new_text
        changed = True
        print(f"[artistos-force-screenshot] added SystemProperties import in {path}")

    if MARKER in text:
        if changed:
            write(path, text)
        else:
            print("[artistos-force-screenshot] skip WindowState (already patched)")
        return

    anchor = (
        "        if ((mAttrs.flags & WindowManager.LayoutParams.FLAG_SECURE) != 0) {\n"
        "            return true;\n"
        "        }\n"
    )
    block = (
        "        if ((mAttrs.flags & WindowManager.LayoutParams.FLAG_SECURE) != 0) {\n"
        f"            // {MARKER}\n"
        '            if (SystemProperties.getBoolean("persist.avium.forcescreenshot", false)) {\n'
        "                return false;\n"
        "            }\n"
        "            return true;\n"
        "        }\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: FLAG_SECURE anchor missing")
    write(path, text.replace(anchor, block, 1))


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")
    patch_window_state(source)
    print("[artistos-force-screenshot] done")


if __name__ == "__main__":
    main()
