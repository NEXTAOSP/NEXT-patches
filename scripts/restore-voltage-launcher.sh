#!/usr/bin/env bash
# Restore backed-up Voltage/Plasma Launcher3 into SOURCE_DIR (disables Axion in-tree).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VOLTAGE_BACKUP="$ROOT/vendor/auroraos/launcher3/voltage-tree"
DST="$SOURCE_DIR/packages/apps/Launcher3"

if [[ ! -d "$VOLTAGE_BACKUP" ]]; then
  echo "[restore-voltage-launcher] missing backup: $VOLTAGE_BACKUP" >&2
  exit 1
fi

echo "[restore-voltage-launcher] rsync $VOLTAGE_BACKUP -> $DST"
rsync -a --delete \
  --exclude='.plasma-voltage-backup-stamp' \
  "$VOLTAGE_BACKUP/" "$DST/"
rm -f "$DST/.plasma-axion-launcher-applied" "$DST/.plasma-lunaris-launcher-applied"

# Re-enable Voltage Launcher3 overlay if previously disabled.
OVERLAY="$SOURCE_DIR/vendor/voltage/overlay/common/packages/apps/Launcher3"
DISABLED="${OVERLAY}.voltage-plasma-disabled"
if [[ ! -d "$OVERLAY" && -d "$DISABLED" ]]; then
  mv "$DISABLED" "$OVERLAY"
  echo "[restore-voltage-launcher] restored Voltage Launcher3 overlay"
fi

echo "[restore-voltage-launcher] done — set AURORA_AXION_LAUNCHER=0 before next apply-all"
