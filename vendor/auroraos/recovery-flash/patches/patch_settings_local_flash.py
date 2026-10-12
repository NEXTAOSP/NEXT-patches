#!/usr/bin/env python3
"""Register PlasmaLocalFlashFragment in Settings gateway + dashboards."""
from __future__ import annotations

import re
import sys
from pathlib import Path

IMPORT = "import com.custom.settings.fragments.PlasmaLocalFlashFragment;\n"
FRAG = "            PlasmaLocalFlashFragment.class.getName(),\n"
DASH_PREF = '''        <Preference
            android:key="aurora_local_flash_settings"
            android:title="@string/aurora_local_flash_title"
            android:summary="@string/aurora_local_flash_summary"
            android:icon="@drawable/ic_system_update"
            android:fragment="com.custom.settings.fragments.PlasmaLocalFlashFragment"/>

'''
PLUS_PREF = '''    <Preference
        android:key="aurora_local_flash_settings"
        android:title="@string/aurora_local_flash_title"
        android:summary="@string/aurora_local_flash_summary"
        android:fragment="com.custom.settings.fragments.PlasmaLocalFlashFragment" />

'''


def patch_gateway(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "PlasmaLocalFlashFragment" in text:
        print("[local-flash] gateway already patched")
        return
    if "import com.custom.settings.fragments.PlasmaInstallDebugFragment;" in text:
        text = text.replace(
            "import com.custom.settings.fragments.PlasmaInstallDebugFragment;\n",
            "import com.custom.settings.fragments.PlasmaInstallDebugFragment;\n" + IMPORT,
            1,
        )
    elif "import com.custom.settings.fragments.AuroraOsFeaturesFragment;" in text:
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
    if "PlasmaInstallDebugFragment.class.getName()," in text:
        text = text.replace(
            "            PlasmaInstallDebugFragment.class.getName(),\n",
            "            PlasmaInstallDebugFragment.class.getName(),\n" + FRAG,
            1,
        )
    elif "AuroraOsFeaturesFragment.class.getName()," in text:
        text = text.replace(
            "            AuroraOsFeaturesFragment.class.getName(),\n",
            "            AuroraOsFeaturesFragment.class.getName(),\n" + FRAG,
            1,
        )
    else:
        raise SystemExit(f"[local-flash] gateway fragment list anchor missing: {path}")
    path.write_text(text, encoding="utf-8")
    print(f"[local-flash] gateway {path}")


def patch_system_dashboard(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "aurora_local_flash_settings" in text:
        print("[local-flash] system dashboard already patched")
        return
    m = re.search(r"<Preference\s*\n\s*android:key=\"reset_dashboard\"", text)
    if not m:
        raise SystemExit(f"[local-flash] dashboard anchor missing: {path}")
    text = text[: m.start()] + DASH_PREF + text[m.start() :]
    path.write_text(text, encoding="utf-8")
    print(f"[local-flash] dashboard {path}")


def patch_plus_dashboard(path: Path) -> None:
    if not path.is_file():
        print(f"[local-flash] skip missing plus dashboard {path}")
        return
    text = path.read_text(encoding="utf-8")
    if "aurora_local_flash_settings" in text:
        print("[local-flash] plus dashboard already patched")
        return
    needle = 'android:key="aurora_system_soft_reset"'
    idx = text.find(needle)
    if idx < 0:
        text = text.replace("</PreferenceScreen>", PLUS_PREF + "</PreferenceScreen>")
        path.write_text(text, encoding="utf-8")
        print(f"[local-flash] plus dashboard appended {path}")
        return
    # Insert a new Preference after the soft-reset Preference block.
    close = text.find("/>", idx)
    if close < 0:
        raise SystemExit(f"[local-flash] plus dashboard soft-reset not self-closing: {path}")
    insert_at = close + 2
    text = text[:insert_at] + "\n\n" + PLUS_PREF.rstrip() + text[insert_at:]
    path.write_text(text, encoding="utf-8")
    print(f"[local-flash] plus dashboard {path}")


def merge_strings(dst: Path, src: Path) -> None:
    if not src.is_file():
        return
    chunk = src.read_text(encoding="utf-8")
    m = re.search(
        r"<!-- AuroraOS local flash BEGIN -->.*?<!-- AuroraOS local flash END -->",
        chunk,
        re.S,
    )
    if not m:
        raise SystemExit(f"missing local flash string markers in {src}")
    block = m.group(0)
    if not dst.exists():
        dst.parent.mkdir(parents=True, exist_ok=True)
        dst.write_text(
            '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
            + block
            + "\n</resources>\n",
            encoding="utf-8",
        )
        print(f"[local-flash] wrote {dst}")
        return
    text = dst.read_text(encoding="utf-8")
    if "aurora_local_flash_title" in text:
        text = re.sub(
            r"<!-- AuroraOS local flash BEGIN -->.*?<!-- AuroraOS local flash END -->",
            block,
            text,
            flags=re.S,
        )
    else:
        text = text.replace("</resources>", block + "\n</resources>")
    dst.write_text(text, encoding="utf-8")
    print(f"[local-flash] strings {dst}")


def main() -> None:
    settings = Path(sys.argv[1])
    vendor = Path(sys.argv[2])
    patch_gateway(settings / "src/com/android/settings/core/gateway/SettingsGateway.java")
    patch_system_dashboard(settings / "res/xml/system_dashboard_fragment.xml")
    patch_plus_dashboard(settings / "Personalizations/res/xml/aurora_features_dashboard.xml")
    merge_strings(
        settings / "res/values/aurora_local_flash_strings.xml",
        vendor / "settings/res/values/aurora_local_flash_strings.xml",
    )
    merge_strings(
        settings / "res/values-zh-rCN/aurora_local_flash_strings.xml",
        vendor / "settings/res/values-zh-rCN/aurora_local_flash_strings.xml",
    )
    merge_strings(
        settings / "Personalizations/res/values/aurora_strings.xml",
        vendor / "settings/res/values/aurora_local_flash_strings.xml",
    )
    merge_strings(
        settings / "Personalizations/res/values-zh-rCN/aurora_strings.xml",
        vendor / "settings/res/values-zh-rCN/aurora_local_flash_strings.xml",
    )


if __name__ == "__main__":
    main()
