#!/usr/bin/env python3
"""Surface nav-handle burn-in toggle on launcher home settings; default OFF."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: nav handle burn-in toggle default off"


def patch_prefs_kt(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[burnin] already patched {path.name}")
        return
    old = '@JvmField val NAVBAR_BURN_IN_PROTECTION = backedUpItem("pref_navbar_burn_in_protection", true)'
    new = (
        f"// {MARKER}\n"
        '        @JvmField val NAVBAR_BURN_IN_PROTECTION = backedUpItem("pref_navbar_burn_in_protection", false)'
    )
    if old not in text:
        raise SystemExit(f"{path}: NAVBAR_BURN_IN_PROTECTION anchor not found")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[burnin] patched {path.name}")


def patch_misc_xml(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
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
    if "pref_navbar_burn_in_protection" in text and 'android:defaultValue="false"' in text.split(
        "pref_navbar_burn_in_protection", 1
    )[-1][:400]:
        print(f"[burnin] misc xml already default false")
        return
    if old not in text:
        raise SystemExit(f"{path}: burn-in switch default anchor not found")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[burnin] patched {path.name} default off")


def patch_homescreen_xml(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "pref_navbar_burn_in_protection" in text:
        print(f"[burnin] homescreen xml already has burn-in switch")
        return
    anchor = """        <SwitchPreferenceCompat
            android:key="pref_show_top_shadow"
            android:title="@string/show_top_shadow"
            android:defaultValue="true"
            android:persistent="true"
            launcher:iconSpaceReserved="false" />
"""
    insert = anchor + """
        <SwitchPreferenceCompat
            android:key="pref_navbar_burn_in_protection"
            android:title="@string/navbar_burn_in_protection_title"
            android:summary="@string/navbar_burn_in_protection_summary"
            android:defaultValue="false"
            android:persistent="true"
            launcher:iconSpaceReserved="false" />

        <com.android.launcher3.settings.preferences.CustomSeekBarPreference
            android:key="pref_navbar_burn_in_interval"
            android:title="@string/navbar_burn_in_interval_title"
            android:persistent="true"
            android:max="300"
            android:defaultValue="60"
            android:dependency="pref_navbar_burn_in_protection"
            settings:min="15"
            settings:units="s"
            launcher:iconSpaceReserved="false" />
"""
    if anchor not in text:
        raise SystemExit(f"{path}: homescreen interface anchor not found")
    path.write_text(text.replace(anchor, insert, 1), encoding="utf-8")
    print(f"[burnin] patched {path.name} (home settings switch)")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <Launcher3 root>")
    root = Path(sys.argv[1])
    patch_prefs_kt(root / "src/com/android/launcher3/LauncherPrefs.kt")
    patch_misc_xml(root / "res/xml/launcher_misc_preferences.xml")
    patch_homescreen_xml(root / "res/xml/launcher_home_screen_preferences.xml")


if __name__ == "__main__":
    main()
