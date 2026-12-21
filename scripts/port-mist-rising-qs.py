#!/usr/bin/env python3
"""
NEXTAOSP Full QS Porting & Wiring Engine
========================================
Ports:
  1. MistOS 17 Compose QS (Ax* / Ios*, AxQsImageFill, AxExtendedBrightness,
     5 live-switching MediaSeekBarStyles, LightShaders / EdgeSweep, header weather & data usage)
  2. RisingOS QS Widgets rewritten as native Compose AxQsMixedGrid controls
     (RisingQsWidgetsMixedGrid.kt + RisingQsWidgetControllerBridge.kt)
  3. Prism Engine & Studio unified binding (AuroraQsContract + PrismQsSurfaceBridge.kt)

Usage:
  ./scripts/port-mist-rising-qs.py --root /path/to/voltage17 --refs ./refs/nextaosp-qs --dry-run
  ./scripts/port-mist-rising-qs.py --root /path/to/voltage17 --refs ./refs/nextaosp-qs --apply
  ./scripts/port-mist-rising-qs.py --root /path/to/voltage17 --refs ./refs/nextaosp-qs --verify
"""

from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import sys
from pathlib import Path

# Complete MistOS 17 standalone files copied directly from Project-Mist-OS/frameworks_base_qpr2@17.0
MIST_STAGE1_FILES = [
    "packages/SystemUI/src/com/android/systemui/qs/composefragment/ui/AxQsSceneTransitions.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/data/repository/AxMediaHistoryRepository.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/data/repository/AxQsSettingsRepository.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/shared/model/AxQsGridItem.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/shared/model/AxQsSpan.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxBrightnessSlider.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxInteractiveTileContainer.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQsControls.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQsGrid.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQsMixedGrid.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQsPanels.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQsSliderControl.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQuickSettingsHeader.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxTile.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxTileDefaults.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/IosBrightnessExpandedPopup.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/IosControlPanel.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/IosMusicPlayer.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/IosVerticalBrightnessSlider.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/IosVerticalVolumeSlider.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/edit/AxQsControlPicker.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/edit/AxQsDragAndDrop.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/edit/AxQsEditUi.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/media/AxMediaActions.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/media/AxMediaCarousel.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/media/AxMediaPanel.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/media/AxMediaPresentation.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/media/AxMediaSeekBar.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/media/AxMediaSizing.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/media/MediaOverscrollToDismiss.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/viewmodel/AxMediaViewModel.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/viewmodel/AxQsViewModel.kt",
    "packages/SystemUI/src/com/android/systemui/qs/tiles/ringer/RingerSliderInteractor.kt",
    "packages/SystemUI/src/com/android/systemui/qs/tiles/ringer/RingerSliderTileContent.kt",
    "packages/SystemUI/src/com/android/systemui/qs/tiles/ringer/RingerSliderViewModel.kt",
    "packages/SystemUI/src/com/android/systemui/shade/AxNotificationStackVisibility.kt",
    "packages/SystemUI/src/com/android/systemui/shade/AxQsShadePolicy.kt",
]

MIST_STAGE2_FILES = [
    "packages/SystemUI/src/com/android/systemui/qs/composefragment/EdgeSweep.kt",
    "packages/SystemUI/src/com/android/systemui/qs/composefragment/LightShaders.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/shared/model/AxQsImageFill.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQsImageFill.kt",
    "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxExtendedBrightness.kt",
    "packages/SystemUI/src/com/android/systemui/media/controls/shared/MediaSeekBarStyle.kt",
    "packages/SystemUI/src/com/android/systemui/media/controls/ui/composable/StyledMediaSeekBar.kt",
    "packages/SystemUI/src/com/android/systemui/media/controls/ui/compose/AndroidMediaSeekBar.kt",
    "packages/SystemUI/src/com/android/systemui/media/controls/ui/view/CosSeekBar.kt",
    "packages/SystemUI/src/com/android/systemui/media/controls/ui/view/GlowingSeekBar.kt",
    "packages/SystemUI/src/com/android/systemui/media/controls/ui/view/GradientWaveSeekBar.kt",
]

# Pinned MistOS 17 upstream commits for host-file integration (modified AOSP files)
MIST_HOST_COMMITS = [
    ("01-mist-ax-qs-core", "0c93a136086f6ade129b48b6fc72668d291c6968", "01-ax-qs-host-wiring.patch"),
    ("01-mist-ax-qs-core", "9e9f5fef2b5ac44f671c5a47f3591376b24ef326", "02-qs-header-weather.patch"),
    ("01-mist-ax-qs-core", "b0ba998057a267e34cf6b45afcf9d26e79bc9334", "03-landscape-header-offset.patch"),
    ("01-mist-ax-qs-core", "586d9f72dd22bffee353bb3dbb28b42a4fa95a52", "04-header-data-usage.patch"),
    ("01-mist-ax-qs-core", "95f5fa83264eb88b6d8eec09cd296887f166602f", "05-landscape-privacy-chip.patch"),
    ("02-mist-media-shaders-blur", "11a01a3790bbc54150e633b813c17bdf96f1ea1a", "01-platform-slider-image-fill.patch"),
    ("02-mist-media-shaders-blur", "8d7646c181d72399ad034580fb018e68cc1f3a08", "02-platform-slider-scale.patch"),
    ("02-mist-media-shaders-blur", "8995dd5477195324e98b253c6636e368e6ff23d7", "03-media-seekbar-styles.patch"),
    ("02-mist-media-shaders-blur", "4c62a57563e9c6d7b518890263bd34dc4a80f256", "04-media-controls-height.patch"),
    ("02-mist-media-shaders-blur", "dee2e145f25f59ecfa9d7f8fa0ff73adfc151300", "05-cos-light-shaders.patch"),
]

# Host files that are modified (not newly added) by the upstream commits above
MIST_MODIFIED_HOST_PATHS = [
    "core/java/android/provider/Settings.java",
    "packages/SystemUI/compose/core/src/com/android/compose/PlatformSlider.kt",
    "packages/SystemUI/res/layout/combined_qs_header.xml",
    "packages/SystemUI/res/xml/qqs_header.xml",
    "packages/SystemUI/res/xml/qs_header.xml",
    "packages/SystemUI/src/com/android/systemui/media/controls/domain/MediaDomainModule.kt",
    "packages/SystemUI/src/com/android/systemui/media/controls/ui/binder/SeekBarObserver.kt",
    "packages/SystemUI/src/com/android/systemui/media/controls/ui/controller/MediaControlPanel.java",
    "packages/SystemUI/src/com/android/systemui/media/controls/ui/view/MediaViewHolder.kt",
    "packages/SystemUI/src/com/android/systemui/media/controls/ui/view/WaveformSeekBar.kt",
    "packages/SystemUI/src/com/android/systemui/media/remedia/ui/compose/Media.kt",
    "packages/SystemUI/src/com/android/systemui/media/remedia/ui/viewmodel/MediaViewModel.kt",
    "packages/SystemUI/src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt",
    "packages/SystemUI/src/com/android/systemui/shade/QuickSettingsControllerImpl.java",
    "packages/SystemUI/src/com/android/systemui/shade/ShadeHeaderController.kt",
    "packages/SystemUI/src/com/android/systemui/statusbar/notification/stack/NotificationStackScrollLayoutController.java",
]

MARKER_RISING = "// NEXTAOSP_RISING_MIXEDGRID_WIDGETS"
MARKER_PRISM_BP = '"aurora_prism_core"'
MARKER_QS_STUDIO_MANIFEST = "org.auroraaosp.action.QS_STUDIO"


def log(tag: str, msg: str) -> None:
    print(f"[{tag}] {msg}")


def copy_file(src: Path, dst: Path, apply: bool) -> bool:
    if not src.is_file():
        log("WARN", f"Upstream file missing (skipped): {src}")
        return False
    if apply:
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        log("COPY", str(dst))
    else:
        log("PLAN", f"{src.name} -> {dst}")
    return True


def export_host_patches(mist_repo: Path, patch_base: Path, apply: bool) -> None:
    """Export targeted host-file diffs from MistOS 17 reference repo into patches/nextaosp/qs/."""
    if not (mist_repo / ".git").is_dir():
        log("WARN", f"MistOS git repo not found at {mist_repo}; skipping host patch export.")
        return
    for stage, sha, filename in MIST_HOST_COMMITS:
        out_path = patch_base / stage / filename
        cmd = ["git", "-C", str(mist_repo), "show", "--format=email", sha, "--"] + MIST_MODIFIED_HOST_PATHS
        res = subprocess.run(cmd, capture_output=True, text=True)
        if res.returncode != 0 or not res.stdout.strip():
            log("SKIP", f"No host-file hunks in {sha[:8]} ({filename})")
            continue
        if apply:
            out_path.parent.mkdir(parents=True, exist_ok=True)
            out_path.write_text(res.stdout, encoding="utf-8")
            log("EXPORT", f"{out_path} ({len(res.stdout.splitlines())} lines)")
        else:
            log("PLAN-EXPORT", f"{sha[:8]} -> {out_path}")


def wire_systemui_android_bp(fwb: Path, apply: bool) -> bool:
    bp = fwb / "packages/SystemUI/Android.bp"
    if not bp.is_file():
        log("WARN", f"SystemUI Android.bp not found at {bp}")
        return False
    text = bp.read_text(encoding="utf-8")
    if MARKER_PRISM_BP in text:
        log("OK", "SystemUI Android.bp already links aurora_prism_core")
        return True
    pattern = re.compile(r'(name:\s*"SystemUI-core"[\s\S]*?static_libs:\s*\[)')
    match = pattern.search(text)
    if not match:
        log("WARN", "Could not locate SystemUI-core static_libs in Android.bp")
        return False
    updated = text[: match.end()] + '\n        "aurora_prism_core",' + text[match.end() :]
    if apply:
        bp.write_text(updated, encoding="utf-8")
        log("WIRE", f"Added aurora_prism_core to {bp}")
    else:
        log("PLAN-WIRE", f"Add aurora_prism_core to {bp}")
    return True


def wire_ax_qs_mixed_grid(fwb: Path, apply: bool) -> bool:
    grid_kt = fwb / "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQsMixedGrid.kt"
    if not grid_kt.is_file():
        log("WARN", f"AxQsMixedGrid.kt not staged yet at {grid_kt}")
        return False
    text = grid_kt.read_text(encoding="utf-8")
    if MARKER_RISING in text:
        log("OK", "AxQsMixedGrid.kt already wired with RisingQsMixedGridSection")
        return True

    pattern = re.compile(r'(fun\s+AxQsMixedGrid\s*\([\s\S]*?\)\s*\{)')
    match = pattern.search(text)
    if not match:
        log("WARN", "Could not locate fun AxQsMixedGrid(...) entry point")
        return False
    injection = (
        f"\n    {MARKER_RISING}\n"
        f"    RisingQsMixedGridSection()\n"
    )
    updated = text[: match.end()] + injection + text[match.end() :]
    if apply:
        grid_kt.write_text(updated, encoding="utf-8")
        log("WIRE", f"Injected RisingQsMixedGridSection() into {grid_kt}")
    else:
        log("PLAN-WIRE", f"Inject RisingQsMixedGridSection() into {grid_kt}")
    return True


def wire_prism_studio(studio_root: Path, apply: bool) -> None:
    manifest = studio_root / "prism-studio/src/main/AndroidManifest.xml"
    if manifest.is_file():
        text = manifest.read_text(encoding="utf-8")
        if MARKER_QS_STUDIO_MANIFEST in text:
            log("OK", "Prism Studio AndroidManifest.xml already declares QsStudioActivity")
        else:
            needle = "</activity>"
            idx = text.rfind(needle)
            if idx != -1:
                activity_block = (
                    "\n        <activity\n"
                    '            android:name=".QsStudioActivity"\n'
                    '            android:exported="true"\n'
                    '            android:label="控制中心工坊"\n'
                    '            android:launchMode="singleTop">\n'
                    "            <intent-filter>\n"
                    '                <action android:name="org.auroraaosp.action.QS_STUDIO" />\n'
                    '                <category android:name="android.intent.category.DEFAULT" />\n'
                    "            </intent-filter>\n"
                    "        </activity>"
                )
                updated = text[: idx + len(needle)] + activity_block + text[idx + len(needle) :]
                if apply:
                    manifest.write_text(updated, encoding="utf-8")
                    log("WIRE", f"Registered QsStudioActivity in {manifest}")
                else:
                    log("PLAN-WIRE", f"Register QsStudioActivity in {manifest}")

    studio_act = studio_root / "prism-studio/src/main/kotlin/org/prismengine/studio/StudioActivity.kt"
    if studio_act.is_file():
        text = studio_act.read_text(encoding="utf-8")
        if "qsStudioAction" in text:
            log("OK", "StudioActivity.kt already exposes qsStudioAction")
        else:
            if "import org.prismengine.qs.AuroraQsContract" not in text:
                text = text.replace(
                    "import org.prismengine.lockscreen.AuroraLockscreenContract",
                    "import org.prismengine.lockscreen.AuroraLockscreenContract\nimport org.prismengine.qs.AuroraQsContract",
                )
            qs_action_block = (
                "\n    val qsStudioAction = PrismNode.Action(\n"
                '        NodeLabel("qs-studio", "控制中心工坊 · QS Studio", "MistOS 17 面板、RisingOS 混合网格小组件与 Prism 液态玻璃", "⊞"),\n'
                "        {\n"
                "            runCatching {\n"
                "                context.startActivity(AuroraQsContract.createStudioIntent())\n"
                "            }\n"
                "        },\n"
                "        liveTile = LiveTileMeta(TileSpan.Banner),\n"
                "    )\n"
            )
            text = text.replace(
                "    val diagnostic = snapshot.diagnostic",
                qs_action_block + "    val diagnostic = snapshot.diagnostic",
                1,
            )
            text = text.replace(
                "            add(lockscreenStudioAction)",
                "            add(lockscreenStudioAction)\n            add(qsStudioAction)",
                1,
            )
            if apply:
                studio_act.write_text(text, encoding="utf-8")
                log("WIRE", f"Added qsStudioAction banner in {studio_act}")
            else:
                log("PLAN-WIRE", f"Add qsStudioAction banner in {studio_act}")


def main() -> int:
    parser = argparse.ArgumentParser(description="NEXTAOSP MistOS 17 + RisingOS + Prism QS porting engine")
    parser.add_argument("--root", type=Path, required=True, help="Target VoltageOS 17 / AOSP root directory")
    parser.add_argument("--refs", type=Path, default=Path("refs/nextaosp-qs"), help="Fetched upstream refs dir")
    parser.add_argument("--prism-studio", type=Path, default=None, help="Optional path to vendor/auroraos/prism-studio")
    parser.add_argument("--export-patches", action="store_true", help="Export host-file patches from MistOS ref repo")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--dry-run", action="store_true", help="Preview actions without modifying files (default)")
    mode.add_argument("--apply", action="store_true", help="Copy files and wire hooks")
    mode.add_argument("--verify", action="store_true", help="Verify staged files and wiring")
    args = parser.parse_args()

    repo_root = Path(__file__).resolve().parent.parent
    patch_base = repo_root / "patches/nextaosp/qs"
    mist_fwb = args.refs / "mist-frameworks_base_qpr2"
    target_fwb = args.root / "frameworks/base"
    sysui_compose = target_fwb / "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose"
    sysui_frag = target_fwb / "packages/SystemUI/src/com/android/systemui/qs/composefragment"
    apply_mode = bool(args.apply)

    if args.verify:
        required = [
            sysui_compose / "AxQsMixedGrid.kt",
            sysui_compose / "AxQsImageFill.kt",
            sysui_compose / "AxExtendedBrightness.kt",
            sysui_compose / "RisingQsWidgetsMixedGrid.kt",
            sysui_compose / "RisingQsWidgetControllerBridge.kt",
            sysui_compose / "PrismQsSurfaceBridge.kt",
            sysui_frag / "EdgeSweep.kt",
            sysui_frag / "LightShaders.kt",
        ]
        missing = [p for p in required if not p.is_file()]
        if missing:
            for p in missing:
                log("MISSING", str(p))
            return 1
        log("VERIFY", f"All {len(required)} core QS Compose & Shader modules present.")
        return 0

    log("MODE", "APPLY" if apply_mode else "DRY-RUN")

    if args.export_patches:
        export_host_patches(mist_fwb, patch_base, apply=apply_mode)

    # Stage 1 & 2: Copy MistOS 17 standalone Compose QS, ImageFill, ExtendedBrightness, Shaders & MediaSeekBars
    copied = 0
    for rel in MIST_STAGE1_FILES + MIST_STAGE2_FILES:
        if copy_file(mist_fwb / rel, target_fwb / rel, apply=apply_mode):
            copied += 1
    log("MISTOS", f"Processed {copied}/{len(MIST_STAGE1_FILES) + len(MIST_STAGE2_FILES)} MistOS 17 files")

    # Stage 3 & 4: Stage RisingOS Compose MixedGrid widgets + Prism surface bridge
    for src_rel, dst_name in [
        ("03-rising-compose-widgets-mixedgrid/RisingQsWidgetsMixedGrid.kt", "RisingQsWidgetsMixedGrid.kt"),
        ("03-rising-compose-widgets-mixedgrid/RisingQsWidgetControllerBridge.kt", "RisingQsWidgetControllerBridge.kt"),
        ("04-prism-qs-binding/PrismQsSurfaceBridge.kt", "PrismQsSurfaceBridge.kt"),
    ]:
        copy_file(patch_base / src_rel, sysui_compose / dst_name, apply=apply_mode)

    # Wire SystemUI Android.bp + AxQsMixedGrid.kt
    wire_systemui_android_bp(target_fwb, apply=apply_mode)
    wire_ax_qs_mixed_grid(target_fwb, apply=apply_mode)

    # Optional: Wire Prism Studio manifest & StudioActivity entry
    studio_dir = args.prism_studio or (args.root / "vendor/auroraos/prism-studio")
    if studio_dir.is_dir():
        wire_prism_studio(studio_dir, apply=apply_mode)
    else:
        log("INFO", f"Prism Studio dir not found at {studio_dir}; skipping manifest/entry auto-wire.")

    log("DONE", "NEXTAOSP QS porting step finished.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
