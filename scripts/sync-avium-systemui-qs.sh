#!/usr/bin/env bash
# 从 AviumUI vendor 同步 QS / Shade / Compose 面板到 vendor/auroraos/systemui（镜像，供 apply 使用）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
AVIUM_SYSUI="$ROOT/vendor/aviumui/android_frameworks_base/packages/SystemUI"
VENDOR_REL="$ROOT/vendor/auroraos/systemui/frameworks/base/packages/SystemUI"

if [[ ! -d "$AVIUM_SYSUI/src" ]]; then
  echo "[sync-avium-qs] 错误: 未找到 $AVIUM_SYSUI" >&2
  exit 1
fi

echo "[sync-avium-qs] 来源: $AVIUM_SYSUI"

SYNC_DIRS=(
  src/com/android/systemui/qs
  src/com/android/systemui/shade
  compose/features/src/com/android/systemui/qs
  compose/features/src/com/android/systemui/shade
)

SYNC_FILES=(
  src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt
  src/com/android/systemui/qs/composefragment/ui/FromQuickQuickSettingsToQuickSettings.kt
  src/com/android/systemui/qs/shared/ui/QuickSettings.kt
  src/com/android/systemui/wallpapers/ui/viewmodel/WallpaperFocalAreaViewModel.kt
)

mkdir -p "$VENDOR_REL"

for rel in "${SYNC_DIRS[@]}"; do
  src="$AVIUM_SYSUI/$rel"
  dst="$VENDOR_REL/$rel"
  if [[ ! -d "$src" ]]; then
    echo "[sync-avium-qs] 警告: 跳过缺失目录 $rel" >&2
    continue
  fi
  mkdir -p "$(dirname "$dst")"
  rsync -a --delete "$src/" "$dst/"
  echo "[sync-avium-qs] -> vendor .../${rel}/"
done

for rel in "${SYNC_FILES[@]}"; do
  src="$AVIUM_SYSUI/$rel"
  dst="$VENDOR_REL/$rel"
  if [[ ! -f "$src" ]]; then
    echo "[sync-avium-qs] 警告: 跳过缺失文件 $rel" >&2
    continue
  fi
  mkdir -p "$(dirname "$dst")"
  cp -a "$src" "$dst"
  echo "[sync-avium-qs] -> vendor .../${rel}"
done

# Avium QS 相关资源（不含 lockscreen 时钟资源，那些由 apply_avium_systemui.py 处理）
mkdir -p "$VENDOR_REL/res/values"
for f in "$AVIUM_SYSUI"/res/values/lineage_*.xml; do
  [[ -f "$f" ]] || continue
  cp -a "$f" "$VENDOR_REL/res/values/"
done

echo "[sync-avium-qs] 完成"
