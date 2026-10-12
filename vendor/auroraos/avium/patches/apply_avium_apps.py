#!/usr/bin/env python3
"""Patch synced AviumUI apps for AuroraAOSP integration."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: AviumUI apps"
ROOT = Path(__file__).resolve().parents[1]
SETTINGS_SNIPPETS = ROOT / "settings"

CLK_SCR_REPLACEMENTS = {
    '"persist.avium.customlockscreen.enable"': '"persist.avium.clkscr.en"',
    '"persist.avium.customlockscreen.type"': '"persist.avium.clkscr.type"',
    '"persist.avium.customlockscreen.color"': '"persist.avium.clkscr.color"',
    '"persist.avium.customlockscreen.hour.color"': '"persist.avium.clkscr.hour"',
    '"persist.avium.customlockscreen.minute.color"': '"persist.avium.clkscr.min"',
    '"persist.avium.lockscreen.music.unlock"': '"persist.avium.lks.mu.unlock"',
}


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-avium-apps] patched {path}")


def patch_feature_settings(source: Path) -> None:
    """Voltage FeatureSettings uses CategorySettingsFragment, not SettingsViewModel."""
    candidates = [
        source
        / "packages/apps/FeatureSettings/src/main/java/org/exthm/featuresettings"
        / "CategorySettingsFragment.kt",
        source
        / "packages/apps/FeatureSettings/src/main/java/org/exthm/featuresettings"
        / "ui/settings/SettingsViewModel.kt",
    ]
    path = next((p for p in candidates if p.is_file()), None)
    if path is None:
        print("[artistos-avium-apps] skip FeatureSettings (not synced)")
        return
    text = read(path)
    old_launch = (
        'setClassName("org.avium.aviumdepthwallpaper", '
        '"org.avium.aviumdepthwallpaper.MainActivity")'
    )
    new_launch = (
        'setClassName("org.avium.depthwallpaperhelper", '
        f'"org.avium.depthwallpaperhelper.MainActivity") // {MARKER}'
    )
    changed = False
    if old_launch in text:
        text = text.replace(old_launch, new_launch, 1)
        changed = True
    elif "org.avium.depthwallpaperhelper" in text:
        print("[artistos-avium-apps] depth wallpaper intent already targets DepthWallpaperHelper")
    else:
        print("[artistos-avium-apps] FeatureSettings depth wallpaper launch not present; skip")

    if path.name == "SettingsViewModel.kt":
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
        if old_dim in text:
            text = text.replace(old_dim, new_dim, 1)
            changed = True
        if old_music in text:
            text = text.replace(old_music, new_music, 1)
            changed = True

    if changed:
        write(path, text)
    else:
        print("[artistos-avium-apps] FeatureSettings has no pending patches")


def patch_clkscr_sysprops(source: Path) -> None:
    """Shorten custom lockscreen property names (Android PROP_NAME_MAX = 31)."""
    targets = [
        source
        / "packages/apps/FeatureSettings/src/main/java/org/exthm/featuresettings"
        / "CategorySettingsFragment.kt",
        source
        / "packages/apps/FeatureSettings/src/main/java/org/exthm/featuresettings"
        / "ui/settings/SettingsViewModel.kt",
        source
        / "packages/apps/AviumLockscreenEdit/src/main/java/org/avium/lockscreenedit"
        / "utils/SystemSettingsManager.kt",
    ]
    for path in targets:
        if not path.is_file():
            continue
        text = read(path)
        new = text
        for old, val in CLK_SCR_REPLACEMENTS.items():
            new = new.replace(old, val)
        if new != text:
            write(path, new)

    path = (
        source
        / "packages/apps/AviumLockscreenEdit/src/main/java/org/avium/lockscreenedit"
        / "utils/SystemSettingsManager.kt"
    )
    if not path.is_file():
        print("[artistos-avium-apps] skip AviumLockscreenEdit (not synced)")
        return
    text = read(path)
    if "FLAG_RECEIVER_INCLUDE_BACKGROUND" in text:
        print("[artistos-avium-apps] skip AviumLockscreenEdit broadcast (already patched)")
        return
    old = """        val intent = Intent(ACTION_SETTINGS_CHANGED)
        context.sendBroadcast(intent)"""
    new = f"""        val intent = Intent(ACTION_SETTINGS_CHANGED)
        intent.addFlags(Intent.FLAG_RECEIVER_INCLUDE_BACKGROUND) // {MARKER}
        context.sendBroadcast(intent)"""
    if old not in text:
        print(f"[artistos-avium-apps] AviumLockscreenEdit broadcast anchor missing; skip")
        return
    write(path, text.replace(old, new, 1))


def patch_feature_settings_aod(source: Path) -> None:
    """Wire Avium Alive AOD Secure settings into FeatureSettings lockscreen category."""
    lockscreen_xml = (
        source
        / "packages/apps/FeatureSettings/src/main/res/xml/feature_settings_lockscreen.xml"
    )
    fragment = (
        source
        / "packages/apps/FeatureSettings/src/main/java/org/exthm/featuresettings"
        / "CategorySettingsFragment.kt"
    )
    if not lockscreen_xml.is_file() or not fragment.is_file():
        print("[artistos-avium-apps] skip Avium AOD settings (FeatureSettings missing)")
        return
    snippet_path = SETTINGS_SNIPPETS / "feature_settings_aod_snippet.xml"
    if not snippet_path.is_file():
        raise SystemExit(f"missing {snippet_path}")
    snippet = snippet_path.read_text(encoding="utf-8")
    xml = read(lockscreen_xml)
    if "avium_aod_schedule" in xml:
        print("[artistos-avium-apps] skip lockscreen AOD xml (already patched)")
    else:
        anchor = '    <SwitchPreferenceCompat\n        android:key="lockscreen_dim"'
        if anchor not in xml:
            raise SystemExit(f"{lockscreen_xml}: lockscreen_dim anchor missing")
        write(lockscreen_xml, xml.replace(anchor, snippet + "\n" + anchor, 1))

    for rel, snippet_file in (
        ("values/strings.xml", "strings_avium_aod.xml"),
        ("values-zh-rCN/strings.xml", "strings_avium_aod_zh.xml"),
    ):
        strings_path = source / "packages/apps/FeatureSettings/src/main/res" / rel
        if not strings_path.is_file():
            continue
        add = (SETTINGS_SNIPPETS / snippet_file).read_text(encoding="utf-8")
        text = read(strings_path)
        if "avium_aod_schedule_title" in text:
            continue
        if not text.rstrip().endswith("</resources>"):
            raise SystemExit(f"{strings_path}: unexpected format")
        write(strings_path, text.replace("</resources>", add + "</resources>", 1))

    text = read(fragment)
    if "KEY_AVIUM_AOD_SCHEDULE" in text:
        print("[artistos-avium-apps] skip CategorySettingsFragment AOD bind (already patched)")
        return
    bind_anchor = "        bindSwitch(KEY_LOCKSCREEN_DIM,"
    bind_block = f"""        bindSettingToggle(
            KEY_AVIUM_AOD_SCHEDULE,
            Settings.Secure.AVIUM_AOD_SCHEDULE_ENABLED,
            SettingTable.SECURE,
            0,
        )
        bindSettingToggle(
            KEY_AVIUM_AOD_SHAKE,
            Settings.Secure.AVIUM_AOD_SHAKE_ENABLED,
            SettingTable.SECURE,
            0,
        )

        {bind_anchor}"""
    if bind_anchor not in text:
        raise SystemExit(f"{fragment}: lockscreen_dim bind anchor missing")
    if "import android.provider.Settings" not in text:
        text = text.replace(
            "import android.os.Bundle\n",
            "import android.os.Bundle\nimport android.provider.Settings\n",
            1,
        )
    const_anchor = "        private const val KEY_LOCKSCREEN_DIM = \"lockscreen_dim\""
    const_block = (
        "        private const val KEY_AVIUM_AOD_SCHEDULE = \"avium_aod_schedule\"\n"
        "        private const val KEY_AVIUM_AOD_SHAKE = \"avium_aod_shake\"\n\n"
        + const_anchor
    )
    text = text.replace(bind_anchor, bind_block, 1).replace(const_anchor, const_block, 1)
    write(fragment, text)


def patch_systemui_ex(source: Path) -> None:
    path = source / "packages/apps/AviumSystemUIEX/src/main/java/org/avium/systemuiex/util/AppLauncher.kt"
    if not path.is_file():
        print("[artistos-avium-apps] skip AviumSystemUIEX (not synced)")
        return
    text = read(path)
    # Restore Avium mode 102 now that PopUp WMS is ported.
    old_freeform = (
        "setLaunchWindowingMode(WindowConfiguration.WINDOWING_MODE_FREEFORM) "
        f"// {MARKER}: freeform until PopUpWindow WMS is ported"
    )
    if old_freeform in text:
        text = text.replace(old_freeform, "setLaunchWindowingMode(102)", 1)
        text = text.replace("import android.app.WindowConfiguration\n", "")
        write(path, text)
        print("[artistos-avium-apps] restored AppLauncher windowing mode 102")
        return
    if "setLaunchWindowingMode(102)" in text:
        print("[artistos-avium-apps] skip AviumSystemUIEX (mode 102 intact)")
        return
    print(f"[artistos-avium-apps] {path.name}: windowing-mode 102 not present; skip")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    patch_clkscr_sysprops(source)
    patch_feature_settings(source)
    patch_feature_settings_aod(source)
    patch_systemui_ex(source)
    print("[artistos-avium-apps] done")


if __name__ == "__main__":
    main()
