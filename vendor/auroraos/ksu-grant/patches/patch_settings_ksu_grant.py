#!/usr/bin/env python3
"""Register AuroraKsuGrantFragment + Manager picker in SettingsGateway."""
from __future__ import annotations

import sys
from pathlib import Path

IMPORTS = [
    "import com.custom.settings.fragments.AuroraKsuGrantFragment;\n",
    "import com.custom.settings.fragments.AuroraKsuManagerPickerSettings;\n",
]
FRAGS = [
    "            AuroraKsuGrantFragment.class.getName(),\n",
    "            AuroraKsuManagerPickerSettings.class.getName(),\n",
]


def patch_gateway(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    changed = False
    for imp in IMPORTS:
        if imp.strip() not in text:
            # Prefer insert after PlasmaInstallDebugFragment import if present
            anchor = "import com.custom.settings.fragments.PlasmaInstallDebugFragment;\n"
            if anchor in text:
                text = text.replace(anchor, anchor + imp, 1)
            else:
                text = text.replace(
                    "package com.android.settings.core.gateway;\n",
                    "package com.android.settings.core.gateway;\n\n" + imp,
                    1,
                )
            changed = True
    for frag in FRAGS:
        if frag.strip() not in text:
            for after in (
                "            AuroraPrivexecAppPickerSettings.class.getName(),\n",
                "            PlasmaInstallDebugFragment.class.getName(),\n",
                "            AuroraOsFeaturesFragment.class.getName(),\n",
            ):
                if after in text:
                    text = text.replace(after, after + frag, 1)
                    changed = True
                    break
    if changed:
        path.write_text(text, encoding="utf-8")
        print(f"[ksu-grant] gateway {path}")
    else:
        print("[ksu-grant] gateway already has fragments")


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit("usage: patch_settings_ksu_grant.py <SettingsRoot>")
    settings = Path(sys.argv[1])
    gateway = settings / "src/com/android/settings/core/gateway/SettingsGateway.java"
    if not gateway.exists():
        # Voltage / Lineage layout variants
        cands = list(settings.rglob("SettingsGateway.java"))
        if not cands:
            print("[ksu-grant] WARN: SettingsGateway.java missing", file=sys.stderr)
            return
        gateway = cands[0]
    patch_gateway(gateway)


if __name__ == "__main__":
    main()
