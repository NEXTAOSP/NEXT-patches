#!/usr/bin/env python3
"""Wire Plus/EvoX Quick Settings prefs into Voltage Compose QS (footer, tiles, haptics).

MARKER: AuroraOS: EvoX QS pref consumers
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: EvoX QS pref consumers"


def die(msg: str) -> None:
    raise SystemExit(msg)


def read(path: Path) -> str:
    if not path.is_file():
        die(f"missing {path}")
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")


def already(path: Path) -> bool:
    return MARKER in read(path)


def replace_once(path: Path, old: str, new: str, label: str) -> None:
    text = read(path)
    if old not in text:
        die(f"{path.name}: {label} anchor not found")
    write(path, text.replace(old, new, 1))
    print(f"[qs-evo-consumers] patched {path.name}: {label}")


def patch_footer_actions(sysui_root: Path) -> None:
    path = (
        sysui_root
        / "compose/features/src/com/android/systemui/qs/footer/ui/compose/FooterActions.kt"
    )
    if already(path):
        print(f"[qs-evo-consumers] already patched {path.name}")
        return

    text = read(path)
    if "import android.database.ContentObserver\n" not in text:
        anchor = "import androidx.compose.animation.AnimatedContent\n"
        if anchor not in text:
            die(f"{path.name}: import anchor not found")
        text = text.replace(
            anchor,
            anchor
            + "import android.database.ContentObserver\n"
            + "import android.os.Handler\n"
            + "import android.os.Looper\n"
            + "import android.os.UserHandle\n"
            + "import android.provider.Settings\n"
            + "import androidx.compose.runtime.State\n"
            + "import androidx.compose.runtime.produceState\n",
            1,
        )
        write(path, text)

    helper = (
        "\n@Composable\n"
        "fun rememberSystemSettingEnabled(\n"
        "    key: String,\n"
        "    defaultValue: Int = 1,\n"
        "    userId: Int = UserHandle.USER_CURRENT,\n"
        "): State<Boolean> {\n"
        f"    // {MARKER}\n"
        "    val context = LocalContext.current\n"
        "    val resolver = context.contentResolver\n"
        "    val uri = remember(key) { Settings.System.getUriFor(key) }\n"
        "\n"
        "    return produceState(\n"
        "        initialValue = Settings.System.getIntForUser(resolver, key, defaultValue, userId) == 1,\n"
        "        key1 = uri,\n"
        "        key2 = userId,\n"
        "    ) {\n"
        "        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {\n"
        "            override fun onChange(selfChange: Boolean) {\n"
        "                value = Settings.System.getIntForUser(resolver, key, defaultValue, userId) == 1\n"
        "            }\n"
        "        }\n"
        "        resolver.registerContentObserver(uri, false, observer, userId)\n"
        "        awaitDispose { resolver.unregisterContentObserver(observer) }\n"
        "    }\n"
        "}\n"
    )
    insert_before = "/** The Quick Settings footer actions row. */\n"
    if insert_before not in read(path):
        die(f"{path.name}: FooterActions anchor not found")
    text = read(path)
    if "fun rememberSystemSettingEnabled(" not in text:
        text = text.replace(insert_before, helper + "\n" + insert_before, 1)
        write(path, text)

    replace_once(
        path,
        "            IconButton(\n"
        "                { userSwitcher },\n"
        "                useModifierBasedExpandable,\n"
        "                Modifier.sysuiResTag(\"multi_user_switch\"),\n"
        "            )\n"
        "            IconButton(\n"
        "                { settings },\n"
        "                useModifierBasedExpandable,\n"
        "                Modifier.sysuiResTag(\"settings_button_container\"),\n"
        "            )\n"
        "            IconButton(\n"
        "                { viewModel.power },\n"
        "                useModifierBasedExpandable,\n"
        "                Modifier.sysuiResTag(\"pm_lite\"),\n"
        "            )\n",
        "            IconButton(\n"
        "                { userSwitcher },\n"
        "                useModifierBasedExpandable,\n"
        "                Modifier.sysuiResTag(\"multi_user_switch\"),\n"
        "            )\n"
        "\n"
        f"            val showSettings by rememberSystemSettingEnabled(Settings.System.QS_FOOTER_SHOW_SETTINGS) // {MARKER}\n"
        "            val showPowerMenu by rememberSystemSettingEnabled(Settings.System.QS_FOOTER_SHOW_POWER_MENU)\n"
        "\n"
        "            if (showSettings) {\n"
        "                IconButton(\n"
        "                    { settings },\n"
        "                    useModifierBasedExpandable,\n"
        "                    Modifier.sysuiResTag(\"settings_button_container\"),\n"
        "                )\n"
        "            }\n"
        "            if (showPowerMenu) {\n"
        "                IconButton(\n"
        "                    { viewModel.power },\n"
        "                    useModifierBasedExpandable,\n"
        "                    Modifier.sysuiResTag(\"pm_lite\"),\n"
        "                )\n"
        "            }\n",
        "footer icon gates",
    )


def patch_toolbar(sysui: Path) -> None:
    path = sysui / "qs/panels/ui/compose/toolbar/Toolbar.kt"
    if already(path):
        print(f"[qs-evo-consumers] already patched {path.name}")
        return

    text = read(path)
    if "import android.provider.Settings\n" not in text:
        old = "import com.android.systemui.lifecycle.rememberViewModel\n"
        if old not in text:
            die(f"{path.name}: import anchor not found")
        text = text.replace(
            old,
            old
            + "import android.provider.Settings\n"
            + "import com.android.systemui.qs.footer.ui.compose.rememberSystemSettingEnabled\n",
            1,
        )
        write(path, text)

    replace_once(
        path,
        "        if (viewModel.useInlinePowerMenu) {\n"
        "            Box {\n"
        "                PowerMenuToggleButton(\n"
        "                    viewModel = viewModel.powerMenuToggleButtonUiState,\n"
        "                    modifier = Modifier.sysuiResTag(\"pm_lite\"),\n"
        "                )\n"
        "                if (viewModel.isInlinePowerMenuVisible) {\n"
        "                    PowerMenu(\n"
        "                        viewModelFactory = viewModel.powerMenuViewModelFactory,\n"
        "                        onDismiss = viewModel::onPowerMenuDismissed,\n"
        "                    )\n"
        "                }\n"
        "            }\n"
        "        } else {\n"
        "            IconButton(\n"
        "                model = viewModel.powerButtonViewModel,\n"
        "                modifier = Modifier.sysuiResTag(\"pm_lite\"),\n"
        "            )\n"
        "        }\n",
        "        val showPowerMenu by rememberSystemSettingEnabled(Settings.System.QS_FOOTER_SHOW_POWER_MENU) // "
        + MARKER
        + "\n"
        "\n"
        "        if (showPowerMenu) {\n"
        "            if (viewModel.useInlinePowerMenu) {\n"
        "                Box {\n"
        "                    PowerMenuToggleButton(\n"
        "                        viewModel = viewModel.powerMenuToggleButtonUiState,\n"
        "                        modifier = Modifier.sysuiResTag(\"pm_lite\"),\n"
        "                    )\n"
        "                    if (viewModel.isInlinePowerMenuVisible) {\n"
        "                        PowerMenu(\n"
        "                            viewModelFactory = viewModel.powerMenuViewModelFactory,\n"
        "                            onDismiss = viewModel::onPowerMenuDismissed,\n"
        "                        )\n"
        "                    }\n"
        "                }\n"
        "            } else {\n"
        "                IconButton(\n"
        "                    model = viewModel.powerButtonViewModel,\n"
        "                    modifier = Modifier.sysuiResTag(\"pm_lite\"),\n"
        "                )\n"
        "            }\n"
        "        }\n",
        "toolbar power menu gate",
    )

    replace_once(
        path,
        "        // Edit mode button\n"
        "        val editModeButtonViewModel =\n"
        "            rememberViewModel(\"Toolbar\") { viewModel.editModeButtonViewModelFactory.create() }\n"
        "        EditModeButton(editModeButtonViewModel, isVisible = isFullyVisible())\n"
        "\n"
        "        // Settings button\n"
        "        IconButton(\n"
        "            model = viewModel.settingsButtonViewModel,\n"
        "            modifier = Modifier.sysuiResTag(\"settings_button_container\"),\n"
        "        )\n",
        "        val showEdit by rememberSystemSettingEnabled(Settings.System.QS_FOOTER_SHOW_EDIT)\n"
        "        val showSettings by rememberSystemSettingEnabled(Settings.System.QS_FOOTER_SHOW_SETTINGS)\n"
        "\n"
        "        // Edit mode button\n"
        "        val editModeButtonViewModel =\n"
        "            rememberViewModel(\"Toolbar\") { viewModel.editModeButtonViewModelFactory.create() }\n"
        f"        if (showEdit) {{ // {MARKER}\n"
        "            EditModeButton(editModeButtonViewModel, isVisible = isFullyVisible())\n"
        "        }\n"
        "\n"
        "        // Settings button\n"
        "        if (showSettings) {\n"
        "            IconButton(\n"
        "                model = viewModel.settingsButtonViewModel,\n"
        "                modifier = Modifier.sysuiResTag(\"settings_button_container\"),\n"
        "            )\n"
        "        }\n",
        "toolbar edit/settings gates",
    )


def patch_paginated_grid(sysui: Path) -> None:
    path = sysui / "qs/panels/ui/compose/PaginatedGridLayout.kt"
    text = read(path)
    if "import androidx.compose.runtime.getValue\n" not in text:
        if "import androidx.compose.runtime.Composable\n" not in text:
            die(f"{path.name}: getValue import anchor not found")
        text = text.replace(
            "import androidx.compose.runtime.Composable\n",
            "import androidx.compose.runtime.Composable\n"
            "import androidx.compose.runtime.getValue\n",
            1,
        )
        write(path, text)
        print(f"[qs-evo-consumers] patched {path.name}: getValue import")

    if already(path):
        print(f"[qs-evo-consumers] already patched {path.name}")
        return

    text = read(path)
    if "import android.provider.Settings\n" not in text:
        old = "import com.android.systemui.lifecycle.rememberViewModel\n"
        if old not in text:
            die(f"{path.name}: import anchor not found")
        text = text.replace(
            old,
            old
            + "import android.provider.Settings\n"
            + "import com.android.systemui.qs.footer.ui.compose.rememberSystemSettingEnabled\n",
            1,
        )
        write(path, text)

    replace_once(
        path,
        "    val editButtonViewModel =\n"
        "        rememberViewModel(traceName = \"PaginatedGridLayout-editButtonViewModel\") {\n"
        "            editButtonViewModelFactory.create()\n"
        "        }\n",
        f"    val showEdit by rememberSystemSettingEnabled(Settings.System.QS_FOOTER_SHOW_EDIT) // {MARKER}\n"
        "\n"
        "    val editButtonViewModel =\n"
        "        rememberViewModel(traceName = \"PaginatedGridLayout-editButtonViewModel\") {\n"
        "            editButtonViewModelFactory.create()\n"
        "        }\n",
        "paginated showEdit",
    )

    replace_once(
        path,
        "        Row(Modifier.weight(1f)) {\n"
        "            Spacer(modifier = Modifier.weight(1f))\n"
        "            EditModeButton(viewModel = editButtonViewModel, isVisible = isVisible())\n"
        "        }\n",
        "        Row(Modifier.weight(1f)) {\n"
        "            Spacer(modifier = Modifier.weight(1f))\n"
        "            if (showEdit) {\n"
        "                EditModeButton(viewModel = editButtonViewModel, isVisible = isVisible())\n"
        "            }\n"
        "        }\n",
        "paginated edit gate",
    )


def patch_tile(sysui: Path) -> None:
    path = sysui / "qs/panels/ui/compose/infinitegrid/Tile.kt"
    text = read(path)
    if "uiState.state)" in text:
        write(path, text.replace("uiState.state)", "uiState.visualState)", 1))
        print(f"[qs-evo-consumers] patched {path.name}: visualState fixup")

    if already(path):
        print(f"[qs-evo-consumers] already patched {path.name}")
        return

    replace_once(
        path,
        "        val iconShapeKey = rememberQsTileIconShape()\n"
        "        val hapticsViewModel: TileHapticsViewModel =\n"
        "            rememberViewModel(traceName = \"TileHapticsViewModel\") {\n"
        "                tileHapticsViewModelFactory.create(tile)\n"
        "            }\n",
        "        val iconShapeKey = rememberQsTileIconShape()\n"
        f"        val animationStyle = rememberQSTileAnimationStyle() // {MARKER}\n"
        "        val hapticsEnabled = rememberTileHaptic() && !Flags.msdlFeedback()\n"
        "        val hapticsViewModel: TileHapticsViewModel =\n"
        "            rememberViewModel(traceName = \"TileHapticsViewModel\") {\n"
        "                tileHapticsViewModelFactory.create(tile)\n"
        "            }\n",
        "tile haptic gate",
    )

    text = read(path)
    text = text.replace(
        "hapticsViewModel.setTileInteractionState(",
        "if (hapticsEnabled) hapticsViewModel.setTileInteractionState(",
    )
    text = text.replace(
        "                hapticsViewModel = hapticsViewModel,\n"
        "                modifier =\n"
        "                    modifier\n"
        "                        .then(surfaceRevealModifier)\n",
        "                hapticsViewModel = if (hapticsEnabled) hapticsViewModel else null,\n"
        "                modifier =\n"
        "                    modifier\n"
        "                        .then(surfaceRevealModifier)\n",
        1,
    )
    write(path, text)
    print(f"[qs-evo-consumers] patched {path.name}: haptic call sites")

    replace_once(
        path,
        "                        .sysuiResTag(\"tile_expandable\")\n"
        "                        .fillMaxWidth()\n"
        "                        .then( // AuroraOS: Infinity tile colors\n",
        "                        .sysuiResTag(\"tile_expandable\")\n"
        "                        .fillMaxWidth()\n"
        f"                        .tileToggleAnimation(animationStyle, uiState.visualState) // {MARKER}\n"
        "                        .then( // AuroraOS: Infinity tile colors\n",
        "tile toggle animation",
    )


def patch_brightness_slider_haptic(sysui: Path) -> None:
    path = sysui / "qs/panels/ui/compose/MaterialVerticalBrightnessSlider.kt"
    if not path.is_file():
        print(f"[qs-evo-consumers] skip {path.name} (not present)")
        return
    if MARKER in read(path):
        print(f"[qs-evo-consumers] already patched {path.name}")
        return
    replace_once(
        path,
        "import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberTileHaptic\n",
        "import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberBrightnessSliderHaptic\n",
        "brightness haptic import",
    )
    replace_once(
        path,
        "    val hapticEnabled = rememberTileHaptic()\n",
        f"    val hapticEnabled = rememberBrightnessSliderHaptic() // {MARKER}\n",
        "brightness haptic key",
    )


def main() -> None:
    if len(sys.argv) != 2:
        die(f"usage: {sys.argv[0]} <frameworks/base>")
    fb = Path(sys.argv[1])
    sysui = fb / "packages/SystemUI/src/com/android/systemui"
    sysui_root = fb / "packages/SystemUI"
    if not sysui.is_dir():
        die(f"missing {sysui}")
    patch_footer_actions(sysui_root)
    patch_toolbar(sysui)
    patch_paginated_grid(sysui)
    patch_tile(sysui)
    patch_brightness_slider_haptic(sysui)


if __name__ == "__main__":
    main()
