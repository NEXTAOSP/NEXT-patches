#!/usr/bin/env python3
"""Icon theme / Monet refresh debug panel in Launcher misc settings."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VENDOR_SRC = ROOT / "launcher3" / "src" / "org" / "avium" / "launcher"
MARKER = "AuroraOS: icon theme debug"
REFRESH_MARKER = "AuroraOS: wallpaper themed icon refresh"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-icon-debug] patched {path}")


def sync_sources(source: Path) -> None:
    for name in ("IconThemeDebugHelper.kt", "IconThemeRefreshController.kt"):
        src = VENDOR_SRC / name
        dst = source / "packages/apps/Launcher3/src/org/avium/launcher" / name
        if not src.is_file():
            raise SystemExit(f"missing vendor source: {src}")
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        print(f"[artistos-icon-debug] synced -> {dst}")


def patch_theme_manager(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/graphics/ThemeManager.kt"
    if not path.is_file():
        return
    text = read(path)
    if f"{MARKER}" in text and "debugForceRefreshThemedIcons" in text:
        print(f"[artistos-icon-debug] skip {path.name} (already patched)")
        return
    if REFRESH_MARKER not in text:
        raise SystemExit(f"{path}: run patch_themed_icon_wallpaper_refresh.py first")

    if "import android.util.Log" not in text:
        text = text.replace(
            "import android.content.Context\n",
            "import android.content.Context\nimport android.util.Log\n",
            1,
        )

    old_refresh = (
        f"    // {REFRESH_MARKER}\n"
        "    private fun refreshThemedIconsAfterWallpaperChange() {\n"
        "        if (MONO_THEME_VALUE != themePreference.value) {\n"
        "            return\n"
        "        }\n"
        "        wallpaperRefreshListeners.forEach { it.onWallpaperIconRefreshStarted() }\n"
        "        iconState.closeController()\n"
        "        iconState = parseIconState(null)\n"
        "        listeners.forEach { it.onThemeChanged() }\n"
        "    }\n"
    )
    new_refresh = (
        f"    // {REFRESH_MARKER}\n"
        "    private fun refreshThemedIconsAfterWallpaperChange() {\n"
        "        if (MONO_THEME_VALUE != themePreference.value) {\n"
        "            debugLog(\"skip wallpaper refresh: mono theme disabled\")\n"
        "            return\n"
        "        }\n"
        "        performThemedIconRefresh(\"wallpaper\")\n"
        "    }\n"
        "\n"
        f"    // {MARKER}\n"
        "    fun debugForceRefreshThemedIcons(ignoreMonoCheck: Boolean) {\n"
        "        performThemedIconRefresh(if (ignoreMonoCheck) \"debug-force\" else \"debug\")\n"
        "    }\n"
        "\n"
        "    fun debugVerifyIconState() {\n"
        "        debugLog(\"debug verifyIconState\")\n"
        "        verifyIconState()\n"
        "    }\n"
        "\n"
        "    fun themePreferenceValueForDebug() = themePreference.value\n"
        "\n"
        "    private var isPerformingThemedIconRefresh = false\n"
        "\n"
        "    private fun performThemedIconRefresh(reason: String) {\n"
        "        if (isPerformingThemedIconRefresh) {\n"
        "            debugLog(\"skip themed icon refresh: already in progress ($reason)\")\n"
        "            return\n"
        "        }\n"
        "        isPerformingThemedIconRefresh = true\n"
        "        try {\n"
        "            debugLog(\"perform themed icon refresh: reason=$reason theme=${themePreference.value}\")\n"
        "            wallpaperRefreshListeners.forEach { it.onWallpaperIconRefreshStarted() }\n"
        "            iconState.closeController()\n"
        "            iconState = parseIconState(null)\n"
        "            debugLog(\n"
        "                \"new theme code=${iconState.themeCode} controller=\"\n"
        "                    + \"${iconState.themeController?.javaClass?.simpleName}\"\n"
        "            )\n"
        "            listeners.forEach { it.onThemeChanged() }\n"
        "        } finally {\n"
        "            isPerformingThemedIconRefresh = false\n"
        "        }\n"
        "    }\n"
        "\n"
        "    private fun debugLog(message: String) {\n"
        "        if (DEBUG_VERBOSE) {\n"
        "            Log.d(DEBUG_TAG, message)\n"
        "        } else {\n"
        "            Log.i(DEBUG_TAG, message)\n"
        "        }\n"
        "    }\n"
    )
    if old_refresh not in text:
        raise SystemExit(f"{path}: refreshThemedIconsAfterWallpaperChange anchor missing")
    text = text.replace(old_refresh, new_refresh, 1)

    anchor = "        const val ICON_FACTORY_DAGGER_KEY = \"ICON_FACTORIES\"\n"
    block = (
        f"        // {MARKER}\n"
        "        const val DEBUG_TAG = \"AuroraOS-IconTheme\"\n"
        "\n"
        "        @JvmField\n"
        "        var DEBUG_VERBOSE: Boolean = true\n"
        "\n"
        "        const val ICON_FACTORY_DAGGER_KEY = \"ICON_FACTORIES\"\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: companion anchor missing")
    text = text.replace(anchor, block, 1)
    write(path, text)


def patch_model_initializer(source: Path) -> None:
    """Debug broadcasts register lazily from settings; do not hook ModelInitializer."""
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/model/ModelInitializer.kt"
    if not path.is_file():
        return
    text = read(path)
    old = (
        f"        // {MARKER}\n"
        "        org.avium.launcher.IconThemeDebugHelper.ensureBroadcastReceiver(context)\n"
        "\n"
    )
    if old in text:
        text = text.replace(old, "", 1)
        write(path, text)
    elif MARKER in text:
        print(f"[artistos-icon-debug] warn: unexpected ModelInitializer marker in {path.name}")


def patch_settings_misc(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/settings/SettingsMisc.java"
    text = read(path)
    if MARKER in text:
        print("[artistos-icon-debug] skip SettingsMisc.java (already patched)")
        return

    anchor = "import com.android.launcher3.settings.NavHandleBurnInPreferenceHelper;\n"
    block = anchor + "\nimport org.avium.launcher.IconThemeDebugHelper;\n"
    if anchor not in text:
        raise SystemExit(f"{path}: NavHandleBurnInPreferenceHelper import missing")
    text = text.replace(anchor, block, 1)

    anchor = (
        "            NavHandleBurnInPreferenceHelper.bind(getContext(), getPreferenceScreen());\n"
        "            // AuroraOS: nav handle burn-in secure settings\n"
    )
    block = (
        anchor
        + f"\n            IconThemeDebugHelper.INSTANCE.bindSettings(this); // {MARKER}\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: NavHandleBurnInPreferenceHelper.bind anchor missing")
    text = text.replace(anchor, block, 1)

    anchor = (
        "        public void onResume() {\n"
        "            super.onResume();\n"
        "\n"
        "            if (isAdded() && !mPreferenceHighlighted) {\n"
    )
    block = (
        "        public void onResume() {\n"
        "            super.onResume();\n"
        f"\n            IconThemeDebugHelper.INSTANCE.updateStatusSummary(\n"
        "                    getContext(),\n"
        "                    findPreference(IconThemeDebugHelper.PREF_STATUS)); // {MARKER}\n"
        "\n"
        "            if (isAdded() && !mPreferenceHighlighted) {\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: onResume anchor missing")
    text = text.replace(anchor, block, 1)
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1])
    sync_sources(source)
    patch_theme_manager(source)
    patch_model_initializer(source)
    patch_settings_misc(source)


if __name__ == "__main__":
    main()
