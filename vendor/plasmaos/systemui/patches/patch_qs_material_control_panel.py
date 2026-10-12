#!/usr/bin/env python3
"""Wire EvolutionX MaterialControlPanel (vertical brightness/volume) into Compose QS."""
from __future__ import annotations

import re
import shutil
import sys
from pathlib import Path

MARKER = "PlasmaOS: EvoX MaterialControlPanel"
ROOT = Path(__file__).resolve().parents[1]
VENDOR_SYSUI = ROOT / "frameworks/base/packages/SystemUI"
COMPOSE_REL = Path("src/com/android/systemui/qs/panels/ui/compose")
MATERIAL_FILES = [
    "MaterialControlPanel.kt",
    "MaterialVerticalBrightnessSlider.kt",
    "MaterialVerticalVolumeSlider.kt",
    "MaterialMusicPlayer.kt",
    "IosMusicPlayer.kt",
    "MaterialBrightnessExpandedPopup.kt",
    "SharedMediaState.kt",
]


def copy_material_sources(systemui: Path) -> None:
    dst = systemui / COMPOSE_REL
    dst.mkdir(parents=True, exist_ok=True)
    for name in MATERIAL_FILES:
        src = VENDOR_SYSUI / COMPOSE_REL / name
        if not src.is_file():
            raise SystemExit(f"missing vendor {src}")
        shutil.copy2(src, dst / name)
    haptic_src = VENDOR_SYSUI / COMPOSE_REL / "infinitegrid" / "TileHaptic.kt"
    haptic_dst = dst / "infinitegrid" / "TileHaptic.kt"
    if haptic_src.is_file():
        haptic_dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(haptic_src, haptic_dst)
    track_src = (
        VENDOR_SYSUI
        / "src/com/android/systemui/volume/dialog/sliders/ui/compose/VolumeDialogSliderTrack.kt"
    )
    track_dst = (
        systemui
        / "src/com/android/systemui/volume/dialog/sliders/ui/compose/VolumeDialogSliderTrack.kt"
    )
    if track_src.is_file():
        track_dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(track_src, track_dst)
    print("[plasma-qs-material] copied MaterialControlPanel stack")


def ensure_qs_show_media_player(settings_java: Path) -> None:
    text = settings_java.read_text(encoding="utf-8")
    if "QS_SHOW_MEDIA_PLAYER" in text:
        print("[plasma-qs-material] Settings.Secure.QS_SHOW_MEDIA_PLAYER already present")
        return
    anchor = (
        '        /** @hide AuroraOS AlphaDroid */\n'
        '        public static final String MEDIA_SQUIGGLE_ANIMATION = "media_squiggle_animation";\n'
    )
    block = (
        anchor
        + "\n"
        + "        /**\n"
        + "         * Whether to show the stock QS media player (0=never, other=show).\n"
        + "         * MaterialControlPanel forces this to 0 while the Evo widget panel is enabled.\n"
        + "         * @hide\n"
        + "         */\n"
        + '        public static final String QS_SHOW_MEDIA_PLAYER = "qs_show_media_player";\n'
    )
    if anchor not in text:
        raise SystemExit(f"{settings_java}: MEDIA_SQUIGGLE_ANIMATION anchor missing")
    settings_java.write_text(text.replace(anchor, block, 1), encoding="utf-8")
    print("[plasma-qs-material] injected Settings.Secure.QS_SHOW_MEDIA_PLAYER")


def patch_quicksettings_elements(systemui: Path) -> None:
    path = systemui / "src/com/android/systemui/qs/shared/ui/QuickSettings.kt"
    text = path.read_text(encoding="utf-8")
    if "val MaterialControlPanel = ElementKey" in text:
        print("[plasma-qs-material] QuickSettings ElementKey already present")
        return
    # Insert near BrightnessSlider / VolumeSlider keys
    for anchor in (
        '        val BrightnessSlider = ElementKey("BrightnessSlider")\n',
        '        val VolumeSlider = ElementKey("VolumeSlider")\n',
        '        val InfinityModule = ElementKey("InfinityModule")\n',
    ):
        if anchor in text:
            text = text.replace(
                anchor,
                anchor
                + '        val MaterialControlPanel = ElementKey("MaterialControlPanel")\n',
                1,
            )
            path.write_text(text, encoding="utf-8")
            print("[plasma-qs-material] QuickSettings ElementKey added")
            return
    raise SystemExit(f"{path}: ElementKey anchor missing")


def _strip_horizontal_volume_slot(text: str) -> str:
    """Remove prior horizontal VolumeSliderSlot wiring (not Evo style)."""
    text = re.sub(
        r"\n\s*val VolumeSliderSlot: @Composable \(\) -> Unit = \{\n"
        r"\s*Element\(Elements\.VolumeSlider, modifier = modifier\) \{\n"
        r"\s*QsComposeVolumeSlider\(viewModel\.volumeSliderViewModel\)\n"
        r"\s*\}\n"
        r"\s*\}\n",
        "\n",
        text,
    )
    text = re.sub(
        r",\n\s*volume = VolumeSliderSlot",
        "",
        text,
    )
    text = re.sub(
        r",\n\s*volume = \{ VolumeSliderSlot\(\) \}",
        "",
        text,
    )
    # Drop helper block if present
    text = re.sub(
        r"\n@Composable\n"
        r"private fun QsComposeVolumeSlider\([\s\S]*?\n\}\n"
        r"(?=\n@Composable\nprivate fun rememberQs)",
        "\n",
        text,
        count=1,
    )
    text = re.sub(
        r"\n@Composable\n"
        r"private fun rememberQsVolumeSettings\(\): QsSliderSettings \{[\s\S]*?\n\}\n",
        "\n",
        text,
        count=1,
    )
    return text


def _ensure_layout_volume_optional(text: str) -> str:
    """If layouts still require volume param from prior patch, make it optional default {}."""
    text = text.replace(
        "    volume: @Composable () -> Unit,\n    tiles: @Composable () -> Unit,\n",
        "    volume: @Composable () -> Unit = {},\n    tiles: @Composable () -> Unit,\n",
    )
    return text


def _strip_material_control_panel_calls(text: str) -> str:
    """Remove live MaterialControlPanel composition (crash/heat risk until re-validated)."""
    text = re.sub(
        r"\n\s*Element\(\n"
        r"\s*Elements\.MaterialControlPanel,\n"
        r"\s*Modifier\.fillMaxWidth\(\),\n"
        r"\s*\) \{ // PlasmaOS: EvoX MaterialControlPanel\n"
        r"\s*MaterialControlPanel\(\n"
        r"\s*modifier =\n"
        r"\s*Modifier\.fillMaxWidth\(\)\n"
        r"\s*\.padding\(horizontal = qsHorizontalMargin\(\)\),\n"
        r"\s*verticalPadding = 4\.dp,\n"
        r"\s*\)\n"
        r"\s*\}\n",
        "\n",
        text,
    )
    text = text.replace(
        "import com.android.systemui.qs.panels.ui.compose.MaterialControlPanel\n",
        "",
    )
    return text


def patch_qs_fragment_compose(systemui: Path) -> None:
    """Copy Material* sources + ElementKey, but do NOT compose MaterialControlPanel yet.

    Live wiring caused SystemUI crash-loop / thermal runaway on cerro (2026-10-10).
    Set PLASMA_QS_MATERIAL_WIRE=1 only after watch-systemui-stability PASS on a gated build.
    """
    path = systemui / "src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt"
    text = path.read_text(encoding="utf-8")

    text = _strip_horizontal_volume_slot(text)
    text = _ensure_layout_volume_optional(text)
    text = _strip_material_control_panel_calls(text)

    wire = __import__("os").environ.get("PLASMA_QS_MATERIAL_WIRE", "0") == "1"
    if wire:
        if "import com.android.systemui.qs.panels.ui.compose.MaterialControlPanel" not in text:
            for anchor in (
                "import com.android.systemui.qs.panels.ui.compose.InfinityQSModule\n",
                "import com.android.systemui.qs.panels.ui.compose.QuickQuickSettings\n",
                "import com.android.systemui.qs.shared.ui.Elements\n",
            ):
                if anchor in text:
                    text = text.replace(
                        anchor,
                        anchor
                        + "import com.android.systemui.qs.panels.ui.compose.MaterialControlPanel\n",
                        1,
                    )
                    break
            else:
                raise SystemExit(f"{path}: import anchor missing")

        panel_block = """                                // EvoX Material panel — EvolutionX QS framework only (aurora_qs_framework=3).
                                if (rememberPlasmaQsFramework() == 3) {
                                    Element(
                                        Elements.MaterialControlPanel,
                                        Modifier.fillMaxWidth(),
                                    ) { // PlasmaOS: EvoX MaterialControlPanel
                                        MaterialControlPanel(
                                            modifier =
                                                Modifier.fillMaxWidth()
                                                    .padding(horizontal = qsHorizontalMargin()),
                                            verticalPadding = 4.dp,
                                        )
                                    }
                                }
"""
        if "Elements.MaterialControlPanel" not in text:
            if "infinityModule = {" in text:
                text = text.replace(
                    "infinityModule = {",
                    "infinityModule = {\n" + panel_block + "                            ",
                    1,
                )
                parts = text.split("infinityModule = {")
                if len(parts) >= 3 and "MaterialControlPanel(" not in parts[2][:800]:
                    parts[2] = "\n" + panel_block + "                            " + parts[2]
                    text = "infinityModule = {".join(parts)
            else:
                raise SystemExit(f"{path}: infinityModule anchor missing for wire=1")
        print("[plasma-qs-material] QSFragmentCompose WIRED (PLASMA_QS_MATERIAL_WIRE=1)")
    else:
        print("[plasma-qs-material] QSFragmentCompose: MaterialControlPanel NOT wired (safe default)")

    if MARKER not in text:
        text = text.replace(
            "class QSFragmentCompose",
            f"// {MARKER}\nclass QSFragmentCompose",
            1,
        )

    text = text.replace(
        "// EvoX Material panel is AOSP-only — never stack on Infinity modules.\n"
        "                                if (!infinityFramework) {",
        "// EvoX Material panel — EvolutionX QS framework only (aurora_qs_framework=3).\n"
        "                                if (rememberPlasmaQsFramework() == 3) {",
    )
    text = text.replace(
        "// EvoX Material panel is AOSP-only — never stack on Infinity modules.\n"
        "                                    if (!infinityFramework) {",
        "// EvoX Material panel — EvolutionX QS framework only (aurora_qs_framework=3).\n"
        "                                    if (rememberPlasmaQsFramework() == 3) {",
    )
    text = re.sub(
        r"\n\s*// EvoX Material panel — EvolutionX QS framework only[^\n]*\n"
        r"\s*if \(rememberPlasmaQsFramework\(\) == 3\) \{\n"
        r"\s*\}\n",
        "\n",
        text,
    )

    path.write_text(text, encoding="utf-8")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    systemui = source / "frameworks/base/packages/SystemUI"
    if not systemui.is_dir():
        raise SystemExit(f"missing {systemui}")
    copy_material_sources(systemui)
    ensure_qs_show_media_player(source / "frameworks/base/core/java/android/provider/Settings.java")
    patch_quicksettings_elements(systemui)
    patch_qs_fragment_compose(systemui)
    print("[plasma-qs-material] done")


if __name__ == "__main__":
    main()
