#!/usr/bin/env python3
"""Lunaris tree compat for qs tiles / SettingObserver vs older SettingsLib APIs."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: lunaris qs tiles compat"


def patch_setting_observer(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return False
    old = """        if (listening) {
            mObservedValue = getValueFromProvider();
            if (Flags.qsRegisterSettingObserverOnBgThread()) {
                mSettingsProxy.registerContentObserverAsync(
                        mSettingsProxy.getUriFor(mSettingName), false, this,
                        () -> mObservedValue = getValueFromProvider());
            } else {
                mSettingsProxy.registerContentObserverSync(
                        mSettingsProxy.getUriFor(mSettingName), false, this);
            }
        } else {
            if (Flags.qsRegisterSettingObserverOnBgThread()) {
                mSettingsProxy.unregisterContentObserverAsync(this);
            } else {
                mSettingsProxy.unregisterContentObserverSync(this);
            }
            mObservedValue = mDefaultValue;
        }"""
    new = f"""        // {MARKER}
        if (listening) {{
            mObservedValue = getValueFromProvider();
            mSettingsProxy.registerContentObserverSync(
                    mSettingsProxy.getUriFor(mSettingName), false, this);
        }} else {{
            mSettingsProxy.unregisterContentObserverSync(this);
            mObservedValue = mDefaultValue;
        }}"""
    if old not in text:
        return False
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    return True


def patch_internet_tile(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return False
    original = text
    text = text.replace(
        "            if (!indicators.isDefault) {\n                return;\n            }\n",
        f"            // {MARKER}: no isDefault on this SettingsLib\n",
        1,
    )
    text = text.replace(
        "WifiIcons.QS_WIFI_DISABLED",
        "WifiIcons.QS_WIFI_NO_NETWORK",
    )
    if text == original:
        return False
    path.write_text(text, encoding="utf-8")
    return True


def patch_dnd_tile(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return False
    old = """        // AuroraOS: lunaris qs tiles compat
        state.secondaryLabel = TextUtils.emptyIfNull(
                ZenModeConfig.getDescription(mContext, zen != Global.ZEN_MODE_OFF, mController.getConfig()));"""
    new = f"""        // {MARKER}
        state.secondaryLabel = "";"""
    if old not in text:
        return False
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    return True


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SystemUI-src>")
    root = Path(sys.argv[1])
    changed = 0
    for rel, fn in (
        ("src/com/android/systemui/qs/SettingObserver.java", patch_setting_observer),
        ("src/com/android/systemui/qs/tiles/InternetTile.java", patch_internet_tile),
        ("src/com/android/systemui/qs/tiles/DndTile.java", patch_dnd_tile),
    ):
        path = root / rel
        if path.is_file() and fn(path):
            changed += 1
            print(f"[artistos-qs-tiles] patched {rel}")
    print(f"[artistos-qs-tiles] {changed} file(s) updated")


if __name__ == "__main__":
    main()
