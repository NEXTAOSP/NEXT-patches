#!/usr/bin/env python3
"""Remove leftover Infinity/Lunaris SystemUI dump files from Voltage trees.

When QS_INFINITY=0 those files must not sit in src/ — kotlinc compiles every
.kt/.java under SystemUI and they collide with Voltage 17 pods APIs.
"""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

# Relative to packages/SystemUI. Delete these leftover dump trees/files.
DUMP_RELPATHS = [
    "src/com/android/systemui/lineage",
    "src/com/android/systemui/evolution",
    "src/com/android/systemui/brightness/dagger",
    "src/com/android/systemui/brightness/data",
    "src/com/android/systemui/brightness/shared",
    "src/com/android/systemui/brightness/domain/interactor/BrightnessPolicyEnforcementInteractor.kt",
    "src/com/android/systemui/brightness/domain/interactor/ScreenBrightnessInteractor.kt",
    "src/com/android/systemui/flashlight/ui/viewmodel/FlashlightSliderViewModelLegacy.kt",
    "src/com/android/systemui/qs/customize",
    "src/com/android/systemui/qs/BuildTextView.kt",
    "src/com/android/systemui/qs/NonInterceptingScrollView.java",
    "src/com/android/systemui/qs/PagedTileLayout.java",
    "src/com/android/systemui/qs/QSAnimator.java",
    "src/com/android/systemui/qs/QSContainerImpl.java",
    "src/com/android/systemui/qs/QSContainerImplController.java",
    "src/com/android/systemui/qs/QSDetailClipper.java",
    "src/com/android/systemui/qs/QSDualTileLabel.java",
    "src/com/android/systemui/qs/QSFooter.java",
    "src/com/android/systemui/qs/QSFooterView.java",
    "src/com/android/systemui/qs/QSFooterViewController.java",
    "src/com/android/systemui/qs/QSFragmentLegacy.java",
    "src/com/android/systemui/qs/QSImpl.java",
    "src/com/android/systemui/qs/QSPanel.java",
    "src/com/android/systemui/qs/QSPanelController.java",
    "src/com/android/systemui/qs/QSPanelControllerBase.java",
    "src/com/android/systemui/qs/QSScrollLayout.java",
    "src/com/android/systemui/qs/QSSquishinessController.kt",
    "src/com/android/systemui/qs/QSTileRevealController.java",
    "src/com/android/systemui/qs/QuickQSPanel.java",
    "src/com/android/systemui/qs/QuickQSPanelController.java",
    "src/com/android/systemui/qs/QuickStatusBarHeader.java",
    "src/com/android/systemui/qs/QuickStatusBarHeaderController.java",
    "src/com/android/systemui/qs/QuickTileLayout.java",
    "src/com/android/systemui/qs/SettingObserver.java",
    "src/com/android/systemui/qs/SideLabelTileLayout.kt",
    "src/com/android/systemui/qs/TileLayout.java",
    "src/com/android/systemui/qs/dagger/QSComponent.kt",
    "src/com/android/systemui/qs/dagger/QSFragmentComponent.java",
    "src/com/android/systemui/qs/dagger/QSFragmentModule.java",
    "src/com/android/systemui/qs/dagger/QSSceneComponent.kt",
    "src/com/android/systemui/qs/dagger/QSSceneModule.kt",
    "src/com/android/systemui/qs/dagger/QSScope.java",
    "src/com/android/systemui/qs/dagger/QSScopeModule.kt",
    "src/com/android/systemui/qs/dagger/QSThemedContext.java",
    "src/com/android/systemui/qs/external/TileColorPicker.java",
    "src/com/android/systemui/qs/external/TileRequestDialog.kt",
    "src/com/android/systemui/qs/external/ui/dialog/TileRequestDialogComposeDelegate.kt",
    "src/com/android/systemui/qs/flags/NewQsUI.kt",
    # keep QSComposeFragment.kt — Voltage dagger needs it
    "src/com/android/systemui/qs/flags/QsInCompose.kt",
    "src/com/android/systemui/qs/tileimpl/ChevronImageView.kt",
    "src/com/android/systemui/qs/tileimpl/HeightOverrideable.kt",
    "src/com/android/systemui/qs/tileimpl/IgnorableChildLinearLayout.kt",
    "src/com/android/systemui/qs/tileimpl/QSIconViewImpl.java",
    "src/com/android/systemui/qs/tileimpl/QSLongPressProperties.kt",
    "src/com/android/systemui/qs/tileimpl/QSTileViewImpl.kt",
    "src/com/android/systemui/qs/tiles/CaffeineTile.java",
    "src/com/android/systemui/qs/tiles/CellularTile.java",
    "src/com/android/systemui/qs/tiles/DndTile.java",
    "src/com/android/systemui/qs/tiles/DreamTile.java",
    "src/com/android/systemui/qs/tiles/InternetTile.java",
    "src/com/android/systemui/qs/tiles/ProfilesTile.java",
    "src/com/android/systemui/qs/tiles/ReadingModeTile.java",
    "src/com/android/systemui/qs/tiles/WifiTile.java",
    "src/com/android/systemui/qs/tiles/dialog/ScreenRecordDetailsContent.kt",
    "src/com/android/systemui/qs/tiles/dialog/ScreenRecordDetailsViewModel.kt",
    "src/com/android/systemui/qs/tiles/impl/flashlight/domain/model",
    "src/com/android/systemui/qs/tiles/impl/flashlight/ui/mapper/FlashlightMapper.kt",
    "src/com/android/systemui/modes",
    "src/com/android/systemui/inputdevice/ui",
    # Keep WaveformSeekBar.kt + ic_wifi/ic_mobiledata drawables — InfinityConnectivity/Media need them
    "src/com/android/systemui/shade/ShadeDisplayAware.kt",
    "src/com/android/systemui/shade/ShadeDisplayChangeLatencyTracker.kt",
    "src/com/android/systemui/shade/ShadeExpandsOnStatusBarLongPress.kt",
    "src/com/android/systemui/shade/StatusBarLongPressGestureDetector.kt",
    "src/com/android/systemui/shade/data/repository/ShadeHeaderClockRepository.kt",
    "src/com/android/systemui/shade/domain/interactor/ShadeHeaderClockInteractor.kt",
    "src/com/android/systemui/shade/shared/flag/ShadeWindowGoesAround.kt",
    "src/com/android/systemui/wallpapers/ui/viewmodel/WallpaperFocalAreaViewModel.kt",
    "src/com/android/systemui/statusbar/policy/CustomClockViewStub.kt",
    "src/com/android/systemui/doze/DozeAodScreenOffTimeout.java",
    "src/com/android/systemui/globalactions/GlobalActionsLayoutLite.java.bak-rising",
    "res/drawable/ic_qs_autobrightness.xml",
    "res/drawable/ic_qs_locale.xml",
    "res/drawable/ic_qs_locale_pending.xml",
    "res/drawable/ic_qs_onthego.xml",
    "res/drawable/ic_qs_profiles.xml",
    "res/drawable/ic_qs_reader.xml",
    "res/drawable/ic_qs_weather.xml",
    "res/layout/qs_header_clock_chip.xml",
    "res/values/evolution_arrays.xml",
    "res/values/evolution_attrs.xml",
    "res/values/evolution_colors.xml",
    "res/values/evolution_config.xml",
    "res/values/evolution_dimens.xml",
    "res/values/evolution_strings.xml",
    "res/values/evolution_styles.xml",
    "res/values/evolution_symbols.xml",
    "res/values/lineage_config.xml",
    "res/values/lineage_dimens.xml",
    "res/values-zh-rCN/evolution_strings.xml",
]


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <packages/SystemUI>")
    root = Path(sys.argv[1])
    if not root.is_dir():
        raise SystemExit(f"missing {root}")
    n = 0
    for rel in DUMP_RELPATHS:
        path = root / rel
        if not path.exists():
            continue
        if path.is_dir():
            shutil.rmtree(path)
        else:
            path.unlink()
        print(f"[qs-style] removed leftover dump {rel}")
        n += 1
    print(f"[qs-style] leftover dump cleanup: {n} paths")


if __name__ == "__main__":
    main()
