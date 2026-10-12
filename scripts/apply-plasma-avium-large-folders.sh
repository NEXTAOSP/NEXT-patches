#!/usr/bin/env bash
# Avium/Axion variable-size large folders for Voltage Launcher3
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_avium_large_folders.py" "$SOURCE_DIR"
# Axion flexible folder drag-resize (L-handle + Workspace.resizeFolder)
python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_axion_folder_resize.py" "$SOURCE_DIR"
