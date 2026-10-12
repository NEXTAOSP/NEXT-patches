#!/usr/bin/env bash
# InfinityX depth wallpaper (Settings + SystemUI) replacing Avium DepthWallpaperHelper flow.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VENDOR="$ROOT/vendor/auroraos/infinity"
SING="$SOURCE_DIR/packages/apps/Settings/Singularity"
SYSUI="$SOURCE_DIR/frameworks/base/packages/SystemUI"
AVIUM_DEPTH="$SYSUI/src/org/avium/systemui/depthwallpaper"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[plasma-ix-depth] 错误: 源码未就绪: $SOURCE_DIR" >&2
  exit 1
fi

if [[ ! -d "$SING" ]]; then
  echo "[plasma-ix-depth] 跳过: 无 Settings/Singularity（Voltage 非 Lunaris 基线）"
  exit 0
fi

echo "[plasma-ix-depth] Settings: InfinityX WallpaperDepth + XML"
mkdir -p "$SING/src/org/lunaris/settings/fragments/lockscreen"
mkdir -p "$SING/res/xml" "$SING/res/values" "$SING/res/values-zh-rCN"
cp -a "$VENDOR/depth/WallpaperDepth.kt" "$SING/src/org/lunaris/settings/fragments/lockscreen/WallpaperDepth.kt"
cp -a "$VENDOR/depth/wallpaper_depth.xml" "$SING/res/xml/wallpaper_depth.xml"
rm -f "$SING/src/org/lunaris/settings/fragments/lockscreen/WallpaperDepth.java"

if [[ -f "$VENDOR/depth/res/values/infinity_depth_strings.xml" ]]; then
  cp -a "$VENDOR/depth/res/values/infinity_depth_strings.xml" "$SING/res/values/infinity_depth_strings.xml"
fi
if [[ -f "$VENDOR/depth/res/values-zh-rCN/infinity_depth_strings.xml" ]]; then
  cp -a "$VENDOR/depth/res/values-zh-rCN/infinity_depth_strings.xml" \
    "$SING/res/values-zh-rCN/infinity_depth_strings.xml"
fi

echo "[plasma-ix-depth] SystemUI: keep Lunaris WallpaperDepthUtils (Settings.System depth keys; DynamicBar/Scrim API)"

if [[ -d "$AVIUM_DEPTH" ]]; then
  echo "[plasma-ix-depth] SystemUI: bridge Avium depth switch to Settings key"
  cp -a "$VENDOR/systemui/DepthWallpaperSwitch.kt" \
    "$AVIUM_DEPTH/DepthWallpaperSwitch.kt"
else
  echo "[plasma-ix-depth] 跳过 Avium DepthWallpaperSwitch（无 $AVIUM_DEPTH）"
fi

echo "[plasma-ix-depth] 完成"
