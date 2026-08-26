#!/usr/bin/env bash
# Sync missing AlphaDroid clock font overlays + .ttf into vendor/extras (best-effort).
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
EXTRAS="$SOURCE_DIR/vendor/extras"
REF="${ALPHADROID_REF:-alpha-16.2}"
BASE_URL="https://raw.githubusercontent.com/AlphaDroid-Project/vendor_addons/${REF}"
CURL=(curl -fsSL --connect-timeout 15 --max-time 120 --retry 2)

if [[ ! -d "$EXTRAS" ]]; then
  echo "[alphadroid-fonts] skip: $EXTRAS missing"
  exit 0
fi

sync_clock_overlay() {
  local name="$1"
  local dst="$EXTRAS/themes/lockscreenclockfonts/$name"
  [[ -d "$dst/Android.bp" ]] && return 0
  [[ -f "$dst/Android.bp" ]] && return 0
  echo "[alphadroid-fonts] clock overlay $name"
  mkdir -p "$dst/res/values"
  "${CURL[@]}" "$BASE_URL/themes/lockscreenclockfonts/$name/Android.bp" -o "$dst/Android.bp"
  "${CURL[@]}" "$BASE_URL/themes/lockscreenclockfonts/$name/AndroidManifest.xml" -o "$dst/AndroidManifest.xml"
  "${CURL[@]}" "$BASE_URL/themes/lockscreenclockfonts/$name/res/values/config.xml" -o "$dst/res/values/config.xml"
  "${CURL[@]}" "$BASE_URL/themes/lockscreenclockfonts/$name/res/values/strings.xml" -o "$dst/res/values/strings.xml" 2>/dev/null || true
}

for ov in \
  ClockFont3DIsometricBlackOverlay \
  ClockFont3DIsometricBoldOverlay \
  ClockFontBalticBoddenOverlay \
  ClockFontBalticCoastOverlay \
  ClockFontBalticDuneOverlay \
  ClockFontBalticStormOverlay \
  ClockFontCafe24DecoshadowOverlay \
  ClockFontFortaOverlay \
  ClockFontMXWasgardOverlay \
  ClockFontMuseoModernoOverlay \
  ClockFontNeptunCATOverlay \
  ClockFontProdeltCoOverlay \
  ClockFontRubikGlitchOverlay \
  ClockFontTourneyMediumOverlay; do
  sync_clock_overlay "$ov" || echo "[alphadroid-fonts] WARN: failed $ov"
done

FONT_DIR="$EXTRAS/product/fonts"
mkdir -p "$FONT_DIR"
for font in \
  3DIsometricBlack.ttf 3DIsometricBold.ttf \
  BalticBodden.ttf BalticCoast.ttf BalticDune.ttf BalticStorm.ttf \
  Cafe24Decoshadow.ttf Forta.ttf MXWasgard.ttf MuseoModerno.ttf \
  NeptunCAT.ttf ProdeltCo.ttf RubikGlitch.ttf TourneyMedium.ttf; do
  dest="$FONT_DIR/$font"
  [[ -f "$dest" && -s "$dest" ]] && continue
  if "${CURL[@]}" "$BASE_URL/product/fonts/$font" -o "$dest" 2>/dev/null; then
    echo "[alphadroid-fonts] -> product/fonts/$font"
  fi
done

echo "[alphadroid-fonts] done"
