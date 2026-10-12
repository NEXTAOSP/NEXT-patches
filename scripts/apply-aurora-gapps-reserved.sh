#!/usr/bin/env bash
# Extra reserved space in cerro dynamic partitions for recovery GApps.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
BOARD="$SOURCE_DIR/device/nubia/cerro/BoardConfig.mk"
SNIP="$ROOT/devices/nubia/cerro/aurora_gapps_reserved.mk"

if [[ ! -f "$BOARD" ]]; then
  echo "[gapps-reserved] skip: missing $BOARD"
  exit 0
fi
python3 "$ROOT/vendor/auroraos/device/cerro-opt/patches/patch_cerro_gapps_reserved.py" "$BOARD" "$SNIP"
