#!/usr/bin/env bash
# Avium/Axion variable-size large folders for Voltage Launcher3
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_avium_large_folders.py" "$SOURCE_DIR"
# Axion flexible folder drag-resize (L-handle + Workspace.resizeFolder)
python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_axion_folder_resize.py" "$SOURCE_DIR"
# ColorOS 17 folder open/close spring params (FolderSpringAnimatorSet)
# shellcheck source=load-plasma-patch-toggles.sh
source "$ROOT/scripts/load-plasma-patch-toggles.sh"
if patch_enabled LAUNCHER_COLOROS_FOLDER_SPRING; then
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/patch_coloros_folder_spring.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF LAUNCHER_COLOROS_FOLDER_SPRING (skip)"
fi

# ColorOS 17 app open/close spring params (RectFSpringAnim + open duration)
if patch_enabled LAUNCHER_COLOROS_APP_TRANSITION_SPRING; then
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/patch_coloros_app_transition_spring.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF LAUNCHER_COLOROS_APP_TRANSITION_SPRING (skip)"
fi

