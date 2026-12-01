#!/usr/bin/env python3
"""Register AuroraKsuGrant fragments in SettingsGateway + system dashboard entry.

Adapted from the PenguinAOSP port of the same feature: uwuAOSP's Settings tree
has neither the old Voltage custom-fragment anchors nor a laboratory dashboard
entry, so the page is registered directly in ENTRY_FRAGMENTS and inserted into
system_dashboard_fragment.xml before reset_dashboard.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "// AuroraAOSP: ksu-grant gateway"
IMPORT_BLOCK = (
    f"{MARKER}\n"
    "import com.custom.settings.fragments.AuroraKsuGrantFragment;\n"
    "import com.custom.settings.fragments.AuroraKsuManagerPickerSettings;\n"
)
FRAGS = [
    "            AuroraKsuGrantFragment.class.getName(),\n",
    "            AuroraKsuManagerPickerSettings.class.getName(),\n",
]

DASH_MARKER = "<!-- AuroraAOSP: ksu-grant -->"
DASH_PREF = f"""
    {DASH_MARKER}
    <Preference
        android:key="aurora_ksu_grant_settings"
        android:title="@string/aurora_ksu_grant_page_title"
        android:summary="@string/aurora_ksu_grant_page_summary"
        android:icon="@drawable/ic_settings_development"
        android:fragment="com.custom.settings.fragments.AuroraKsuGrantFragment"
        android:order="90" />
"""


def patch_gateway(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    changed = False
    if MARKER not in text:
        pkg = "package com.android.settings.core.gateway;\n"
        if pkg not in text:
            raise SystemExit(f"[ksu-grant] package line missing in {path}")
        text = text.replace(pkg, pkg + "\n" + IMPORT_BLOCK + "\n", 1)
        changed = True
    for frag in FRAGS:
        if frag.strip() not in text:
            anchor = "    public static final String[] ENTRY_FRAGMENTS = {\n"
            if anchor not in text:
                raise SystemExit(f"[ksu-grant] ENTRY_FRAGMENTS anchor missing in {path}")
            text = text.replace(anchor, anchor + frag, 1)
            changed = True
    if changed:
        path.write_text(text, encoding="utf-8")
        print(f"[ksu-grant] gateway patched: {path}")
    else:
        print(f"[ksu-grant] gateway already patched: {path}")


def patch_dashboard(settings: Path) -> None:
    xml = settings / "res/xml/system_dashboard_fragment.xml"
    if not xml.is_file():
        print(f"[ksu-grant] WARN: missing {xml}", file=sys.stderr)
        return
    text = xml.read_text(encoding="utf-8")
    if DASH_MARKER in text:
        print(f"[ksu-grant] dashboard already has entry: {xml}")
        return
    needle = 'android:key="aurora_laboratory"'
    if needle in text:
        idx = text.find(needle)
        end = text.find("</Preference>", idx)
        if end < 0:
            raise SystemExit("[ksu-grant] laboratory Preference end missing")
        end = end + len("</Preference>")
        text = text[:end] + "\n" + DASH_PREF + text[end:]
    else:
        reset = 'android:key="reset_dashboard"'
        if reset not in text:
            raise SystemExit("[ksu-grant] no laboratory/reset anchor in system dashboard")
        pref_start = text.rfind("<Preference", 0, text.find(reset))
        text = text[:pref_start] + DASH_PREF + "\n" + text[pref_start:]
    xml.write_text(text, encoding="utf-8")
    print(f"[ksu-grant] dashboard entry: {xml}")


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit("usage: patch_settings_ksu_grant.py <SettingsRoot>")
    settings = Path(sys.argv[1])
    gateway = settings / "src/com/android/settings/core/gateway/SettingsGateway.java"
    if not gateway.exists():
        cands = list(settings.rglob("SettingsGateway.java"))
        if not cands:
            print("[ksu-grant] WARN: SettingsGateway.java missing", file=sys.stderr)
            return
        gateway = cands[0]
    patch_gateway(gateway)
    patch_dashboard(settings)


if __name__ == "__main__":
    main()
