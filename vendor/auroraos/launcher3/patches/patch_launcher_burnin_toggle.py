#!/usr/bin/env python3
"""Surface nav-handle burn-in toggle on launcher home settings; default OFF.

Voltage Launcher3 already ships burn-in prefs + StashedHandleViewController logic.
Rising/Axion trees lack that implementation — skip cleanly (do not invent half UI).
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: nav handle burn-in toggle default off"


def patch_prefs_kt(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[burnin] already patched {path.name}")
        return True
    old = '@JvmField val NAVBAR_BURN_IN_PROTECTION = backedUpItem("pref_navbar_burn_in_protection", true)'
    new = (
        f"// {MARKER}\n"
        '        @JvmField val NAVBAR_BURN_IN_PROTECTION = backedUpItem("pref_navbar_burn_in_protection", false)'
    )
    if old not in text:
        if "NAVBAR_BURN_IN_PROTECTION" not in text:
            print(f"[burnin] skip {path.name}: no Voltage burn-in prefs (Rising/Axion tree)")
            return False
        raise SystemExit(f"{path}: NAVBAR_BURN_IN_PROTECTION present but default-true anchor missing")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[burnin] patched {path.name}")
    return True


def patch_misc_xml(path: Path) -> None:
    if not path.is_file():
        print(f"[burnin] skip missing {path.name}")
        return
    text = path.read_text(encoding="utf-8")
    if "pref_navbar_burn_in_protection" not in text:
        print(f"[burnin] skip {path.name}: no burn-in switch")
        return
    old = """        android:key="pref_navbar_burn_in_protection"
        android:title="@string/navbar_burn_in_protection_title"
        android:summary="@string/navbar_burn_in_protection_summary"
        android:defaultValue="true"
"""
    new = """        android:key="pref_navbar_burn_in_protection"
        android:title="@string/navbar_burn_in_protection_title"
        android:summary="@string/navbar_burn_in_protection_summary"
        android:defaultValue="false"
"""
    if 'android:defaultValue="false"' in text.split("pref_navbar_burn_in_protection", 1)[-1][:400]:
        print(f"[burnin] misc xml already default false")
        return
    if old not in text:
        raise SystemExit(f"{path}: burn-in switch default anchor not found")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[burnin] patched {path.name} default off")


def patch_homescreen_xml(path: Path) -> None:
    if not path.is_file():
        print(f"[burnin] skip missing {path.name}")
        return
    text = path.read_text(encoding="utf-8")
    if "pref_navbar_burn_in_protection" in text:
        print(f"[burnin] homescreen xml already has burn-in switch")
        return
    # Only inject UI if Voltage already had burn-in prefs in LauncherPrefs
    # (homescreen injection was for Voltage trees that had misc but not home).
    print(f"[burnin] skip {path.name}: no existing burn-in (need full Rising port)")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <Launcher3 root>")
    root = Path(sys.argv[1])
    prefs = root / "src/com/android/launcher3/LauncherPrefs.kt"
    if not prefs.is_file():
        print("[burnin] skip: LauncherPrefs.kt missing")
        return
    if not patch_prefs_kt(prefs):
        return
    patch_misc_xml(root / "res/xml/launcher_misc_preferences.xml")
    patch_homescreen_xml(root / "res/xml/launcher_home_screen_preferences.xml")


if __name__ == "__main__":
    main()
