#!/usr/bin/env bash
# Import InfinityX Font*/ClockFont* overlays + missing TTF families into Lunaris vendor/extras.
# Idempotent: only copies overlays/TTFs missing from extras; then re-syncs PRODUCT_PACKAGES.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
IX_THEMES="${INFINITYX_THEMES:-/home/rong/InfinityX_cerro_src/packages/overlays/Themes}"
STAGE="$ROOT/vendor/plasmaos/fonts/infinityx"
EXTRAS="$SOURCE_DIR/vendor/extras"

if [[ ! -d "$EXTRAS" ]]; then
  echo "[artistos-ix-fonts] 错误: 未找到 $EXTRAS"
  exit 1
fi

FONT_OVERLAY_SRC="$STAGE/fonts"
[[ -d "$FONT_OVERLAY_SRC" ]] || FONT_OVERLAY_SRC="$IX_THEMES/fonts"
CLOCK_OVERLAY_SRC="$STAGE/clockfonts"
[[ -d "$CLOCK_OVERLAY_SRC" ]] || CLOCK_OVERLAY_SRC="$IX_THEMES/clockfonts"
IX_FONTS="$IX_THEMES/prebuilt/product/fonts"

mkdir -p "$EXTRAS/themes/fonts" "$EXTRAS/themes/lockscreenclockfonts" "$EXTRAS/product/fonts"

copied_fonts=0
if [[ -d "$FONT_OVERLAY_SRC" ]]; then
  while IFS= read -r name; do
    [[ -d "$EXTRAS/themes/fonts/$name" ]] && continue
    [[ -d "$FONT_OVERLAY_SRC/$name" ]] || continue
    cp -a "$FONT_OVERLAY_SRC/$name" "$EXTRAS/themes/fonts/$name"
    copied_fonts=$((copied_fonts + 1))
  done < <(ls "$FONT_OVERLAY_SRC")
fi
echo "[artistos-ix-fonts] added $copied_fonts Font overlays"

copied_clock=0
if [[ -d "$CLOCK_OVERLAY_SRC" ]]; then
  while IFS= read -r name; do
    [[ -d "$EXTRAS/themes/lockscreenclockfonts/$name" ]] && continue
    [[ -d "$CLOCK_OVERLAY_SRC/$name" ]] || continue
    cp -a "$CLOCK_OVERLAY_SRC/$name" "$EXTRAS/themes/lockscreenclockfonts/$name"
    copied_clock=$((copied_clock + 1))
  done < <(ls "$CLOCK_OVERLAY_SRC")
fi
echo "[artistos-ix-fonts] added $copied_clock ClockFont overlays"

copied_ttf=0
if [[ -d "$IX_FONTS" ]]; then
  while IFS= read -r f; do
    [[ -e "$EXTRAS/product/fonts/$f" ]] && continue
    cp -a "$IX_FONTS/$f" "$EXTRAS/product/fonts/$f"
    copied_ttf=$((copied_ttf + 1))
  done < <(ls "$IX_FONTS")
fi
echo "[artistos-ix-fonts] added $copied_ttf TTF/OTF files"

python3 "$ROOT/vendor/plasmaos/fonts/patches/sync_font_product_packages.py" "$SOURCE_DIR"
echo "[artistos-ix-fonts] 完成"
