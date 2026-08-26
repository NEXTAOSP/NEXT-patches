#!/usr/bin/env python3
"""Toggle themed icons on wallpaper change when mono theme is enabled (idempotent)."""
from __future__ import annotations

import sys
from pathlib import Path

OLD_MARKER = "PlasmaOS: wallpaper Monet icon refresh"
MARKER = "PlasmaOS: wallpaper themed icon toggle"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-launcher-toggle] patched {path}")


def revert_old_theme_manager(text: str) -> str:
    if OLD_MARKER not in text:
        return text
    block = (
        f"        // {OLD_MARKER}\n"
        "        val wallpaperColorsListener = OnColorsChangedListener { _, which ->\n"
        "            if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {\n"
        "                verifyIconState()\n"
        "            }\n"
        "        }\n"
        "        val wallpaperManager = context.getSystemService(WallpaperManager::class.java)!!\n"
        "        wallpaperManager.addOnColorsChangedListener(\n"
        "            wallpaperColorsListener,\n"
        "            uiExecutor.handler,\n"
        "        )\n"
        "        lifecycle.addCloseable {\n"
        "            wallpaperManager.removeOnColorsChangedListener(wallpaperColorsListener)\n"
        "        }\n"
    )
    text = text.replace(block, "", 1)
    old_verify = (
        "        if (newState == iconState) {\n"
        "            // Monet overlay colors can change without altering theme id; refresh icons.\n"
        "            if (newState.themeController != null) {\n"
        "                listeners.forEach { it.onThemeChanged() }\n"
        "            }\n"
        "            return\n"
        "        }"
    )
    new_verify = (
        "        if (newState == iconState) {\n"
        "            return\n"
        "        }"
    )
    if old_verify in text:
        text = text.replace(old_verify, new_verify, 1)
    for imp in (
        "import android.app.WallpaperManager\n",
        "import android.app.WallpaperManager.OnColorsChangedListener\n",
    ):
        if imp in text and OLD_MARKER not in text and MARKER not in text:
            text = text.replace(imp, "", 1)
    return text


def patch_theme_manager(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/graphics/ThemeManager.kt"
    if not path.is_file():
        return
    text = revert_old_theme_manager(read(path))
    if MARKER in text:
        print(f"[artistos-launcher-toggle] skip {path.name} (already patched)")
        return

    if "import android.app.WallpaperManager" not in text:
        text = text.replace(
            "import android.content.Context\n",
            "import android.content.Context\n"
            "import android.app.WallpaperManager\n"
            "import android.app.WallpaperManager.OnColorsChangedListener\n",
            1,
        )

    anchor = (
        "        lifecycle.addCloseable(themePreference.forEach(mainExecutor) { verifyIconState() })\n"
        "        lifecycle.addCloseable {\n"
        "            prefs.removeListener(prefListener, PREF_ICON_SHAPE)\n"
    )
    block = (
        "        lifecycle.addCloseable(themePreference.forEach(mainExecutor) { verifyIconState() })\n"
        f"        // {MARKER}\n"
        "        val wallpaperColorsListener = OnColorsChangedListener { _, which ->\n"
        "            if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {\n"
        "                refreshThemedIconsAfterWallpaperChange()\n"
        "            }\n"
        "        }\n"
        "        val wallpaperManager = context.getSystemService(WallpaperManager::class.java)!!\n"
        "        wallpaperManager.addOnColorsChangedListener(\n"
        "            wallpaperColorsListener,\n"
        "            uiExecutor.handler,\n"
        "        )\n"
        "        lifecycle.addCloseable {\n"
        "            wallpaperManager.removeOnColorsChangedListener(wallpaperColorsListener)\n"
        "        }\n"
        "        lifecycle.addCloseable {\n"
        "            prefs.removeListener(prefListener, PREF_ICON_SHAPE)\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: ThemeManager init anchor missing")
    text = text.replace(anchor, block, 1)

    insert_before = "    private fun verifyIconState() {"
    method = (
        f"\n    // {MARKER}\n"
        "    private fun refreshThemedIconsAfterWallpaperChange() {\n"
        "        // Only users with themed icons enabled hit the stale icon-cache issue.\n"
        "        if (MONO_THEME_VALUE != themePreference.value) {\n"
        "            return\n"
        "        }\n"
        "        themePreference.setValue(null)\n"
        "        uiExecutor.execute { themePreference.setValue(MONO_THEME_VALUE) }\n"
        "    }\n\n"
    )
    if insert_before not in text:
        raise SystemExit(f"{path}: verifyIconState anchor missing")
    text = text.replace(insert_before, method + insert_before, 1)
    write(path, text)


def revert_old_model_initializer(text: str) -> str:
    old = (
        "        fun refreshAndReloadLauncher() {\n"
        f"            // {OLD_MARKER}\n"
        "            iconPool.clear()\n"
        "            iconCache.clearMemoryCache()\n"
        "            iconCache.updateIconParams(idp.fillResIconDpi, idp.iconBitmapSize)\n"
        "            model.forceReload()\n"
        "        }\n"
    )
    new = (
        "        fun refreshAndReloadLauncher() {\n"
        "            iconPool.clear()\n"
        "            iconCache.updateIconParams(idp.fillResIconDpi, idp.iconBitmapSize)\n"
        "            model.forceReload()\n"
        "        }\n"
    )
    if old in text:
        return text.replace(old, new, 1)
    return text


def patch_model_initializer(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/model/ModelInitializer.kt"
    if not path.is_file():
        return
    text = revert_old_model_initializer(read(path))
    if OLD_MARKER in text:
        write(path, text)
    elif text != read(path):
        write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1])
    patch_theme_manager(source)
    patch_model_initializer(source)


if __name__ == "__main__":
    main()
