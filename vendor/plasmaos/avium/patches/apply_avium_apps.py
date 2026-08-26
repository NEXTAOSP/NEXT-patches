#!/usr/bin/env python3
"""Patch synced AviumUI apps for PlasmaAOSP integration."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: AviumUI apps"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-avium-apps] patched {path}")


def patch_feature_settings(source: Path) -> None:
    path = (
        source
        / "packages/apps/FeatureSettings/src/main/java/org/exthm/featuresettings/ui/settings/SettingsViewModel.kt"
    )
    if not path.is_file():
        print(f"[artistos-avium-apps] skip FeatureSettings (not synced)")
        return
    text = read(path)
    if MARKER in text:
        print("[artistos-avium-apps] skip FeatureSettings (already patched)")
        return

    old_dim = """    fun onLockscreenDimChanged(enabled: Boolean) {
        _lockscreenDimEnabled.value = enabled
        viewModelScope.launch {
            SystemPropertiesHelper.set(LOCKSCREEN_DIM_KEY, enabled.toString())
        }
    }"""
    new_dim = f"""    fun onLockscreenDimChanged(enabled: Boolean) {{
        _lockscreenDimEnabled.value = enabled
        viewModelScope.launch {{
            SystemPropertiesHelper.set(LOCKSCREEN_DIM_KEY, enabled.toString())
            sendCustomLockscreenBroadcast() // {MARKER}
        }}
    }}"""
    old_music = """    fun onMusicLockscreenChanged(enabled: Boolean) {
        _musicLockscreenEnabled.value = enabled
        viewModelScope.launch {
            val targetValue = if (enabled) ENABLED_VALUE else DISABLED_VALUE
            SystemPropertiesHelper.set(MUSIC_LOCKSCREEN_KEY, targetValue)
        }
    }"""
    new_music = f"""    fun onMusicLockscreenChanged(enabled: Boolean) {{
        _musicLockscreenEnabled.value = enabled
        viewModelScope.launch {{
            val targetValue = if (enabled) ENABLED_VALUE else DISABLED_VALUE
            SystemPropertiesHelper.set(MUSIC_LOCKSCREEN_KEY, targetValue)
            sendCustomLockscreenBroadcast() // {MARKER}
        }}
    }}"""
    changed = False
    if old_dim in text:
        text = text.replace(old_dim, new_dim, 1)
        changed = True
    elif f"sendCustomLockscreenBroadcast() // {MARKER}" not in text:
        print("[artistos-avium-apps] onLockscreenDimChanged already patched or anchor changed")

    if old_music in text:
        text = text.replace(old_music, new_music, 1)
        changed = True

    old_launch = """            intent.setClassName("org.avium.aviumdepthwallpaper", "org.avium.aviumdepthwallpaper.MainActivity")"""
    new_launch = f"""            intent.setClassName("org.avium.depthwallpaperhelper", "org.avium.depthwallpaperhelper.MainActivity") // {MARKER}"""
    if old_launch in text:
        text = text.replace(old_launch, new_launch, 1)
        changed = True
    elif "org.avium.depthwallpaperhelper" not in text:
        raise SystemExit(f"{path}: depth wallpaper intent anchor missing")
    else:
        print("[artistos-avium-apps] depth wallpaper intent already targets DepthWallpaperHelper")

    if changed or MARKER in text:
        write(path, text)
    else:
        print("[artistos-avium-apps] skip FeatureSettings (no pending patches)")


def patch_clkscr_sysprops(source: Path) -> None:
    """Shorten custom lockscreen property names (Android PROP_NAME_MAX = 31)."""
    replacements = {
        '"persist.avium.customlockscreen.enable"': '"persist.avium.clkscr.en"',
        '"persist.avium.customlockscreen.type"': '"persist.avium.clkscr.type"',
        '"persist.avium.customlockscreen.color"': '"persist.avium.clkscr.color"',
        '"persist.avium.customlockscreen.hour.color"': '"persist.avium.clkscr.hour"',
        '"persist.avium.customlockscreen.minute.color"': '"persist.avium.clkscr.min"',
    }
    targets = [
        source
        / "packages/apps/FeatureSettings/src/main/java/org/exthm/featuresettings/ui/settings/SettingsViewModel.kt",
        source
        / "packages/apps/AviumLockscreenEdit/src/main/java/org/avium/lockscreenedit/utils/SystemSettingsManager.kt",
    ]
    for path in targets:
        if not path.is_file():
            continue
        text = read(path)
        new = text
        for old, val in replacements.items():
            new = new.replace(old, val)
        if new != text:
            write(path, new)


    path = (
        source
        / "packages/apps/AviumLockscreenEdit/src/main/java/org/avium/lockscreenedit/utils/SystemSettingsManager.kt"
    )
    if not path.is_file():
        print("[artistos-avium-apps] skip AviumLockscreenEdit (not synced)")
        return
    text = read(path)
    if "FLAG_RECEIVER_INCLUDE_BACKGROUND" in text:
        print("[artistos-avium-apps] skip AviumLockscreenEdit (already patched)")
        return
    old = """        val intent = Intent(ACTION_SETTINGS_CHANGED)
        context.sendBroadcast(intent)"""
    new = f"""        val intent = Intent(ACTION_SETTINGS_CHANGED)
        intent.addFlags(Intent.FLAG_RECEIVER_INCLUDE_BACKGROUND) // {MARKER}
        context.sendBroadcast(intent)"""
    if old not in text:
        raise SystemExit(f"{path}: broadcast anchor missing")
    write(path, text.replace(old, new, 1))


def patch_systemui_ex(source: Path) -> None:
    path = source / "packages/apps/AviumSystemUIEX/src/main/java/org/avium/systemuiex/util/AppLauncher.kt"
    if not path.is_file():
        print("[artistos-avium-apps] skip AviumSystemUIEX (not synced)")
        return
    text = read(path)
    if MARKER in text and "setLaunchWindowingMode(102)" not in text:
        print("[artistos-avium-apps] skip AviumSystemUIEX (already patched)")
        return
    old = "PreferenceHelper.getBoolean(context, PreferenceHelper.KEY_APP_LAUNCH_MODE, true)"
    new = f"PreferenceHelper.getBoolean(context, PreferenceHelper.KEY_APP_LAUNCH_MODE, false) // {MARKER}: direct mini-window"
    if old in text:
        text = text.replace(old, new, 1)
    old_mode = "setLaunchWindowingMode(102)"
    new_mode = (
        "setLaunchWindowingMode(WindowConfiguration.WINDOWING_MODE_FREEFORM) "
        f"// {MARKER}: freeform until PopUpWindow WMS is ported"
    )
    if old_mode in text:
        if "import android.app.WindowConfiguration" not in text:
            text = text.replace(
                "import android.app.ActivityOptions\n",
                "import android.app.ActivityOptions\nimport android.app.WindowConfiguration\n",
                1,
            )
        text = text.replace(old_mode, new_mode, 1)
    if MARKER in text and old_mode not in text:
        print("[artistos-avium-apps] skip AviumSystemUIEX (already patched)")
        return
    if MARKER not in text:
        raise SystemExit(f"{path}: AppLauncher anchor missing")
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    patch_clkscr_sysprops(source)
    patch_feature_settings(source)
    patch_systemui_ex(source)
    print("[artistos-avium-apps] done")


if __name__ == "__main__":
    main()
