#!/usr/bin/env bash
# 从 InfinityX_cerro_src 同步 SystemUI QS / 亮度 / 音量等到 vendor/auroraos/systemui
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
INFINITYX_SRC="${INFINITYX_SRC:-/home/rong/InfinityX_cerro_src}"
VENDOR_SYSUI="$ROOT/vendor/auroraos/systemui"
IX_SYSUI="$INFINITYX_SRC/frameworks/base/packages/SystemUI"
VENDOR_REL="$VENDOR_SYSUI/frameworks/base/packages/SystemUI"

if [[ ! -d "$IX_SYSUI/src" ]]; then
  if [[ -d "$VENDOR_REL/src/com/android/systemui/qs/panels" ]]; then
    echo "[sync-infinityx-sysui] 跳过: InfinityX 源不可用，使用已有 vendor/auroraos/systemui"
    exit 0
  fi
  echo "[sync-infinityx-sysui] 错误: 未找到 $IX_SYSUI" >&2
  exit 1
fi

echo "[sync-infinityx-sysui] 来源: $IX_SYSUI"

SYNC_DIRS=(
  src/com/android/systemui/brightness
  src/com/android/systemui/qs/panels
  src/com/android/systemui/qs/composefragment
  src/com/android/systemui/qs/ui
  src/com/android/systemui/qs/dagger
  src/com/android/systemui/qs/shared
  src/com/android/systemui/qs/tiles/impl/ringer
  src/com/android/systemui/common/ringer
  src/com/android/systemui/flashlight/ui
  src/com/android/systemui/inputdevice/ui
  src/com/android/systemui/wallet/ui
  src/com/android/systemui/volume/dialog
  compose/features/src/com/android/systemui/qs
)

SYNC_FILES=(
  src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt
  src/com/android/systemui/qs/shared/ui/QuickSettings.kt
  src/com/android/systemui/Dependency.java
  src/com/android/systemui/statusbar/util/MediaSessionTrackHelper.kt
  src/com/android/systemui/shade/ShadeHeaderController.kt
)

mkdir -p "$VENDOR_REL"

for rel in "${SYNC_DIRS[@]}"; do
  src="$IX_SYSUI/$rel"
  dst="$VENDOR_REL/$rel"
  if [[ ! -d "$src" ]]; then
    echo "[sync-infinityx-sysui] 警告: 跳过缺失目录 $rel" >&2
    continue
  fi
  mkdir -p "$(dirname "$dst")"
  rsync -a --delete "$src/" "$dst/"
  echo "[sync-infinityx-sysui] -> vendor .../${rel}/"
done

for rel in "${SYNC_FILES[@]}"; do
  src="$IX_SYSUI/$rel"
  dst="$VENDOR_REL/$rel"
  if [[ ! -f "$src" ]]; then
    echo "[sync-infinityx-sysui] 警告: 跳过缺失文件 $rel" >&2
    continue
  fi
  mkdir -p "$(dirname "$dst")"
  cp -a "$src" "$dst"
  echo "[sync-infinityx-sysui] -> vendor .../${rel}"
done

# AuroraOS 保留：UDFPS 定制
for keep in \
  src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt \
  ; do
  if [[ -f "$VENDOR_REL/$keep" ]]; then
    echo "[sync-infinityx-sysui] 保留 vendor $keep"
  fi
done

# Lunaris / hybrid 残留（InfinityX 不再使用）
OBSOLETE=(
  src/com/android/systemui/temporarydisplay/helper
  src/com/android/systemui/quicklook/ui
  src/com/android/systemui/stylus/ui
  src/com/android/systemui/smartspace/ui
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsQsCompositionLocals.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsTileColors.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AxTileStyle.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/InfinityQsStyleHelper.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/Tile.kt.infinityx
  src/com/android/systemui/qs/panels/ui/compose/MaterialBrightnessExpandedPopup.kt
  src/com/android/systemui/qs/panels/ui/compose/MaterialControlPanel.kt
  src/com/android/systemui/qs/panels/ui/compose/MaterialMusicPlayer.kt
  src/com/android/systemui/qs/panels/ui/compose/MaterialVerticalBrightnessSlider.kt
  src/com/android/systemui/qs/panels/ui/compose/MaterialVerticalVolumeSlider.kt
  src/com/android/systemui/qs/panels/ui/compose/IosMusicPlayer.kt
)
for rel in "${OBSOLETE[@]}"; do
  target="$VENDOR_REL/$rel"
  if [[ -e "$target" ]]; then
    rm -rf "$target"
    echo "[sync-infinityx-sysui] 已清理 vendor .../${rel}"
  fi
done

# InfinityX ScrimView 依赖 Lunaris ScrimUtils；勿放入 vendor
rm -f "$VENDOR_REL/src/com/android/systemui/scrim/ScrimView.java"

# QS header clock layouts reference these colors/drawables
SYNC_RES=(
  res/values/infinity_colors.xml
  res/values-night/infinity_colors.xml
  res/drawable/container_background_accent.xml
  res/drawable/time_container_background.xml
  res/xml/qs_header.xml
  res/xml/qqs_header.xml
)
for rel in "${SYNC_RES[@]}"; do
  src="$IX_SYSUI/$rel"
  dst="$VENDOR_SYSUI/$rel"
  if [[ ! -f "$src" ]]; then
    echo "[sync-infinityx-sysui] 警告: 跳过缺失资源 $rel" >&2
    continue
  fi
  mkdir -p "$(dirname "$dst")"
  cp -a "$src" "$dst"
  echo "[sync-infinityx-sysui] -> vendor .../${rel}"
done

echo "[sync-infinityx-sysui] 完成。"
