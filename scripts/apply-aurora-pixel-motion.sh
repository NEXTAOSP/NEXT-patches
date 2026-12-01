#!/usr/bin/env bash
# PixelMotionSuite Motion → Launcher3 native helpers (checklist scope 1).
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
# shellcheck source=load-plasma-patch-toggles.sh
source "$ROOT/scripts/load-plasma-patch-toggles.sh"

if ! patch_enabled LAUNCHER_PIXEL_MOTION; then
  echo "[patch-toggles] OFF LAUNCHER_PIXEL_MOTION (skip)"
  exit 0
fi

if patch_enabled LAUNCHER_COLOROS_APP_TRANSITION_SPRING; then
  echo "[pixel-motion] ERROR: LAUNCHER_PIXEL_MOTION=1 conflicts with LAUNCHER_COLOROS_APP_TRANSITION_SPRING=1" >&2
  echo "[pixel-motion] Turn ColorOS spring off in docs/plasma-patch-toggles.md before applying." >&2
  exit 1
fi

python3 "$ROOT/vendor/auroraos/launcher3/patches/apply_pixel_motion.py" "$SOURCE_DIR"
