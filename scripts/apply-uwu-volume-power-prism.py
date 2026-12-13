#!/usr/bin/env python3
"""Replay the Aurora Multi-Style Volume Panel (PenguinOS) + Customizable Power Menu (RisingOS) + Prism stack.

Usage:
  python3 scripts/apply-uwu-volume-power-prism.py check [--require-applied] [--source-dir PATH]
  python3 scripts/apply-uwu-volume-power-prism.py apply [--source-dir PATH]
"""
import argparse
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
TRUTH = ROOT / "vendor/auroraos/volume-power-prism"
PATCH = ROOT / "patches/uwu/volume-power-prism/frameworks-base-volume-power.patch"

PRISM_SYNC_FILES = [
    (
        "vendor/auroraos/prism-engine/prism-runtime/src/main/kotlin/org/prismengine/runtime/SystemContracts.kt",
        "external/aurora-prism-engine/prism-runtime/src/main/kotlin/org/prismengine/runtime/SystemContracts.kt",
    ),
    (
        "vendor/auroraos/prism-studio/prism-system-bridge/src/main/kotlin/org/prismengine/bridge/PrismSystemBridge.kt",
        "external/aurora-prism-studio/prism-system-bridge/src/main/kotlin/org/prismengine/bridge/PrismSystemBridge.kt",
    ),
    (
        "vendor/auroraos/prism-studio/prism-studio/src/main/kotlin/org/prismengine/studio/StudioModel.kt",
        "external/aurora-prism-studio/prism-studio/src/main/kotlin/org/prismengine/studio/StudioModel.kt",
    ),
    (
        "vendor/auroraos/prism-studio/prism-studio/src/main/kotlin/org/prismengine/studio/StudioActivity.kt",
        "external/aurora-prism-studio/prism-studio/src/main/kotlin/org/prismengine/studio/StudioActivity.kt",
    ),
]

REQUIRED_TARGETS = [
    "frameworks/base/packages/SystemUI/src/com/android/systemui/volume/VolumePanelLook.kt",
    "frameworks/base/packages/SystemUI/src/com/android/systemui/volume/VolumePanelStyle.kt",
    "frameworks/base/packages/SystemUI/src/com/android/systemui/volume/StyledVolumePanelLook.kt",
    "frameworks/base/packages/SystemUI/src/com/android/systemui/volume/dialog/domain/interactor/VolumeDialogExpansionInteractor.kt",
    "frameworks/base/packages/SystemUI/src/com/android/systemui/volume/dialog/sliders/ui/VolumePanelSlider.kt",
    "frameworks/base/packages/SystemUI/src/com/android/systemui/globalactions/compose/AuroraPowerMenuConfig.kt",
    "frameworks/base/packages/SystemUI/src/com/android/systemui/globalactions/compose/AuroraPowerMenuComposeDialog.kt",
    "packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/volumepanel/VolumePanelSettingsActivity.kt",
    "packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/powermenu/PowerMenuSettingsActivity.kt",
]


def copy_tree(src_root: Path, dst_root: Path) -> int:
    count = 0
    for src in src_root.rglob("*"):
        if not src.is_file():
            continue
        rel = src.relative_to(src_root)
        dst = dst_root / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        count += 1
    return count


def check_applied(source_dir: Path) -> bool:
    for rel in REQUIRED_TARGETS:
        if not (source_dir / rel).is_file():
            return False
    res = subprocess.run(
        ["git", "-C", str(source_dir / "frameworks/base"), "apply", "--reverse", "--check", str(PATCH)],
        capture_output=True,
    )
    if res.returncode != 0:
        return False
    manifest = (source_dir / "packages/apps/uwuSettingsExt/AndroidManifest.xml").read_text()
    if "VolumePanelSettingsActivity" not in manifest or "PowerMenuSettingsActivity" not in manifest:
        return False
    return True


def apply(source_dir: Path) -> None:
    if not TRUTH.is_dir() or not PATCH.is_file():
        raise SystemExit(f"Missing truth source or patch: {TRUTH} / {PATCH}")
    n1 = copy_tree(TRUTH / "systemui", source_dir / "frameworks/base/packages/SystemUI")
    n2 = copy_tree(TRUTH / "uwuSettingsExt", source_dir / "packages/apps/uwuSettingsExt")
    for src_rel, dst_rel in PRISM_SYNC_FILES:
        src = ROOT / src_rel
        dst = source_dir / dst_rel
        if src.is_file() and dst.parent.is_dir():
            shutil.copy2(src, dst)
    fw = source_dir / "frameworks/base"
    rev = subprocess.run(["git", "-C", str(fw), "apply", "--reverse", "--check", str(PATCH)], capture_output=True)
    if rev.returncode != 0:
        subprocess.run(["git", "-C", str(fw), "apply", str(PATCH)], check=True)
    print(f"[volume-power-prism] applied ({n1} SystemUI files, {n2} uwuSettingsExt files)")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["check", "apply"])
    parser.add_argument("--source-dir", type=Path, default=ROOT / "source")
    parser.add_argument("--require-applied", action="store_true")
    args = parser.parse_args()
    if args.action == "apply":
        apply(args.source_dir)
        return 0
    applied = check_applied(args.source_dir)
    print(f"[volume-power-prism] applied={applied}")
    if args.require_applied and not applied:
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
