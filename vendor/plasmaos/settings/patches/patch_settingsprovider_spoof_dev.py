#!/usr/bin/env python3
"""Spoof adb/dev Settings.Global reads for third-party app UIDs.

MARKER: PlasmaOS: spoof dev settings
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: spoof dev settings"

HELPER = r'''
    // ''' + MARKER + r'''
    private static boolean plasmaShouldSpoofDevSetting(String name) {
        if (name == null) {
            return false;
        }
        if (!"adb_enabled".equals(name)
                && !"adb_wifi_enabled".equals(name)
                && !"development_settings_enabled".equals(name)) {
            return false;
        }
        int appId = UserHandle.getAppId(Binder.getCallingUid());
        // System / shell / phone / root keep real values (USB auth dialog, adbd).
        return appId >= Process.FIRST_APPLICATION_UID;
    }

'''

HOOK_START = """    private static String getEffectiveValue(Setting setting,
            @Nullable ArrayMap<String, String> redactedSettingsMap) {
        if (setting == null || setting.isNull()) {
            return null;
        }
"""

HOOK_NEW = """    private static String getEffectiveValue(Setting setting,
            @Nullable ArrayMap<String, String> redactedSettingsMap) {
        if (setting == null || setting.isNull()) {
            return null;
        }
        // """ + MARKER + """
        if (plasmaShouldSpoofDevSetting(setting.getName())) {
            return "0";
        }
"""


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_settingsprovider_spoof_dev.py <SettingsProvider.java>")
    path = Path(sys.argv[1])
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[spoof-dev] already patched {path}")
        return
    if HOOK_START not in text:
        raise SystemExit(f"[spoof-dev] getEffectiveValue anchor missing: {path}")
    text = text.replace(HOOK_START, HOOK_NEW, 1)
    needle = "    private static String getEffectiveValue(Setting setting,"
    if HELPER.strip() not in text:
        text = text.replace(needle, HELPER + needle, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[spoof-dev] patched {path}")


if __name__ == "__main__":
    main()
