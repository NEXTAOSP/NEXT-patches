#!/usr/bin/env python3
"""Integrate AuroraOS ROM hide exclude (Settings.Secure + bionic runtime list)."""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SOURCE = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "source"
FB = SOURCE / "frameworks/base"
VENDOR = ROOT / "vendor/auroraos"
UTIL_SRC = (
    VENDOR
    / "frameworks/base/core/java/com/android/internal/util/auroraos/RomHideExcludeUtils.java"
)
SNIPPET = VENDOR / "frameworks/base/patches/settings_rom_hide_constants.snippet"
BIONIC_SRC = VENDOR / "bionic/custom_rom_hide.cpp"
EXCLUDE_LIST = VENDOR / "bionic/rom_hide_exclude.list"


def patch_file(path: Path, marker: str, insert: str, anchor: str) -> None:
    text = path.read_text(encoding="utf-8")
    if marker in text:
        print(f"[romhide] {path.name}: {marker} already present")
        return
    idx = text.find(anchor)
    if idx == -1:
        print(f"[romhide] 跳过: {path}: anchor not found: {anchor!r}"); return
    text = text[:idx] + insert + text[idx:]
    path.write_text(text, encoding="utf-8")
    print(f"[romhide] patched {path.name} ({marker})")


def patch_settings_secure() -> None:
    path = FB / "core/java/android/provider/Settings.java"
    snippet = SNIPPET.read_text(encoding="utf-8")
    text = path.read_text(encoding="utf-8")
    marker = "ROM_HIDE_EXCLUDE_APPLIST"
    if marker in text:
        print(f"[romhide] Settings.java: {marker} already present")
        return
    anchor = '        public static final String APP_JUMP_PROMPT_ENABLED = "app_jump_prompt_enabled";\n\n'
    if anchor not in text:
        sys.exit("Settings.java: APP_JUMP_PROMPT anchor not found")
    text = text.replace(anchor, anchor + snippet, 1)
    path.write_text(text, encoding="utf-8")
    print("[romhide] patched Settings.java (ROM_HIDE_EXCLUDE_APPLIST)")


def patch_validators() -> None:
    path = (
        FB
        / "packages/SettingsProvider/src/android/provider/settings/validators/SecureSettingsValidators.java"
    )
    insert = (
        "        VALIDATORS.put(Secure.ROM_HIDE_EXCLUDE_APPLIST, ANY_STRING_VALIDATOR);\n"
    )
    text = path.read_text(encoding="utf-8")
    if "ROM_HIDE_EXCLUDE_APPLIST" in text:
        print("[romhide] SecureSettingsValidators: ROM_HIDE_EXCLUDE_APPLIST already present")
        return
    anchors = (
        "        VALIDATORS.put(Secure.DOZE_PICK_UP_GESTURE_VIBRATE, BOOLEAN_VALIDATOR);\n",
        "        VALIDATORS.put(Secure.HIDE_APPLIST, ANY_STRING_VALIDATOR);\n",
        "        VALIDATORS.put(Secure.DOZE_PICK_UP_GESTURE_AMBIENT, BOOLEAN_VALIDATOR);\n",
    )
    for anchor in anchors:
        if anchor in text:
            # Prefer inserting APP_JUMP companion when present
            if "APP_JUMP_PROMPT_ENABLED" in text and "ROM_HIDE" not in text:
                pass
            text = text.replace(anchor, anchor + insert, 1)
            path.write_text(text, encoding="utf-8")
            print(f"[romhide] patched SecureSettingsValidators (after {anchor.strip()[:40]}…)")
            return
    sys.exit("SecureSettingsValidators: no insert anchor found for ROM_HIDE_EXCLUDE_APPLIST")


def copy_utils() -> None:
    dst_dir = FB / "core/java/com/android/internal/util/auroraos"
    dst_dir.mkdir(parents=True, exist_ok=True)
    dst = dst_dir / "RomHideExcludeUtils.java"
    src_text = UTIL_SRC.read_text(encoding="utf-8")
    if dst.is_file() and dst.read_text(encoding="utf-8") == src_text:
        print("[romhide] RomHideExcludeUtils.java already up to date")
        return
    dst.write_text(src_text, encoding="utf-8")
    print("[romhide] -> RomHideExcludeUtils.java")


def copy_bionic() -> None:
    dst = SOURCE / "bionic/libc/bionic/custom_rom_hide.cpp"
    if not BIONIC_SRC.is_file():
        print("[romhide] WARN: vendor bionic/custom_rom_hide.cpp missing, skip")
        return
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_text(BIONIC_SRC.read_text(encoding="utf-8"), encoding="utf-8")
    print("[romhide] -> bionic/libc/bionic/custom_rom_hide.cpp")

    if not EXCLUDE_LIST.is_file():
        print("[romhide] WARN: vendor bionic/rom_hide_exclude.list missing, skip")
        return
    vendor_dst = SOURCE / "vendor/auroraos/bionic/rom_hide_exclude.list"
    vendor_dst.parent.mkdir(parents=True, exist_ok=True)
    vendor_dst.write_text(EXCLUDE_LIST.read_text(encoding="utf-8"), encoding="utf-8")
    print("[romhide] -> vendor/auroraos/bionic/rom_hide_exclude.list")


def patch_settings_provider() -> None:
    path = FB / "packages/SettingsProvider/src/com/android/providers/settings/SettingsProvider.java"
    text = path.read_text(encoding="utf-8")
    if "RomHideExcludeUtils.onSecureSettingChanged" in text:
        print("[romhide] SettingsProvider: sync hook already present")
        return
    import_line = "import com.android.internal.util.auroraos.RomHideExcludeUtils;\n"
    if import_line not in text:
        anchor = "import com.android.internal.content.PackageMonitor;\n"
        if anchor not in text:
            sys.exit("SettingsProvider.java: import anchor not found")
        text = text.replace(anchor, anchor + import_line, 1)
    hook = """
                RomHideExcludeUtils.onSecureSettingChanged(
                        getContext().getContentResolver(), name);
"""
    anchor = "                notifyForSettingsChange(key, name);\n\n                // If this is an aconfig flag"
    if anchor not in text:
        anchor = "                notifyForSettingsChange(key, name);\n"
        if anchor not in text:
            sys.exit("SettingsProvider.java: insert notify anchor not found")
        text = text.replace(anchor, anchor + hook, 1)
    else:
        text = text.replace(anchor, "                notifyForSettingsChange(key, name);" + hook
                           + "\n                // If this is an aconfig flag", 1)
    update_anchor = """            if (forceNotify || success) {
                notifyForSettingsChange(key, name);
            }
            if (success) {
                logSettingChanged(userId, name, type, CHANGE_TYPE_UPDATE);
"""
    update_hook = """            if (forceNotify || success) {
                notifyForSettingsChange(key, name);
                RomHideExcludeUtils.onSecureSettingChanged(
                        getContext().getContentResolver(), name);
            }
            if (success) {
                logSettingChanged(userId, name, type, CHANGE_TYPE_UPDATE);
"""
    if update_anchor not in text:
        sys.exit("SettingsProvider.java: update notify anchor not found")
    text = text.replace(update_anchor, update_hook, 1)
    path.write_text(text, encoding="utf-8")
    print("[romhide] patched SettingsProvider.java")


def main() -> None:
    if not FB.is_dir():
        sys.exit(f"frameworks/base not found: {FB}")
    copy_utils()
    patch_settings_secure()
    patch_validators()
    patch_settings_provider()
    copy_bionic()
    print("[romhide] integrate complete")


if __name__ == "__main__":
    main()
