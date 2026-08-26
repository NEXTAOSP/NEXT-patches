#!/usr/bin/env bash
# Lunaris-style long-press menu on upstream Voltage Launcher3 (desktop unchanged).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
DST="$SOURCE_DIR/packages/apps/Launcher3"
STAMP="$DST/.plasma-voltage-launcher-popup-applied"

if [[ ! -d "$DST" ]]; then
  echo "[plasma-voltage-launcher-popup] error: no $DST" >&2
  exit 1
fi

if [[ -f "$DST/.plasma-lunaris-launcher-applied" ]]; then
  echo "[plasma-voltage-launcher-popup] Lunaris full-tree detected; restoring Voltage Launcher3..."
  bash "$ROOT/scripts/restore-voltage-launcher3.sh"
fi

python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_plasma_lunaris_popup.py" \
  "$SOURCE_DIR" --skip-voltage-overlay

date -Iseconds >"$STAMP"
echo "[plasma-voltage-launcher-popup] done"
