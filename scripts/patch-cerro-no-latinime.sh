#!/usr/bin/env bash
# Skip LatinIME when cerro ships Gboard prebuilt (PRODUCT_PACKAGES_REMOVE is dead in this tree).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
TARGET="$SOURCE_DIR/vendor/lineage/config/common_mobile.mk"
MARKER="PRODUCT_USE_GBOARD"

if [[ ! -f "$TARGET" ]]; then
  echo "[patch-cerro-no-latinime] 跳过：$TARGET 不存在" >&2
  exit 0
fi

if grep -q "$MARKER" "$TARGET"; then
  echo "[patch-cerro-no-latinime] 已 patch：$TARGET"
  exit 0
fi

if grep -q "PRODUCT_USE_FCITX5" "$TARGET"; then
  sed -i 's/PRODUCT_USE_FCITX5/PRODUCT_USE_GBOARD/g' "$TARGET"
  sed -i 's/fcitx5/Gboard prebuilt/g' "$TARGET"
  echo "[patch-cerro-no-latinime] 已从 FCITX5 迁移为 GBOARD：$TARGET"
  exit 0
fi

python3 - "$TARGET" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
old = """# Apps
PRODUCT_PACKAGES += \\
    AvatarPicker \\
    LatinIME
"""
new = """# Apps
PRODUCT_PACKAGES += \\
    AvatarPicker

# AuroraOS cerro: Gboard prebuilt replaces AOSP LatinIME (PRODUCT_PACKAGES_REMOVE is unused in this tree).
ifneq ($(PRODUCT_USE_GBOARD),true)
PRODUCT_PACKAGES += \\
    LatinIME
endif
"""
if old not in text:
    raise SystemExit(f"[patch-cerro-no-latinime] ERROR: anchor not found in {path}")
path.write_text(text.replace(old, new, 1), encoding="utf-8")
print(f"[patch-cerro-no-latinime] patched {path}")
PY
