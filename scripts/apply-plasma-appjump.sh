#!/usr/bin/env bash
# 从 uwuaosp 刷新 vendor/plasmaos/appjump/upstream 并写入 source/
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
UWUAOSP_ROOT="${UWUAOSP_ROOT:-/home/rong/uwuaosp}"
UWU="$UWUAOSP_ROOT/frameworks/base"
DST="$ROOT/vendor/plasmaos/appjump/upstream/frameworks/base"

if [[ ! -f "$UWU/core/java/com/android/internal/app/AppJumpPromptActivity.java" ]]; then
  echo "[appjump] 错误: uwuaosp 源树不存在: $UWUAOSP_ROOT" >&2
  exit 1
fi
if [[ ! -d "$SOURCE_DIR/frameworks/base" ]]; then
  echo "[appjump] 错误: 缺少 $SOURCE_DIR/frameworks/base（源码树不完整）" >&2
  echo "[appjump] 修复: cd $SOURCE_DIR && repo sync frameworks/base -j4" >&2
  echo "[appjump] 或: bash $ROOT/scripts/restore-lunaris-after-uwu.sh" >&2
  exit 1
fi

echo "[appjump] 刷新 vendor 上游文件..."
install -D "$UWU/core/java/com/android/internal/app/AppJumpPromptActivity.java" \
  "$DST/core/java/com/android/internal/app/AppJumpPromptActivity.java"
install -D "$UWU/services/core/java/com/android/server/wm/AppJumpBlockPolicy.java" \
  "$DST/services/core/java/com/android/server/wm/AppJumpBlockPolicy.java"
install -D "$UWU/core/res/res/layout/app_jump_prompt_dialog.xml" \
  "$DST/core/res/res/layout/app_jump_prompt_dialog.xml"
for d in single top middle bottom; do
  install -D "$UWU/core/res/res/drawable/app_jump_action_background_${d}.xml" \
    "$DST/core/res/res/drawable/app_jump_action_background_${d}.xml"
done
for f in uwu_strings.xml uwu_symbols.xml uwu_dimens.xml; do
  install -D "$UWU/core/res/res/values/$f" "$DST/core/res/res/values/$f"
done
install -D "$UWU/core/res/res/values-zh-rCN/uwu_strings.xml" \
  "$DST/core/res/res/values-zh-rCN/uwu_strings.xml"

python3 "$ROOT/vendor/plasmaos/appjump/integrate_appjump.py" "$SOURCE_DIR"
echo "[appjump] 完成。"
