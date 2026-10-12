#!/usr/bin/env python3
"""Wire InfinityX QS module row into Voltage QSFragmentCompose.

MARKER: AuroraOS: Infinity QS modules
Does not overlay the full Infinity dump — only Compose integration.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: Infinity QS modules"


def die(msg: str) -> None:
    raise SystemExit(msg)


def main() -> None:
    if len(sys.argv) != 2:
        die(f"usage: {sys.argv[0]} <frameworks/base>")
    fb = Path(sys.argv[1])
    path = (
        fb
        / "packages/SystemUI/src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt"
    )
    if not path.is_file():
        die(f"missing {path}")
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[qs-style] already patched {path.name} ({MARKER})")
        return

    # --- imports ---
    imports = (
        "import com.android.systemui.qs.panels.ui.compose.INFINITY_QS_STYLE_INFINITY_X\n"
        "import com.android.systemui.qs.panels.ui.compose.INFINITY_QS_STYLE_OXYGENOS\n"
        "import com.android.systemui.qs.panels.ui.compose.INFINITY_QS_STYLE_STOCK\n"
        "import com.android.systemui.qs.panels.ui.compose.InfinityQSModule\n"
        "import com.android.systemui.qs.panels.ui.compose.rememberInfinityQsStyle\n"
        f"// {MARKER}\n"
    )
    anchor = "import com.android.systemui.qs.panels.ui.compose.QuickQuickSettings\n"
    if anchor not in text:
        die(f"{path.name}: QuickQuickSettings import anchor not found")
    text = text.replace(anchor, anchor + imports, 1)

    # --- QQS: hide stock media on Infinity presets; pass infinityModule ---
    old_qqs = (
        "                    } else if (!useAxQs) {\n"
        "                    Box(\n"
        "                        modifier =\n"
        "                            Modifier.collapseExpandSemanticAction(\n"
        "                                    stringResource(\n"
        "                                        id = R.string.accessibility_quick_settings_expand\n"
        "                                    )\n"
        "                                )\n"
        "                                .padding(horizontal = qsHorizontalMargin())\n"
        "                    ) {\n"
        "                        QuickQuickSettingsLayout(\n"
        "                            brightness = BrightnessSlider,\n"
        "                            tiles = Tiles,\n"
        "                            media = Media,\n"
        "                            mediaInRow = viewModel.qqsMediaInRow,\n"
        "                        )\n"
        "                    }\n"
        "                    }\n"
    )
    new_qqs = (
        "                    } else if (!useAxQs) {\n"
        f"                    // {MARKER}\n"
        "                    val infinityFramework = rememberPlasmaQsFramework() == 1\n"
        "                    val qsStyle = if (infinityFramework) rememberInfinityQsStyle() else INFINITY_QS_STYLE_STOCK\n"
        "                    val showInfinityQqsModule =\n"
        "                        infinityFramework &&\n"
        "                            (qsStyle == INFINITY_QS_STYLE_INFINITY_X ||\n"
        "                                qsStyle == INFINITY_QS_STYLE_OXYGENOS)\n"
        "                    val stockMedia: @Composable () -> Unit =\n"
        "                        if (qsStyle == INFINITY_QS_STYLE_STOCK) Media else ({})\n"
        "                    Box(\n"
        "                        modifier =\n"
        "                            Modifier.collapseExpandSemanticAction(\n"
        "                                    stringResource(\n"
        "                                        id = R.string.accessibility_quick_settings_expand\n"
        "                                    )\n"
        "                                )\n"
        "                                .padding(horizontal = qsHorizontalMargin())\n"
        "                    ) {\n"
        "                        QuickQuickSettingsLayout(\n"
        "                            brightness = BrightnessSlider,\n"
        "                            tiles = Tiles,\n"
        "                            media = stockMedia,\n"
        "                            mediaInRow = viewModel.qqsMediaInRow,\n"
        "                            infinityModule = {\n"
        "                                if (showInfinityQqsModule) {\n"
        "                                    Element(\n"
        "                                        Elements.InfinityModule,\n"
        "                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),\n"
        "                                    ) {\n"
        "                                        InfinityQSModule(\n"
        "                                            style = qsStyle,\n"
        "                                            animatedVisibility = false,\n"
        "                                            modifier = Modifier.fillMaxWidth(),\n"
        "                                        )\n"
        "                                    }\n"
        "                                }\n"
        "                            },\n"
        "                        )\n"
        "                    }\n"
        "                    }\n"
    )
    if old_qqs not in text:
        die(f"{path.name}: QQS layout anchor not found")
    text = text.replace(old_qqs, new_qqs, 1)

    # --- Expanded QS: Infinity module above brightness ---
    old_qs = (
        "                        val containerViewModel = viewModel.containerViewModel\n"
        "                        Spacer(\n"
        "                            modifier = Modifier.height { viewModel.qqsHeaderHeight + qsExtraPadding.roundToPx() }\n"
        "                        )\n"
        "                        val BrightnessSlider: @Composable () -> Unit = {\n"
    )
    new_qs = (
        "                        val containerViewModel = viewModel.containerViewModel\n"
        "                        Spacer(\n"
        "                            modifier = Modifier.height { viewModel.qqsHeaderHeight + qsExtraPadding.roundToPx() }\n"
        "                        )\n"
        f"                        // {MARKER}\n"
        "                        val infinityFramework = rememberPlasmaQsFramework() == 1\n"
        "                        val qsStyle = if (infinityFramework) rememberInfinityQsStyle() else INFINITY_QS_STYLE_STOCK\n"
        "                        if (qsStyle != INFINITY_QS_STYLE_STOCK) {\n"
        "                            Element(\n"
        "                                Elements.InfinityModule,\n"
        "                                modifier =\n"
        "                                    Modifier.fillMaxWidth()\n"
        "                                        .padding(horizontal = qsHorizontalMargin(), vertical = 4.dp),\n"
        "                            ) {\n"
        "                                InfinityQSModule(\n"
        "                                    style = qsStyle,\n"
        "                                    animatedVisibility = false,\n"
        "                                    modifier = Modifier.fillMaxWidth(),\n"
        "                                )\n"
        "                            }\n"
        "                        }\n"
        "                        val BrightnessSlider: @Composable () -> Unit = {\n"
    )
    if old_qs not in text:
        die(f"{path.name}: expanded QS spacer/brightness anchor not found")
    text = text.replace(old_qs, new_qs, 1)

    # Hide stock media in expanded QS when Infinity preset is active
    old_media = (
        "                        val Media =\n"
        "                            @Composable {\n"
        "                                if (viewModel.qsMediaVisible) {\n"
    )
    new_media = (
        "                        val Media =\n"
        "                            @Composable {\n"
        f"                                // {MARKER}: stock media only for STOCK preset\n"
        "                                if (viewModel.qsMediaVisible && qsStyle == INFINITY_QS_STYLE_STOCK) {\n"
    )
    if old_media not in text:
        die(f"{path.name}: expanded Media anchor not found")
    text = text.replace(old_media, new_media, 1)

    # --- Layout helpers: optional infinityModule slot (QQS only, matching InfinityX) ---
    old_layout = (
        "fun QuickQuickSettingsLayout(\n"
        "    brightness: @Composable () -> Unit,\n"
        "    tiles: @Composable () -> Unit,\n"
        "    media: @Composable () -> Unit,\n"
        "    mediaInRow: Boolean,\n"
        ") {\n"
        "    val brightnessSettings = rememberQsBrightnessSettings()\n"
        "    val sliderAtTop = brightnessSettings.sliderAtTop\n"
        "    val showSlider = brightnessSettings.showSlider\n"
        "\n"
        "    Column(verticalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical))) {\n"
        "        if (showSlider == 2 && sliderAtTop) {\n"
    )
    new_layout = (
        "fun QuickQuickSettingsLayout(\n"
        "    brightness: @Composable () -> Unit,\n"
        "    tiles: @Composable () -> Unit,\n"
        "    media: @Composable () -> Unit,\n"
        "    mediaInRow: Boolean,\n"
        "    infinityModule: @Composable (() -> Unit)? = null, // AuroraOS: Infinity QS modules\n"
        ") {\n"
        "    val brightnessSettings = rememberQsBrightnessSettings()\n"
        "    val sliderAtTop = brightnessSettings.sliderAtTop\n"
        "    val showSlider = brightnessSettings.showSlider\n"
        "\n"
        "    Column(verticalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical))) {\n"
        "        infinityModule?.invoke()\n"
        "        if (showSlider == 2 && sliderAtTop) {\n"
    )
    if old_layout not in text:
        die(f"{path.name}: QuickQuickSettingsLayout signature anchor not found")
    text = text.replace(old_layout, new_layout, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[qs-style] patched {path.name}: Infinity QS module row")


if __name__ == "__main__":
    main()
