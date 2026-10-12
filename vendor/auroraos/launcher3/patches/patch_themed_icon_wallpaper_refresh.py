#!/usr/bin/env python3
"""Full themed-icon refresh on wallpaper change with a launcher loading overlay."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VENDOR_SRC = ROOT / "launcher3" / "src" / "org" / "avium" / "launcher" / "IconThemeRefreshController.kt"
TOGGLE_MARKER = "AuroraOS: wallpaper themed icon toggle"
MARKER = "AuroraOS: wallpaper themed icon refresh"
OLD_MARKER = "AuroraOS: wallpaper Monet icon refresh"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-launcher-refresh] patched {path}")


def sync_overlay_source(source: Path) -> None:
    dst = (
        source
        / "packages/apps/Launcher3/src/org/avium/launcher/IconThemeRefreshController.kt"
    )
    if not VENDOR_SRC.is_file():
        raise SystemExit(f"missing overlay source: {VENDOR_SRC}")
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(VENDOR_SRC, dst)
    print(f"[artistos-launcher-refresh] synced -> {dst}")


def revert_toggle_theme_manager(text: str) -> str:
    if TOGGLE_MARKER not in text:
        return text
    block = (
        f"        // {TOGGLE_MARKER}\n"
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
    )
    text = text.replace(block, "", 1)
    old_method = (
        f"\n    // {TOGGLE_MARKER}\n"
        "    private fun refreshThemedIconsAfterWallpaperChange() {\n"
        "        // Only users with themed icons enabled hit the stale icon-cache issue.\n"
        "        if (MONO_THEME_VALUE != themePreference.value) {\n"
        "            return\n"
        "        }\n"
        "        themePreference.setValue(null)\n"
        "        uiExecutor.execute { themePreference.setValue(MONO_THEME_VALUE) }\n"
        "    }\n\n"
    )
    text = text.replace(old_method, "\n", 1)
    return text


def patch_theme_manager(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/graphics/ThemeManager.kt"
    if not path.is_file():
        return
    text = revert_toggle_theme_manager(read(path))
    if MARKER in text:
        print(f"[artistos-launcher-refresh] skip {path.name} (already patched)")
        return

    if "import android.app.WallpaperManager" not in text:
        text = text.replace(
            "import android.content.Context\n",
            "import android.content.Context\n"
            "import android.app.WallpaperManager\n"
            "import android.app.WallpaperManager.OnColorsChangedListener\n",
            1,
        )

    anchor = "    private val listeners = CopyOnWriteArrayList<ThemeChangeListener>()\n"
    block = (
        "    private val listeners = CopyOnWriteArrayList<ThemeChangeListener>()\n"
        f"  // {MARKER}\n"
        "    private val wallpaperRefreshListeners =\n"
        "        CopyOnWriteArrayList<WallpaperIconRefreshListener>()\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: listeners anchor missing")
    text = text.replace(anchor, block, 1)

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
        "        if (MONO_THEME_VALUE != themePreference.value) {\n"
        "            return\n"
        "        }\n"
        "        wallpaperRefreshListeners.forEach { it.onWallpaperIconRefreshStarted() }\n"
        "        iconState.closeController()\n"
        "        iconState = parseIconState(null)\n"
        "        listeners.forEach { it.onThemeChanged() }\n"
        "    }\n\n"
    )
    if insert_before not in text:
        raise SystemExit(f"{path}: verifyIconState anchor missing")
    text = text.replace(insert_before, method + insert_before, 1)

    old_verify = (
        "        if (newState == iconState) {\n"
        "            return\n"
        "        }"
    )
    new_verify = (
        "        if (newState == iconState) {\n"
        "            if (newState.themeController != null) {\n"
        "                refreshThemedIconsAfterWallpaperChange()\n"
        "            }\n"
        "            return\n"
        "        }"
    )
    if old_verify in text:
        text = text.replace(old_verify, new_verify, 1)

    anchor = "    fun removeChangeListener(listener: ThemeChangeListener) = listeners.remove(listener)\n"
    block = (
        anchor
        + "\n"
        + f"    // {MARKER}\n"
        + "    fun addWallpaperRefreshListener(listener: WallpaperIconRefreshListener) =\n"
        + "        wallpaperRefreshListeners.add(listener)\n"
        + "\n"
        + "    fun removeWallpaperRefreshListener(listener: WallpaperIconRefreshListener) =\n"
        + "        wallpaperRefreshListeners.remove(listener)\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: removeChangeListener anchor missing")
    text = text.replace(anchor, block, 1)

    anchor = (
        "    /** Interface for receiving theme change events */\n"
        "    fun interface ThemeChangeListener {\n"
        "        fun onThemeChanged()\n"
        "    }\n"
    )
    block = (
        anchor
        + "\n"
        + f"    // {MARKER}\n"
        + "    fun interface WallpaperIconRefreshListener {\n"
        + "        fun onWallpaperIconRefreshStarted()\n"
        + "    }\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: ThemeChangeListener anchor missing")
    text = text.replace(anchor, block, 1)
    write(path, text)


def patch_model_initializer(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/model/ModelInitializer.kt"
    if not path.is_file():
        return
    text = read(path)
    old = (
        "        fun refreshAndReloadLauncher() {\n"
        "            iconPool.clear()\n"
        "            iconCache.updateIconParams(idp.fillResIconDpi, idp.iconBitmapSize)\n"
        "            model.forceReload()\n"
        "        }\n"
    )
    new = (
        "        fun refreshAndReloadLauncher() {\n"
        f"            // {MARKER}\n"
        "            MODEL_EXECUTOR.execute {\n"
        "                iconPool.clear()\n"
        "                iconCache.clearMemoryCache()\n"
        "                iconCache.updateIconParams(idp.fillResIconDpi, idp.iconBitmapSize)\n"
        "                model.forceReload()\n"
        "            }\n"
        "        }\n"
    )
    threaded_old = (
        "        fun refreshAndReloadLauncher() {\n"
        f"            // {MARKER}\n"
        "            iconPool.clear()\n"
        "            iconCache.clearMemoryCache()\n"
        "            iconCache.updateIconParams(idp.fillResIconDpi, idp.iconBitmapSize)\n"
        "            model.forceReload()\n"
        "        }\n"
    )
    if threaded_old in text:
        text = text.replace(threaded_old, new, 1)
        write(path, text)
        return
    if MARKER in text and "MODEL_EXECUTOR.execute" in text:
        print(f"[artistos-launcher-refresh] skip {path.name} (already patched)")
        return
    if old not in text:
        alt_old = (
            "        fun refreshAndReloadLauncher() {\n"
            f"            // {OLD_MARKER}\n"
            "            iconPool.clear()\n"
            "            iconCache.clearMemoryCache()\n"
            "            iconCache.updateIconParams(idp.fillResIconDpi, idp.iconBitmapSize)\n"
            "            model.forceReload()\n"
            "        }\n"
        )
        if alt_old in text:
            text = text.replace(alt_old, new, 1)
            write(path, text)
            return
        raise SystemExit(f"{path}: refreshAndReloadLauncher anchor missing")
    text = text.replace(old, new, 1)
    write(path, text)


def patch_launcher_java(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/Launcher.java"
    text = read(path)
    if MARKER in text:
        print("[artistos-launcher-refresh] skip Launcher.java (already patched)")
        return

    anchor = "        initAppIndexController(); // AuroraOS: AviumLauncherIndex\n"
    block = (
        anchor
        + "        org.avium.launcher.IconThemeRefreshController.INSTANCE.attach(this); // {MARKER}\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: initAppIndexController anchor missing")
    text = text.replace(anchor, block, 1)

    anchor = "        if (mQuickSpace != null) {\n            mQuickSpace.onDestroy();\n        }\n    }"
    block = (
        f"        org.avium.launcher.IconThemeRefreshController.INSTANCE.detach(this); // {MARKER}\n"
        "\n"
        "        if (mQuickSpace != null) {\n"
        "            mQuickSpace.onDestroy();\n"
        "        }\n"
        "    }"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: onDestroy anchor missing")
    text = text.replace(anchor, block, 1)

    anchor = (
        "    public void finishBindingItems(IntSet pagesBoundFirst) {\n"
        "        TestEventEmitter.sendEvent(TestEvent.WORKSPACE_FINISH_LOADING);\n"
        "    }\n"
    )
    block = (
        "    public void finishBindingItems(IntSet pagesBoundFirst) {\n"
        f"        org.avium.launcher.IconThemeRefreshController.INSTANCE.onWorkspaceLoadFinished(); // {MARKER}\n"
        "        TestEventEmitter.sendEvent(TestEvent.WORKSPACE_FINISH_LOADING);\n"
        "    }\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: finishBindingItems anchor missing")
    text = text.replace(anchor, block, 1)
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1])
    sync_overlay_source(source)
    patch_theme_manager(source)
    patch_model_initializer(source)
    patch_launcher_java(source)


if __name__ == "__main__":
    main()
