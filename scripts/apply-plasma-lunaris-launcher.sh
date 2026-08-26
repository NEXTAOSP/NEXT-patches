#!/usr/bin/env bash
# Replace Voltage Launcher3 with Lunaris-AOSP branch 17 + PlasmaAOSP branding.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
LUNARIS="$ROOT/vendor/plasmaos/launcher3/lunaris-tree"
DST="$SOURCE_DIR/packages/apps/Launcher3"
STAMP="$DST/.plasma-lunaris-launcher-applied"

if [[ ! -d "$LUNARIS/.git" ]]; then
  echo "[plasma-lunaris-launcher] missing tree; running fetch..." >&2
  bash "$ROOT/scripts/fetch-lunaris-launcher.sh"
fi

if [[ ! -d "$DST" ]]; then
  echo "[plasma-lunaris-launcher] error: no $DST (repo sync Launcher3 first)" >&2
  exit 1
fi

REV="$(git -C "$LUNARIS" rev-parse HEAD)"
if [[ -f "$STAMP" ]] && grep -q "^$REV$" "$STAMP" 2>/dev/null; then
  echo "[plasma-lunaris-launcher] already applied @ $REV"
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_plasma_launcher_branding.py" "$DST"
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_plasma_lunaris_popup.py" "$SOURCE_DIR"
  exit 0
fi

echo "[plasma-lunaris-launcher] rsync Lunaris Launcher3 ($REV) -> $DST"
rsync -a --delete \
  --exclude='.git/' \
  --exclude='.plasma-lunaris-launcher-applied' \
  "$LUNARIS/" "$DST/"

# Voltage tree may reference resources absent in Lunaris; keep Plasma stubs.
STUB="$ROOT/vendor/plasmaos/launcher3/res/values/plasma_launcher_stubs.xml"
if [[ -f "$STUB" ]]; then
  cp -a "$STUB" "$DST/res/values/plasma_launcher_stubs.xml"
  echo "[plasma-lunaris-launcher] -> plasma_launcher_stubs.xml"
fi

python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_plasma_launcher_branding.py" "$DST"
python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_plasma_lunaris_popup.py" "$SOURCE_DIR"

# Optional Plasma extras (PSA / zh strings) — safe on Lunaris base.
if [[ -f "$ROOT/vendor/plasmaos/launcher3/patches/apply_quickspace_psa.py" ]]; then
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_quickspace_psa.py" "$SOURCE_DIR" || true
fi
mkdir -p "$DST/res/values-zh-rCN"
if [[ -f "$ROOT/vendor/plasmaos/launcher3/res/values-zh-rCN/axion_strings.xml" ]]; then
  cp -a "$ROOT/vendor/plasmaos/launcher3/res/values-zh-rCN/axion_strings.xml" \
    "$DST/res/values-zh-rCN/axion_strings.xml"
fi

echo "$REV" >"$STAMP"
echo "[plasma-lunaris-launcher] done @ $REV"
