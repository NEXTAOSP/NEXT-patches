#!/usr/bin/env python3
"""Insert Plasma about-phone cards into my_device_info.xml + MyDeviceInfoFragment."""
from __future__ import annotations

import sys
from pathlib import Path

SNIPPET = """
    <!-- AuroraOS: uwu-style about header -->
    <com.android.settingslib.widget.LayoutPreference
        android:key="aurora_about_sw_header"
        android:order="-999"
        android:layout="@layout/aurora_about_device_sw"
        android:selectable="false"/>

    <com.android.settingslib.widget.LayoutPreference
        android:key="aurora_about_hw_header"
        android:order="-998"
        android:layout="@layout/aurora_about_device_hw"
        android:selectable="false"/>
"""

IMPORT = "import com.android.settings.deviceinfo.aboutphone.PlasmaAboutDevicePreferenceController;\n"
ADD = "        controllers.add(new PlasmaAboutDevicePreferenceController(context));\n"


def patch_xml(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if 'android:key="aurora_about_sw_header"' in text:
        print(f"[about] xml already patched {path}")
        return
    anchor = '    <PreferenceCategory\n        android:key="basic_info_category"'
    if anchor not in text:
        print(f"[about] WARN: xml anchor missing {path}", file=sys.stderr)
        return
    text = text.replace(anchor, SNIPPET + "\n" + anchor, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[about] xml {path}")


def patch_java(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    changed = False
    if "PlasmaAboutDevicePreferenceController" not in text:
        if "import com.android.settings.deviceinfo.UptimePreferenceController;\n" in text:
            text = text.replace(
                "import com.android.settings.deviceinfo.UptimePreferenceController;\n",
                "import com.android.settings.deviceinfo.UptimePreferenceController;\n" + IMPORT,
                1,
            )
            changed = True
        if "controllers.add(new UptimePreferenceController(context, lifecycle));\n" in text:
            text = text.replace(
                "controllers.add(new UptimePreferenceController(context, lifecycle));\n",
                "controllers.add(new UptimePreferenceController(context, lifecycle));\n" + ADD,
                1,
            )
            changed = True
    if changed:
        path.write_text(text, encoding="utf-8")
        print(f"[about] fragment {path}")
    else:
        print(f"[about] fragment already patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_about_phone.py <packages/apps/Settings>")
    root = Path(sys.argv[1])
    patch_xml(root / "res/xml/my_device_info.xml")
    patch_java(root / "src/com/android/settings/deviceinfo/aboutphone/MyDeviceInfoFragment.java")
    screen = root / "src/com/android/settings/deviceinfo/aboutphone/MyDeviceInfoScreen.kt"
    if screen.is_file():
        st = screen.read_text(encoding="utf-8")
        old = "    override fun isFlagEnabled(context: Context) = Flags.catalystMyDeviceInfoPrefScreen()"
        new = (
            "    override fun isFlagEnabled(context: Context) = false "
            "// AuroraOS: keep XML about cards"
        )
        if old in st and "AuroraOS: keep XML about cards" not in st:
            screen.write_text(st.replace(old, new, 1), encoding="utf-8")
            print(f"[about] screen {screen}")
        else:
            print(f"[about] screen already patched {screen}")


if __name__ == "__main__":
    main()
