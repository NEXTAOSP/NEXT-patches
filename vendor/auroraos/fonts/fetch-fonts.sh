#!/usr/bin/env bash
# 下载 AuroraOS 系统字体（不做字形合并）
#   1. MinecraftAE.ttf — 社区「Minecraft AE Pixel」全语言像素字体，或 prebuilt/ 中自备文件
#   2. GNUUnifont.otf   — GNU Unifont 官方发行版
set -euo pipefail

FONT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$FONT_DIR/../.." && pwd)"
CACHE="${FONT_DIR}/.cache"
PREBUILT="${FONT_DIR}/prebuilt"
OUT_AE="${FONT_DIR}/MinecraftAE.ttf"
OUT_UNI="${FONT_DIR}/GNUUnifont.otf"

UNIFONT_URL="${UNIFONT_URL:-https://ftpmirror.gnu.org/unifont/unifont-16.0.04/unifont-16.0.04.otf}"
FUSION_ZIP_URL="${FUSION_ZIP_URL:-https://github.com/TakWolf/fusion-pixel-font/releases/download/2026.05.07/fusion-pixel-font-12px-monospaced-ttf-v2026.05.07.zip}"
FUSION_TTF_NAME="fusion-pixel-12px-monospaced-zh_hans.ttf"

mkdir -p "$CACHE" "$PREBUILT"

if [[ -f "$ROOT/scripts/envproxy.sh" ]]; then
  # shellcheck disable=SC1091
  source "$ROOT/scripts/envproxy.sh" 2>/dev/null || true
fi

fetch() {
  local url="$1" dest="$2"
  echo "[fonts] download $(basename "$dest")"
  curl -fsSL --retry 3 -o "$dest" "$url"
}

copy_if_newer() {
  local src="$1" dst="$2"
  if [[ ! -f "$dst" ]] || [[ "$src" -nt "$dst" ]]; then
    cp -a "$src" "$dst"
  fi
}

echo "[fonts] GNU Unifont..."
if [[ ! -f "$CACHE/unifont.otf" ]]; then
  fetch "$UNIFONT_URL" "$CACHE/unifont.otf"
fi
copy_if_newer "$CACHE/unifont.otf" "$OUT_UNI"

echo "[fonts] Minecraft AE（带中文）..."
if [[ -f "$PREBUILT/MinecraftAE.ttf" ]]; then
  echo "[fonts] 使用 prebuilt/MinecraftAE.ttf"
  copy_if_newer "$PREBUILT/MinecraftAE.ttf" "$OUT_AE"
elif [[ -f "$PREBUILT/MinecraftAE.otf" ]]; then
  echo "[fonts] 使用 prebuilt/MinecraftAE.otf"
  copy_if_newer "$PREBUILT/MinecraftAE.otf" "$OUT_AE"
elif [[ -n "${MINECRAFT_AE_URL:-}" ]]; then
  fetch "$MINECRAFT_AE_URL" "$OUT_AE"
elif [[ -f "$OUT_AE" ]]; then
  echo "[fonts] 保留已有 $OUT_AE"
else
  echo "[fonts] 未找到 prebuilt/MinecraftAE.ttf，从 TakWolf/fusion-pixel-font 拉取 12px 简体像素体"
  echo "[fonts] （若你有萌研社 Minecraft AE Pixel 字体，请放入 prebuilt/MinecraftAE.ttf 后重跑）"
  if [[ ! -f "$CACHE/fusion-pixel.zip" ]]; then
    fetch "$FUSION_ZIP_URL" "$CACHE/fusion-pixel.zip"
  fi
  rm -rf "$CACHE/fusion-extract"
  mkdir -p "$CACHE/fusion-extract"
  unzip -qo "$CACHE/fusion-pixel.zip" "$FUSION_TTF_NAME" -d "$CACHE/fusion-extract"
  copy_if_newer "$CACHE/fusion-extract/$FUSION_TTF_NAME" "$OUT_AE"
fi

if [[ ! -s "$OUT_AE" ]] || [[ ! -s "$OUT_UNI" ]]; then
  echo "[fonts] 错误: 字体文件缺失或为空" >&2
  exit 1
fi

echo "[fonts] OK: $(basename "$OUT_AE") ($(stat -c%s "$OUT_AE") bytes)"
echo "[fonts] OK: $(basename "$OUT_UNI") ($(stat -c%s "$OUT_UNI") bytes)"
