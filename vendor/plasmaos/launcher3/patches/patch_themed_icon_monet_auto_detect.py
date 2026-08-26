#!/usr/bin/env python3
"""Upgrade ThemeManager to detect Monet/theme/wallpaper color changes automatically."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: monet themed icon auto-detect"
REFRESH_MARKER = "PlasmaOS: wallpaper themed icon refresh"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-monet-detect] patched {path}")


def patch_theme_manager(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/graphics/ThemeManager.kt"
    if not path.is_file():
        return
    text = read(path)
    if "fun scheduleThemedIconRefresh" in text and "MONET_SETTINGS_URIS" in text:
        print(f"[artistos-monet-detect] skip {path.name} (already patched)")
        return
    # Partial apply (fields present, helpers missing) — continue and fill gaps.
    if REFRESH_MARKER not in text and "fun scheduleThemedIconRefresh" not in text:
        raise SystemExit(f"{path}: run wallpaper refresh patch first")

    if "import android.net.Uri" not in text:
        text = text.replace(
            "import android.content.Context\n",
            "import android.content.Context\n"
            "import android.app.WallpaperColors\n"
            "import android.net.Uri\n"
            "import android.provider.Settings\n",
            1,
        )
    if "import com.android.launcher3.util.SettingsCache" not in text:
        text = text.replace(
            "import com.android.launcher3.util.SafeCloseable\n",
            "import com.android.launcher3.util.SafeCloseable\n"
            "import com.android.launcher3.util.SettingsCache\n",
            1,
        )
    if "import com.android.launcher3.icons.mono.ThemedIconDelegate" not in text:
        text = text.replace(
            "import com.android.launcher3.icons.IconThemeController\n",
            "import com.android.launcher3.icons.IconThemeController\n"
            "import com.android.launcher3.icons.mono.ThemedIconDelegate\n",
            1,
        )
    if "actionsFilter" not in text:
        text = text.replace(
            "import com.android.launcher3.util.SimpleBroadcastReceiver\n",
            "import com.android.launcher3.util.SimpleBroadcastReceiver\n"
            "import com.android.launcher3.util.SimpleBroadcastReceiver.Companion.actionsFilter\n",
            1,
        )

    anchor = "        CopyOnWriteArrayList<WallpaperIconRefreshListener>()\n\n    init {\n"
    block = (
        "        CopyOnWriteArrayList<WallpaperIconRefreshListener>()\n\n"
        f"    // {MARKER}\n"
        "    private var lastWallpaperColorSignature = 0L\n"
        "    private var lastThemedIconResourceColors: IntArray? = null\n"
        "    private var pendingRefreshReason: String? = null\n"
        "    private val monetRefreshRunnable = Runnable { runScheduledThemedIconRefresh() }\n"
        "    private val monetSettingsListener = SettingsCache.OnChangeListener {\n"
        "        scheduleThemedIconRefresh(\"settings\")\n"
        "    }\n\n"
        "    init {\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: init anchor missing")
    text = text.replace(anchor, block, 1)

    old_init = (
        "        val receiver = SimpleBroadcastReceiver(context, uiExecutor) { verifyIconState() }\n"
        "        receiver.register(packageFilter(\"android\", ACTION_OVERLAY_CHANGED))\n"
        "        lifecycle.addCloseable(receiver)\n"
    )
    new_init = (
        f"        // {MARKER}\n"
        "        val shapeOverlayReceiver = SimpleBroadcastReceiver(context, uiExecutor) { verifyIconState() }\n"
        "        shapeOverlayReceiver.register(packageFilter(\"android\", ACTION_OVERLAY_CHANGED))\n"
        "        lifecycle.addCloseable(shapeOverlayReceiver)\n"
        "\n"
        "        val monetOverlayReceiver = SimpleBroadcastReceiver(context, uiExecutor) {\n"
        "            Log.i(DEBUG_TAG, \"OVERLAY_CHANGED received in launcher\")\n"
        "            scheduleThemedIconRefresh(\"overlay\")\n"
        "            verifyIconState()\n"
        "        }\n"
        "        monetOverlayReceiver.register(actionsFilter(ACTION_OVERLAY_CHANGED))\n"
        "        lifecycle.addCloseable(monetOverlayReceiver)\n"
        "\n"
        "        val settingsCache = SettingsCache.INSTANCE.get(context)\n"
        "        MONET_SETTINGS_URIS.forEach { uri -> settingsCache.register(uri, monetSettingsListener) }\n"
        "        lifecycle.addCloseable {\n"
        "            MONET_SETTINGS_URIS.forEach { uri ->\n"
        "                settingsCache.unregister(uri, monetSettingsListener)\n"
        "            }\n"
        "        }\n"
        "\n"
    )
    if old_init in text:
        text = text.replace(old_init, new_init, 1)

    old_wallpaper = (
        "        val wallpaperColorsListener = OnColorsChangedListener { _, which ->\n"
        "            if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {\n"
        "                refreshThemedIconsAfterWallpaperChange()\n"
        "            }\n"
        "        }\n"
        "        val wallpaperManager = context.getSystemService(WallpaperManager::class.java)!!\n"
        "        wallpaperManager.addOnColorsChangedListener(\n"
    )
    new_wallpaper = (
        "        val wallpaperManager = context.getSystemService(WallpaperManager::class.java)!!\n"
        "        lastWallpaperColorSignature =\n"
        "            wallpaperColorsSignature(wallpaperManager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))\n"
        "        lastThemedIconResourceColors = ThemedIconDelegate.getColors(context)\n"
        "        val wallpaperColorsListener = OnColorsChangedListener { colors, which ->\n"
        "            onWallpaperColorsChanged(colors, which)\n"
        "        }\n"
        "        wallpaperManager.addOnColorsChangedListener(\n"
    )
    if old_wallpaper in text:
        text = text.replace(old_wallpaper, new_wallpaper, 1)

    old_refresh = (
        "    private fun refreshThemedIconsAfterWallpaperChange() {\n"
        "        if (MONO_THEME_VALUE != themePreference.value) {\n"
        "            debugLog(\"skip wallpaper refresh: mono theme disabled\")\n"
        "            return\n"
        "        }\n"
        "        performThemedIconRefresh(\"wallpaper\")\n"
        "    }\n"
    )
    new_refresh = (
        "    private fun refreshThemedIconsAfterWallpaperChange() {\n"
        "        scheduleThemedIconRefresh(\"wallpaper\")\n"
        "    }\n"
        "\n"
        f"    // {MARKER}\n"
        "    private fun onWallpaperColorsChanged(colors: WallpaperColors?, which: Int) {\n"
        "        if (which == 0) return\n"
        "        val signature = wallpaperColorsSignature(colors)\n"
        "        val resourceColors = ThemedIconDelegate.getColors(context)\n"
        "        val resourceColorsChanged = !lastThemedIconResourceColors.contentEquals(resourceColors)\n"
        "        if (signature == lastWallpaperColorSignature && !resourceColorsChanged) {\n"
        "            debugLog(\"skip wallpaper colors callback: unchanged (which=$which)\")\n"
        "            return\n"
        "        }\n"
        "        lastWallpaperColorSignature = signature\n"
        "        if (resourceColorsChanged) {\n"
        "            lastThemedIconResourceColors = resourceColors\n"
        "        }\n"
        "        scheduleThemedIconRefresh(\"wallpaper-colors:$which\")\n"
        "    }\n"
        "\n"
        "    private fun wallpaperColorsSignature(colors: WallpaperColors?): Long {\n"
        "        if (colors == null) return 0L\n"
        "        val primary = colors.primaryColor?.toArgb()?.toLong() ?: 0L\n"
        "        val secondary = colors.secondaryColor?.toArgb()?.toLong() ?: 0L\n"
        "        val tertiary = colors.tertiaryColor?.toArgb()?.toLong() ?: 0L\n"
        "        return primary xor (secondary shl 21) xor (tertiary shl 42)\n"
        "    }\n"
        "\n"
        "    private fun scheduleThemedIconRefresh(reason: String) {\n"
        "        val current = pendingRefreshReason\n"
        "        if (current != null && refreshReasonPriority(reason) < refreshReasonPriority(current)) {\n"
        "            debugLog(\"keep pending refresh ($current) over lower-priority ($reason)\")\n"
        "            return\n"
        "        }\n"
        "        pendingRefreshReason = reason\n"
        "        debugLog(\n"
        "            \"schedule themed icon refresh: $reason \" +\n"
        "                \"(pref=${themePreference.value} \" +\n"
        "                \"controller=${iconState.themeController?.javaClass?.simpleName})\"\n"
        "        )\n"
        "        uiExecutor.handler.removeCallbacks(monetRefreshRunnable)\n"
        "        val debounceMs =\n"
        "            if (reason.startsWith(\"overlay\") || reason.startsWith(\"settings\")) {\n"
        "                OVERLAY_REFRESH_DEBOUNCE_MS\n"
        "            } else {\n"
        "                REFRESH_DEBOUNCE_MS\n"
        "            }\n"
        "        uiExecutor.handler.postDelayed(monetRefreshRunnable, debounceMs)\n"
        "    }\n"
        "\n"
        "    private fun runScheduledThemedIconRefresh() {\n"
        "        val reason = pendingRefreshReason ?: \"scheduled\"\n"
        "        pendingRefreshReason = null\n"
        "        val resourceColors = ThemedIconDelegate.getColors(context)\n"
        "        val resourceColorsChanged = !lastThemedIconResourceColors.contentEquals(resourceColors)\n"
        "        if (resourceColorsChanged) {\n"
        "            lastThemedIconResourceColors = resourceColors\n"
        "            debugLog(\n"
        "                \"themed icon resource colors changed before refresh: \" +\n"
        "                    \"${resourceColors.joinToString()}\"\n"
        "            )\n"
        "        }\n"
        "        performThemedIconRefresh(reason)\n"
        "    }\n"
        "\n"
        "    private fun refreshReasonPriority(reason: String): Int =\n"
        "        when {\n"
        "            reason.startsWith(\"wallpaper\") ||\n"
        "                reason.startsWith(\"settings\") ||\n"
        "                reason.startsWith(\"overlay\") -> 3\n"
        "            reason.startsWith(\"debug\") -> 3\n"
        "            reason.startsWith(\"theme-pref\") -> 1\n"
        "            else -> 2\n"
        "        }\n"
    )
    if old_refresh in text:
        text = text.replace(old_refresh, new_refresh, 1)

    old_verify = (
        "        if (newState == iconState) {\n"
        "            if (newState.themeController != null) {\n"
        "                refreshThemedIconsAfterWallpaperChange()\n"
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

    anchor = "        const val ICON_FACTORY_DAGGER_KEY = \"ICON_FACTORIES\"\n"
    block = (
        f"        // {MARKER}\n"
        "        private const val REFRESH_DEBOUNCE_MS = 300L\n"
        "        private const val OVERLAY_REFRESH_DEBOUNCE_MS = 600L\n"
        "\n"
        "        private val MONET_SETTINGS_URIS: List<Uri> =\n"
        "            listOf(\n"
        "                Settings.Secure.getUriFor(Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES),\n"
        "                Settings.Secure.getUriFor(\"android.theme.customization.accent_color\"),\n"
        "                Settings.Secure.getUriFor(\"android.theme.customization.system_palette\"),\n"
        "                Settings.Secure.getUriFor(\"android.theme.customization.theme_style\"),\n"
        "                Settings.Secure.getUriFor(\"android.theme.customization.color_source\"),\n"
        "                Settings.Secure.getUriFor(\"android.theme.customization.color_index\"),\n"
        "                Settings.Secure.getUriFor(\"android.theme.customization.color_both\"),\n"
        "            )\n"
        "\n"
        "        const val ICON_FACTORY_DAGGER_KEY = \"ICON_FACTORIES\"\n"
    )
    if anchor in text and MARKER not in text:
        text = text.replace(anchor, block, 1)

    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    patch_theme_manager(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
