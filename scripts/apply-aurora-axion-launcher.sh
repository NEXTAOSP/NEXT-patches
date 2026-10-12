#!/usr/bin/env bash
# Replace Voltage Launcher3 with RisingOS (Axion-feature) Launcher3 + Plasma branding.
# Backs up the previous Voltage/Plasma desktop to vendor/auroraos/launcher3/voltage-tree.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AXION="$ROOT/vendor/auroraos/launcher3/axion-tree"
VOLTAGE_BACKUP="$ROOT/vendor/auroraos/launcher3/voltage-tree"
DST="$SOURCE_DIR/packages/apps/Launcher3"
STAMP="$DST/.plasma-axion-launcher-applied"

if [[ ! -d "$AXION" ]]; then
  echo "[plasma-axion-launcher] missing tree; running fetch..." >&2
  bash "$ROOT/scripts/fetch-axion-launcher.sh"
fi

if [[ ! -d "$DST" ]]; then
  echo "[plasma-axion-launcher] error: no $DST (repo sync Launcher3 first)" >&2
  exit 1
fi

# One-shot backup of our Voltage/Plasma desktop before first Axion replace.
if [[ ! -d "$VOLTAGE_BACKUP" ]] && [[ ! -f "$DST/.plasma-axion-launcher-applied" ]]; then
  echo "[plasma-axion-launcher] backing up Voltage Launcher3 -> $VOLTAGE_BACKUP"
  mkdir -p "$(dirname "$VOLTAGE_BACKUP")"
  rsync -a --delete \
    --exclude='.git/' \
    --exclude='.plasma-axion-launcher-applied' \
    --exclude='.plasma-lunaris-launcher-applied' \
    "$DST/" "$VOLTAGE_BACKUP/"
  date -u +%Y-%m-%dT%H:%M:%SZ >"$VOLTAGE_BACKUP/.plasma-voltage-backup-stamp"
  echo "[plasma-axion-launcher] voltage backup done"
elif [[ -d "$VOLTAGE_BACKUP" ]]; then
  echo "[plasma-axion-launcher] voltage backup already present @ $VOLTAGE_BACKUP"
fi

if [[ -d "$AXION/.git" ]]; then
  REV="$(git -C "$AXION" rev-parse HEAD)"
else
  REV="$(cat "$AXION/.plasma-axion-content-rev" 2>/dev/null || echo "no-git-$(date +%s)")"
fi

if [[ -f "$STAMP" ]] && grep -q "^$REV$" "$STAMP" 2>/dev/null; then
  echo "[plasma-axion-launcher] already applied @ $REV"
  python3 "$ROOT/vendor/auroraos/launcher3/patches/apply_aurora_launcher_branding.py" "$DST" || true
  python3 "$ROOT/vendor/auroraos/launcher3/patches/disable_voltage_launcher_overlay.py" "$SOURCE_DIR"
  python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_launcher_minsdk.py" "$DST"
  python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_protolog_group.py" "$DST"
  python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_protolog_bp.py" "$DST"
  python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_aconfig_voltage_flags.py" "$DST"
  python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_voltage_framework_compat.py" "$DST"
  exit 0
fi

echo "[plasma-axion-launcher] rsync Axion/Rising Launcher3 ($REV) -> $DST"
rsync -a --delete \
  --exclude='.git/' \
  --exclude='.plasma-axion-launcher-applied' \
  --exclude='.plasma-lunaris-launcher-applied' \
  --exclude='.plasma-axion-content-rev' \
  "$AXION/" "$DST/"

# Stubs Voltage resources may still reference after partial overlays.
STUB="$ROOT/vendor/auroraos/launcher3/res/values/aurora_launcher_stubs.xml"
if [[ -f "$STUB" ]]; then
  cp -a "$STUB" "$DST/res/values/aurora_launcher_stubs.xml"
  echo "[plasma-axion-launcher] -> aurora_launcher_stubs.xml"
fi

python3 "$ROOT/vendor/auroraos/launcher3/patches/apply_aurora_launcher_branding.py" "$DST" || true
python3 "$ROOT/vendor/auroraos/launcher3/patches/disable_voltage_launcher_overlay.py" "$SOURCE_DIR"
python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_launcher_minsdk.py" "$DST"
python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_protolog_group.py" "$DST"
python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_protolog_bp.py" "$DST"
python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_aconfig_voltage_flags.py" "$DST"
python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_axion_voltage_framework_compat.py" "$DST"

if [[ -f "$ROOT/vendor/auroraos/launcher3/patches/apply_quickspace_psa.py" ]]; then
  python3 "$ROOT/vendor/auroraos/launcher3/patches/apply_quickspace_psa.py" "$SOURCE_DIR" || true
fi

mkdir -p "$DST/res/values-zh-rCN"
if [[ -f "$ROOT/vendor/auroraos/launcher3/res/values-zh-rCN/axion_strings.xml" ]]; then
  cp -a "$ROOT/vendor/auroraos/launcher3/res/values-zh-rCN/axion_strings.xml" \
    "$DST/res/values-zh-rCN/axion_strings.xml"
fi

echo "$REV" >"$STAMP"
echo "[plasma-axion-launcher] done @ $REV"
