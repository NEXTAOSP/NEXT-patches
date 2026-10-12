#!/usr/bin/env bash
# Lunaris 基线：Minecraft AE + GNU Unifont 字体 overlay 与 product 字体文件
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
FONTS="$ROOT/vendor/auroraos/fonts"

if [[ ! -d "$SOURCE_DIR/vendor/extras" ]]; then
  # Voltage / 非 Lunaris 树没有 vendor/extras；字体由 apply-aurora-system 或上游 vendor/voltage/fonts 处理
  echo "[plasma-lunaris-fonts] 跳过: 无 $SOURCE_DIR/vendor/extras（非 Lunaris 基线）"
  exit 0
fi

echo "[plasma-lunaris-fonts] 下载/校验字体..."
bash "$FONTS/fetch-fonts.sh"

FONT_DIR="$SOURCE_DIR/vendor/extras/product/fonts"
mkdir -p "$FONT_DIR"
cp -a "$FONTS/MinecraftAE.ttf" "$FONT_DIR/MinecraftAE.ttf"
cp -a "$FONTS/GNUUnifont.otf" "$FONT_DIR/GNUUnifont.otf"
rm -f "$FONT_DIR/MinecraftUnifont.otf"
echo "[plasma-lunaris-fonts] -> $FONT_DIR/MinecraftAE.ttf"
echo "[plasma-lunaris-fonts] -> $FONT_DIR/GNUUnifont.otf"

for overlay in FontMinecraftAEOverlay FontUnifontOverlay \
    FontAlphaCloudsOverlay FontAlphaFlowersOverlay FontAlphaWoodOverlay; do
  dst="$SOURCE_DIR/vendor/extras/themes/fonts/$overlay"
  rm -rf "$dst"
  cp -a "$FONTS/$overlay" "$dst"
  echo "[plasma-lunaris-fonts] -> $dst"
done
rm -rf "$SOURCE_DIR/vendor/extras/themes/fonts/FontMinecraftUnifontOverlay" \
  "$SOURCE_DIR/vendor/extras/themes/fonts/FontMinecraftOverlay"

bash "$FONTS/fetch-alphadroid-font-extras.sh"
# InfinityX Font*/ClockFont* overlays + missing product fonts (idempotent)
bash "$ROOT/scripts/apply-aurora-infinityx-fonts.sh"
python3 "$FONTS/patches/sync_font_product_packages.py" "$SOURCE_DIR"
python3 "$FONTS/patches/patch_font_controller_full_coverage.py" "$SOURCE_DIR"
python3 "$FONTS/patches/patch_settingslib_expressive_fonts.py" "$SOURCE_DIR"
python3 "$FONTS/patches/patch_notification_variable_fonts.py" "$SOURCE_DIR"
python3 "$FONTS/patches/patch_systemui_variable_fonts.py" "$SOURCE_DIR"
python3 "$FONTS/patches/patch_fonts_picker_overlay_manager.py" "$SOURCE_DIR"
python3 "$ROOT/vendor/auroraos/launcher3/patches/patch_launcher_system_fonts.py" "$SOURCE_DIR"

FC="$SOURCE_DIR/vendor/extras/product/etc/fonts_customization.xml"
python3 "$FONTS/patches/patch_fonts_customization.py" "$FC" "$FONTS/fonts_customization_plasma.xml"

CM="$SOURCE_DIR/vendor/extras/config.mk"
if grep -q 'FontMinecraftOverlay' "$CM"; then
  sed -i 's/FontMinecraftOverlay/FontMinecraftAEOverlay \\\n    FontUnifontOverlay/' "$CM"
  echo "[plasma-lunaris-fonts] patched $CM (Minecraft -> AE + Unifont)"
elif ! grep -q 'FontMinecraftAEOverlay' "$CM"; then
  sed -i 's/^\(    FontExtFontOverlay\)$/\1 \\/' "$CM"
  sed -i '/FontExtFontOverlay \\$/a\    FontMinecraftAEOverlay \\\n    FontUnifontOverlay' "$CM"
  echo "[plasma-lunaris-fonts] patched $CM"
else
  echo "[plasma-lunaris-fonts] $CM 已包含 Minecraft AE / Unifont"
fi

echo "[plasma-lunaris-fonts] 完成（Singularity 字体选择器会列出全部 Font overlay）。"
