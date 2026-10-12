#!/usr/bin/env bash
# 从 Evolution X 源码同步 QS 面板 / 动画 / 音量等到 vendor/auroraos/systemui
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
EVOX_SRC="${EVOX_SRC:-/home/rong/EvolutionX_src}"
VENDOR_SYSUI="$ROOT/vendor/auroraos/systemui"
EVO_SYSUI="$EVOX_SRC/frameworks/base/packages/SystemUI"
VENDOR_REL="$VENDOR_SYSUI/frameworks/base/packages/SystemUI"
FB="$SOURCE_DIR/frameworks/base"

if [[ ! -d "$EVO_SYSUI/src" ]]; then
  echo "[sync-evox-sysui] 错误: 未找到 $EVO_SYSUI" >&2
  exit 1
fi

echo "[sync-evox-sysui] 来源: $EVO_SYSUI"

SYNC_DIRS=(
  src/com/android/systemui/qs/panels
  src/com/android/systemui/qs/tiles
  src/com/android/systemui/common/ringer
  src/com/android/systemui/inputdevice/ui
  src/com/android/systemui/flashlight/ui
  src/com/android/systemui/wallet/ui
  src/com/android/systemui/lineage
  src/com/android/systemui/volume/dialog
)

SYNC_FILES=(
  src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt
  src/com/android/systemui/qs/composefragment/ui/FromQuickQuickSettingsToQuickSettings.kt
  src/com/android/systemui/qs/shared/ui/QuickSettings.kt
  src/com/android/systemui/shade/QuickSettingsControllerImpl.java
  src/com/android/systemui/shade/QQSGestureListener.kt
)

mkdir -p "$VENDOR_REL"

for rel in "${SYNC_DIRS[@]}"; do
  src="$EVO_SYSUI/$rel"
  dst="$VENDOR_REL/$rel"
  if [[ ! -d "$src" ]]; then
    echo "[sync-evox-sysui] 警告: 跳过缺失目录 $rel" >&2
    continue
  fi
  mkdir -p "$(dirname "$dst")"
  rsync -a --delete "$src/" "$dst/"
  echo "[sync-evox-sysui] -> vendor .../${rel}/"
done

for rel in "${SYNC_FILES[@]}"; do
  src="$EVO_SYSUI/$rel"
  dst="$VENDOR_REL/$rel"
  if [[ ! -f "$src" ]]; then
    echo "[sync-evox-sysui] 警告: 跳过缺失文件 $rel" >&2
    continue
  fi
  mkdir -p "$(dirname "$dst")"
  cp -a "$src" "$dst"
  echo "[sync-evox-sysui] -> vendor .../${rel}"
done

# Evolution X 资源
mkdir -p "$VENDOR_REL/res/values" "$VENDOR_REL/res/values-zh-rCN"
for f in "$EVO_SYSUI"/res/values/evolution_*.xml; do
  [[ -f "$f" ]] || continue
  cp -a "$f" "$VENDOR_REL/res/values/"
  echo "[sync-evox-sysui] -> vendor res/values/$(basename "$f")"
done
if [[ -f "$EVO_SYSUI/res/values-zh-rCN/evolution_strings.xml" ]]; then
  cp -a "$EVO_SYSUI/res/values-zh-rCN/evolution_strings.xml" \
    "$VENDOR_REL/res/values-zh-rCN/"
  echo "[sync-evox-sysui] -> vendor res/values-zh-rCN/evolution_strings.xml"
fi
mkdir -p "$VENDOR_REL/res/drawable"
for f in "$EVO_SYSUI"/res/drawable/ic_qs_*.xml; do
  [[ -f "$f" ]] || continue
  cp -a "$f" "$VENDOR_REL/res/drawable/"
done
echo "[sync-evox-sysui] -> vendor res/drawable/ic_qs_*.xml ($(ls "$VENDOR_REL"/res/drawable/ic_qs_*.xml 2>/dev/null | wc -l) files)"

# InfinityX 残留（已由 Evo MaterialControlPanel 取代）
INFINITY_OBSOLETE=(
  src/com/android/systemui/qs/panels/ui/compose/InfinityQSModule.kt
  src/com/android/systemui/qs/panels/ui/compose/InfinityQsStyle.kt
  src/com/android/systemui/qs/panels/ui/compose/InfinityBrightnessModule.kt
  src/com/android/systemui/qs/panels/ui/compose/InfinityVolumeModule.kt
  src/com/android/systemui/qs/panels/ui/compose/InfinityConnectivityModule.kt
  src/com/android/systemui/qs/panels/ui/compose/InfinityMediaPanel.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsQsCompositionLocals.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsTileColors.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AxTileStyle.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/InfinityQsStyleHelper.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/Tile.kt.infinityx
  src/com/android/systemui/qs/tiles/RefreshRateTile.java
  src/com/android/systemui/temporarydisplay/helper
  src/com/android/systemui/quicklook/ui
  src/com/android/systemui/stylus/ui
  src/com/android/systemui/smartspace/ui
)
for rel in "${INFINITY_OBSOLETE[@]}"; do
  target="$VENDOR_REL/$rel"
  if [[ -e "$target" ]]; then
    rm -rf "$target"
    echo "[sync-evox-sysui] 已清理 vendor .../${rel}"
  fi
done

rm -f "$VENDOR_REL/src/com/android/systemui/scrim/ScrimView.java"

if [[ -d "$FB/.git" ]]; then
  bash "$ROOT/scripts/restore-lunaris-systemui-build.sh"
fi

echo "[sync-evox-sysui] 完成。"
