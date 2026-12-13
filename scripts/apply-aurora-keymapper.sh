#!/usr/bin/env bash
# Aurora system-level key mapper + physical-key edge feedback.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
APP="$ROOT/vendor/auroraos/keymapper"
PATCH="$ROOT/patches/uwu/keymapper/frameworks-base-keymapper.patch"
PRODUCT_MK="$SOURCE_DIR/device/nubia/cerro/aurora_cerro.mk"
FB="$SOURCE_DIR/frameworks/base"

[[ -d "$APP" ]] || { echo "[keymapper] missing $APP" >&2; exit 1; }
[[ -d "$FB" ]] || { echo "[keymapper] source tree missing frameworks/base" >&2; exit 1; }

mkdir -p "$SOURCE_DIR/vendor/auroraos"
rm -rf "$SOURCE_DIR/vendor/auroraos/keymapper"
cp -a "$APP" "$SOURCE_DIR/vendor/auroraos/keymapper"
echo "[keymapper] app copied"

if grep -q "vendor/auroraos/keymapper/keymapper.mk" "$PRODUCT_MK"; then
  echo "[keymapper] product inherit already present"
else
  python3 - "$PRODUCT_MK" <<'PY'
import sys
from pathlib import Path
p = Path(sys.argv[1])
s = p.read_text()
anchor = "$(call inherit-product, vendor/uwu/config/common.mk)\n"
if anchor not in s:
    raise SystemExit("product anchor missing")
p.write_text(s.replace(anchor, anchor + "$(call inherit-product, vendor/auroraos/keymapper/keymapper.mk)\n", 1))
PY
  echo "[keymapper] product inherit added"
fi

if git -C "$FB" apply --reverse --check "$PATCH" >/dev/null 2>&1; then
  echo "[keymapper] frameworks patch already applied"
elif git -C "$FB" apply --check "$PATCH" >/dev/null 2>&1; then
  git -C "$FB" apply "$PATCH"
  echo "[keymapper] frameworks patch applied"
else
  echo "[keymapper] frameworks patch does not apply; update the baseline" >&2
  exit 1
fi
