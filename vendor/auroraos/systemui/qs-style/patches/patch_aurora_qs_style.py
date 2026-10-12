#!/usr/bin/env python3
"""Voltage-native InfinityX QS panel style hooks.

Does not overlay the Lunaris/Infinity SystemUI dump. Patches Voltage Compose
QS files in place. MARKER: AuroraOS: Voltage QS panel style
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: Voltage QS panel style"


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
    print(f"[qs-style] patched {path.name}: {label}")


def patch_infinite_grid(sysui: Path) -> None:
    path = sysui / "qs/panels/ui/compose/infinitegrid/InfiniteGridLayout.kt"
    if already(path):
        print(f"[qs-style] already patched {path.name}")
        return
    replace_once(
        path,
        "        val squishiness by viewModel.squishinessViewModel.squishiness.collectAsStateWithLifecycle()\n"
        "        val scope = rememberCoroutineScope()\n",
        "        val squishiness by viewModel.squishinessViewModel.squishiness.collectAsStateWithLifecycle()\n"
        "        val scope = rememberCoroutineScope()\n"
        "        val classicStyle = rememberQsClassicStyle() // AuroraOS: Voltage QS panel style\n"
        "        val labelHide = rememberQsTileLabelHide()\n",
        "remember style",
    )
    replace_once(
        path,
        "                    iconOnly = iconTilesViewModel.isIconTile(it.tile.spec),",
        "                    iconOnly = classicStyle || labelHide || iconTilesViewModel.isIconTile(it.tile.spec),",
        "iconOnly",
    )


def patch_qqs(sysui: Path) -> None:
    path = sysui / "qs/panels/ui/compose/QuickQuickSettings.kt"
    if already(path):
        print(f"[qs-style] already patched {path.name}")
        return
    replace_once(
        path,
        "import com.android.systemui.qs.panels.ui.compose.infinitegrid.Tile\n",
        "import com.android.systemui.qs.panels.ui.compose.infinitegrid.Tile\n"
        "import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberQsClassicStyle\n"
        "import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberQsTileLabelHide\n",
        "imports",
    )
    replace_once(
        path,
        "    val columns = viewModel.columns\n"
        "    val sizedTiles = viewModel.tileViewModels\n",
        "    val columns = viewModel.columns\n"
        "    val classicStyle = rememberQsClassicStyle() // AuroraOS: Voltage QS panel style\n"
        "    val labelHide = rememberQsTileLabelHide()\n"
        "    val sizedTiles = viewModel.tileViewModels\n",
        "remember style",
    )
    replace_once(
        path,
        "                    iconOnly = it.isIcon,",
        "                    iconOnly = classicStyle || labelHide || it.isIcon,",
        "iconOnly",
    )


def patch_tile(sysui: Path) -> None:
    path = sysui / "qs/panels/ui/compose/infinitegrid/Tile.kt"
    if already(path):
        print(f"[qs-style] already patched {path.name}")
        return
    replace_once(
        path,
        "        val colors = TileDefaults.getColorForState(uiState, iconOnly)\n"
        "        val hapticsViewModel: TileHapticsViewModel =\n",
        "        val colors = TileDefaults.getColorForState(uiState, iconOnly)\n"
        "        val classicStyle = rememberQsClassicStyle() // AuroraOS: Voltage QS panel style\n"
        "        val iconShapeKey = rememberQsTileIconShape()\n"
        "        val hapticsViewModel: TileHapticsViewModel =\n",
        "remember style",
    )
    replace_once(
        path,
        "                        SmallTileContent(\n"
        "                            iconProvider = iconProvider,\n"
        "                            color = colors.icon,\n"
        "                            modifier =\n"
        "                                Modifier.align(Alignment.Center).bounceScale {\n"
        "                                    currentBounceableInfo.bounceable.iconBounceScale\n"
        "                                },\n"
        "                        )",
        "                        SmallTileContent(\n"
        "                            iconProvider = iconProvider,\n"
        "                            color = colors.icon,\n"
        "                            modifier =\n"
        "                                Modifier.align(Alignment.Center).bounceScale {\n"
        "                                    currentBounceableInfo.bounceable.iconBounceScale\n"
        "                                },\n"
        "                            clipShape =\n"
        "                                if (classicStyle) QSTileIconShapes.shapeForKey(iconShapeKey)\n"
        "                                else null,\n"
        "                        )",
        "SmallTileContent clip",
    )
    replace_once(
        path,
        "    @Composable\n"
        "    fun tileRadius(uiState: TileUiState): Dp {\n"
        "        return when (uiState.visualState) {\n"
        "            STATE_ACTIVE -> ActiveTileCornerRadius\n"
        "            STATE_INACTIVE -> InactiveTileCornerRadius\n"
        "            else -> InactiveTileCornerRadius\n"
        "        }\n"
        "    }\n",
        "    @Composable\n"
        "    fun tileRadius(uiState: TileUiState): Dp {\n"
        "        // AuroraOS: Voltage QS panel style\n"
        "        val shapeMode = rememberQsTileShape()\n"
        "        val dynamic =\n"
        "            when (uiState.visualState) {\n"
        "                STATE_ACTIVE -> ActiveTileCornerRadius\n"
        "                STATE_INACTIVE -> InactiveTileCornerRadius\n"
        "                else -> InactiveTileCornerRadius\n"
        "            }\n"
        "        return when (shapeMode) {\n"
        "            1 -> InactiveTileCornerRadius\n"
        "            2 -> ActiveTileCornerRadius\n"
        "            4 -> TileHeight / 2\n"
        "            else -> dynamic\n"
        "        }\n"
        "    }\n",
        "tileRadius",
    )


def patch_common_tile(sysui: Path) -> None:
    path = sysui / "qs/panels/ui/compose/infinitegrid/CommonTile.kt"
    if already(path):
        print(f"[qs-style] already patched {path.name}")
        return
    text = read(path)
    if "import androidx.compose.ui.graphics.Shape\n" not in text:
        old_imp = "import androidx.compose.ui.graphics.ColorProducer\n"
        if old_imp not in text:
            die(f"{path.name}: ColorProducer import not found")
        text = text.replace(old_imp, old_imp + "import androidx.compose.ui.graphics.Shape\n", 1)
        write(path, text)
    replace_once(
        path,
        "    size: @Composable () -> Dp = { CommonTileDefaults.SmallTileIconSize },\n"
        "    animateToEnd: Boolean = false,\n"
        ") {",
        "    size: @Composable () -> Dp = { CommonTileDefaults.SmallTileIconSize },\n"
        "    animateToEnd: Boolean = false,\n"
        "    clipShape: Shape? = null, // AuroraOS: Voltage QS panel style\n"
        ") {",
        "clipShape param",
    )
    replace_once(
        path,
        "    val iconModifier =\n"
        "        modifier\n"
        "            .size({ sizeValue.roundToPx() }, { sizeValue.roundToPx() })\n"
        "            .sysuiResTag(TEST_TAG_TILE_ICON)\n",
        "    val iconModifier =\n"
        "        modifier\n"
        "            .thenIf(clipShape != null) { Modifier.clip(clipShape!!) }\n"
        "            .size({ sizeValue.roundToPx() }, { sizeValue.roundToPx() })\n"
        "            .sysuiResTag(TEST_TAG_TILE_ICON)\n",
        "clip modifier",
    )


def patch_large_span_interactor(sysui: Path) -> None:
    path = sysui / "qs/panels/domain/interactor/LargeTileSpanInteractor.kt"
    if already(path):
        print(f"[qs-style] already patched {path.name}")
        return
    replace_once(
        path,
        "    val defaultTileMaxWidth: Int = repo.defaultTileMaxWidth\n"
        "}\n",
        "    val defaultTileMaxWidth: Int = repo.defaultTileMaxWidth\n"
        "\n"
        "    // AuroraOS: Voltage QS panel style\n"
        "    val classicStyle: Flow<Boolean> = repo.classicStyle\n"
        "}\n",
        "classicStyle",
    )


def patch_columns_viewmodel(sysui: Path) -> None:
    path = sysui / "qs/panels/ui/viewmodel/QSColumnsViewModel.kt"
    if already(path):
        print(f"[qs-style] already patched {path.name}")
        return
    replace_once(
        path,
        "    private val useExtraLargeTiles by\n"
        "        largeTileSpanInteractor.useExtraLargeTiles.hydratedStateOf(initialValue = false)\n"
        "\n"
        "    val largeSpan: Int\n"
        "        get() =\n"
        "            if (useExtraLargeTiles) {\n"
        "                if (columns > maxSpan) columns / 2 else columns\n"
        "            } else {\n"
        "                largeTileSpanInteractor.defaultTileMaxWidth\n"
        "            }\n",
        "    private val useExtraLargeTiles by\n"
        "        largeTileSpanInteractor.useExtraLargeTiles.hydratedStateOf(initialValue = false)\n"
        "\n"
        "    // AuroraOS: Voltage QS panel style\n"
        "    private val classicStyle by\n"
        "        largeTileSpanInteractor.classicStyle.hydratedStateOf(initialValue = false)\n"
        "\n"
        "    val largeSpan: Int\n"
        "        get() =\n"
        "            if (classicStyle) {\n"
        "                1\n"
        "            } else if (useExtraLargeTiles) {\n"
        "                if (columns > maxSpan) columns / 2 else columns\n"
        "            } else {\n"
        "                largeTileSpanInteractor.defaultTileMaxWidth\n"
        "            }\n",
        "largeSpan classic",
    )


def patch_unit_tests(sysui_root: Path) -> None:
    old = "QSColumnsRepository(mainResources, configurationRepository)"
    new = (
        "QSColumnsRepository(testCase.context, mainResources, configurationRepository)"
        " /* AuroraOS: Voltage QS panel style */"
    )
    for rel in (
        "multivalentTests/src/com/android/systemui/qs/panels/ui/viewmodel/QSColumnsViewModelTest.kt",
        "multivalentTestsForDevice/src/com/android/systemui/qs/panels/ui/viewmodel/QSColumnsViewModelTest.kt",
        "multivalentTestsForDeviceless/src/com/android/systemui/qs/panels/ui/viewmodel/QSColumnsViewModelTest.kt",
        "multivalentTests/src/com/android/systemui/qs/panels/domain/interactor/QSColumnsInteractorTest.kt",
        "multivalentTestsForDevice/src/com/android/systemui/qs/panels/domain/interactor/QSColumnsInteractorTest.kt",
        "multivalentTestsForDeviceless/src/com/android/systemui/qs/panels/domain/interactor/QSColumnsInteractorTest.kt",
    ):
        path = sysui_root / rel
        if not path.is_file():
            continue
        text = read(path)
        if MARKER in text or "testCase.context, mainResources" in text:
            print(f"[qs-style] already patched {path.name}")
            continue
        if old not in text:
            print(f"[qs-style] WARN skip {path.name}: constructor anchor not found")
            continue
        write(path, text.replace(old, new, 1))
        print(f"[qs-style] patched {path.name}: constructor")


def patch_kosmos(sysui_root: Path) -> None:
    tests = sysui_root / "tests/utils/src/com/android/systemui"
    cols = tests / "qs/panels/data/repository/QSColumnsRepositoryKosmos.kt"
    if cols.is_file() and MARKER not in read(cols):
        replace_once(
            cols,
            "import android.content.res.mainResources\n"
            "import com.android.systemui.common.ui.data.repository.configurationRepository\n"
            "import com.android.systemui.kosmos.Kosmos\n"
            "\n"
            "var Kosmos.qsColumnsRepository by\n"
            "    Kosmos.Fixture { QSColumnsRepository(mainResources, configurationRepository) }\n",
            "import android.content.res.mainResources\n"
            "import com.android.systemui.common.ui.data.repository.configurationRepository\n"
            "import com.android.systemui.kosmos.Kosmos\n"
            "import com.android.systemui.kosmos.testCase\n"
            "\n"
            "var Kosmos.qsColumnsRepository by\n"
            "    Kosmos.Fixture {\n"
            "        // AuroraOS: Voltage QS panel style\n"
            "        QSColumnsRepository(testCase.context, mainResources, configurationRepository)\n"
            "    }\n",
            "QSColumns Kosmos",
        )
    elif cols.is_file():
        print(f"[qs-style] already patched {cols.name}")

    qqs = tests / "qs/panels/data/repository/QuickQuickSettingsRowRepositoryKosmos.kt"
    if qqs.is_file() and MARKER not in read(qqs):
        replace_once(
            qqs,
            "        QuickQuickSettingsRowRepository(testCase.context.resources, configurationRepository)\n",
            "        // AuroraOS: Voltage QS panel style\n"
            "        QuickQuickSettingsRowRepository(\n"
            "            testCase.context,\n"
            "            testCase.context.resources,\n"
            "            configurationRepository,\n"
            "        )\n",
            "QQS rows Kosmos",
        )
    elif qqs.is_file():
        print(f"[qs-style] already patched {qqs.name}")

    span = tests / "qs/panels/data/repository/LargeTileSpanRepositoryKosmos.kt"
    if span.is_file() and MARKER not in read(span):
        text = read(span)
        if "import com.android.systemui.kosmos.testCase\n" not in text:
            old = "import com.android.systemui.kosmos.Kosmos\n"
            if old not in text:
                die(f"{span.name}: Kosmos import not found")
            text = text.replace(old, old + "import com.android.systemui.kosmos.testCase\n", 1)
            write(span, text)
        replace_once(
            span,
            "val Kosmos.largeTileSpanRepository by\n"
            "    Kosmos.Fixture { LargeTileSpanRepository(mainResources, configurationRepository) }\n",
            "val Kosmos.largeTileSpanRepository by\n"
            "    Kosmos.Fixture {\n"
            "        // AuroraOS: Voltage QS panel style\n"
            "        LargeTileSpanRepository(testCase.context, mainResources, configurationRepository)\n"
            "    }\n",
            "LargeTileSpan Kosmos",
        )
    elif span.is_file():
        print(f"[qs-style] already patched {span.name}")


def main() -> None:
    if len(sys.argv) != 2:
        die(f"usage: {sys.argv[0]} <frameworks/base>")
    fb = Path(sys.argv[1])
    sysui = fb / "packages/SystemUI/src/com/android/systemui"
    sysui_root = fb / "packages/SystemUI"
    if not sysui.is_dir():
        die(f"missing {sysui}")
    patch_infinite_grid(sysui)
    patch_qqs(sysui)
    patch_tile(sysui)
    patch_common_tile(sysui)
    patch_large_span_interactor(sysui)
    patch_columns_viewmodel(sysui)
    patch_kosmos(sysui_root)
    patch_unit_tests(sysui_root)


if __name__ == "__main__":
    main()
