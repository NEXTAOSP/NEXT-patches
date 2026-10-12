#!/usr/bin/env python3
"""Strip system-installer intent actions from InstallerX-Revived.

PackageManagerService.getRequiredInstallerLPr() queries ACTION_INSTALL_PACKAGE
with MATCH_SYSTEM_ONLY. A preinstalled InstallerX that also handles that
action makes PMS throw "There must be exactly one installer" and Zygote dies
(Voltage init.svc_debug.no_fatal.zygote=true → stuck boot animation).

Keep VIEW/SEND so opening an APK from Files still offers InstallerX.
MARKER: AuroraOS: not system installer
"""
from __future__ import annotations

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

MARKER = "AuroraOS: not system installer"
ANDROID = "http://schemas.android.com/apk/res/android"
NAME = f"{{{ANDROID}}}name"

REMOVE_ACTIONS = {
    "android.intent.action.INSTALL_PACKAGE",
    "android.intent.action.UNINSTALL_PACKAGE",
    "android.intent.action.DELETE",
    "android.content.pm.action.CONFIRM_INSTALL",
    "android.content.pm.action.CONFIRM_PERMISSIONS",
    "android.content.pm.action.CONFIRM_PRE_APPROVAL",
}


def patch(manifest: Path) -> None:
    text = manifest.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[installerx] already patched {manifest}")
        return
    ET.register_namespace("android", ANDROID)
    ET.register_namespace("tools", "http://schemas.android.com/tools")
    tree = ET.parse(manifest)
    root = tree.getroot()
    removed = 0
    for filt in list(root.iter("intent-filter")):
        for action in list(filt.findall("action")):
            if action.get(NAME) in REMOVE_ACTIONS:
                filt.remove(action)
                removed += 1
        if filt.find("action") is None:
            parent = None
            for cand in root.iter():
                if filt in list(cand):
                    parent = cand
                    break
            if parent is not None:
                parent.remove(filt)
    if removed == 0:
        raise SystemExit(f"[installerx] no installer actions found in {manifest}")
    comment = ET.Comment(f" {MARKER}: stripped INSTALL/UNINSTALL/CONFIRM so PMS has one installer ")
    app = root.find("application")
    if app is not None:
        app.insert(0, comment)
    else:
        root.insert(0, comment)
    tree.write(manifest, encoding="utf-8", xml_declaration=True)
    print(f"[installerx] removed {removed} installer actions from {manifest}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_installerx_not_system_installer.py <AndroidManifest.xml>")
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
