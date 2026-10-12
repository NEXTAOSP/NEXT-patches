#!/usr/bin/env python3
"""Register PlasmaInstallDebugFragment in SettingsGateway + system dashboard."""
from __future__ import annotations

import re
import sys
from pathlib import Path

IMPORT = "import com.custom.settings.fragments.PlasmaInstallDebugFragment;\n"
PICKER_IMPORT = "import com.custom.settings.fragments.AuroraPrivexecAppPickerSettings;\n"
FRAG = "            PlasmaInstallDebugFragment.class.getName(),\n"
PICKER_FRAG = "            AuroraPrivexecAppPickerSettings.class.getName(),\n"
DASH_PREF = '''        <Preference
            android:key="aurora_install_debug_settings"
            android:title="@string/aurora_install_debug_title"
            android:summary="@string/aurora_install_debug_summary"
            android:icon="@drawable/ic_settings_development"
            android:fragment="com.custom.settings.fragments.PlasmaInstallDebugFragment"/>

'''


def patch_gateway(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    changed = False
    if "PlasmaInstallDebugFragment" not in text:
        if "import com.custom.settings.fragments.AuroraOsFeaturesFragment;" in text:
            text = text.replace(
                "import com.custom.settings.fragments.AuroraOsFeaturesFragment;\n",
                "import com.custom.settings.fragments.AuroraOsFeaturesFragment;\n" + IMPORT,
                1,
            )
        else:
            text = text.replace(
                "package com.android.settings.core.gateway;\n",
                "package com.android.settings.core.gateway;\n\n" + IMPORT,
                1,
            )
        text = text.replace(
            "            AuroraOsFeaturesFragment.class.getName(),\n",
            "            AuroraOsFeaturesFragment.class.getName(),\n" + FRAG,
            1,
        )
        changed = True
    if "AuroraPrivexecAppPickerSettings" not in text:
        if IMPORT in text:
            text = text.replace(IMPORT, IMPORT + PICKER_IMPORT, 1)
        else:
            text = text.replace(
                "package com.android.settings.core.gateway;\n",
                "package com.android.settings.core.gateway;\n\n" + PICKER_IMPORT,
                1,
            )
        if FRAG in text:
            text = text.replace(FRAG, FRAG + PICKER_FRAG, 1)
        else:
            text = text.replace(
                "            AuroraOsFeaturesFragment.class.getName(),\n",
                "            AuroraOsFeaturesFragment.class.getName(),\n" + PICKER_FRAG,
                1,
            )
        changed = True
    if changed:
        path.write_text(text, encoding="utf-8")
        print(f"[privexec] gateway {path}")
    else:
        print("[privexec] gateway already has fragment")


def patch_dashboard(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "aurora_install_debug_settings" in text:
        print(f"[privexec] dashboard already patched")
        return
    m = re.search(
        r"<Preference\s*\n\s*android:key=\"reset_dashboard\"",
        text,
    )
    if not m:
        raise SystemExit(f"[privexec] dashboard anchor missing: {path}")
    text = text[: m.start()] + DASH_PREF + text[m.start() :]
    path.write_text(text, encoding="utf-8")
    print(f"[privexec] dashboard {path}")


def merge_strings(dst: Path, src: Path) -> None:
    if not dst.exists():
        dst.parent.mkdir(parents=True, exist_ok=True)
        dst.write_text(src.read_text(encoding="utf-8"), encoding="utf-8")
        print(f"[privexec] wrote {dst}")
        return
    chunk = src.read_text(encoding="utf-8")
    m = re.search(r"<!-- AuroraOS privexec BEGIN -->.*?<!-- AuroraOS privexec END -->", chunk, re.S)
    if not m:
        raise SystemExit(f"missing privexec string markers in {src}")
    block = m.group(0)
    text = dst.read_text(encoding="utf-8")
    if "aurora_install_debug_title" in text:
        text = re.sub(
            r"<!-- AuroraOS privexec BEGIN -->.*?<!-- AuroraOS privexec END -->",
            block,
            text,
            flags=re.S,
        )
    else:
        text = text.replace("</resources>", block + "\n</resources>")
    dst.write_text(text, encoding="utf-8")
    print(f"[privexec] strings {dst}")


def main() -> None:
    settings = Path(sys.argv[1])
    vendor = Path(sys.argv[2])
    patch_gateway(settings / "src/com/android/settings/core/gateway/SettingsGateway.java")
    patch_dashboard(settings / "res/xml/system_dashboard_fragment.xml")
    merge_strings(
        settings / "Personalizations/res/values/aurora_strings.xml",
        vendor / "settings/res/values/aurora_install_debug_strings.xml",
    )
    zh = settings / "Personalizations/res/values-zh-rCN/aurora_strings.xml"
    merge_strings(zh, vendor / "settings/res/values-zh-rCN/aurora_install_debug_strings.xml")


if __name__ == "__main__":
    main()
