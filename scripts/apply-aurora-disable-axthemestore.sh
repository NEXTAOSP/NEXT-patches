#!/usr/bin/env bash
# 禁用 AxThemeStore 进 ROM：只改 lunaris.mk，不删 repo 工程（否则 build-manifest 会失败）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
DISABLED="$ROOT/vendor/auroraos/disabled/AxThemeStore"
APP_SRC="$SOURCE_DIR/packages/apps/AxThemeStore"
LUNARIS_MK="$SOURCE_DIR/vendor/lineage/config/lunaris.mk"

mkdir -p "$ROOT/vendor/auroraos/disabled"

# 备份到 vendor（可选），但不 rm 源码树 — manifest 需要完整 git checkout
if [[ -f "$APP_SRC/Android.bp" ]] && [[ ! -f "$DISABLED/Android.bp" ]]; then
  rsync -a "$APP_SRC/" "$DISABLED/"
  echo "[disable-axthemestore] 已备份 -> $DISABLED"
fi

if [[ -f "$LUNARIS_MK" ]]; then
  if grep -q '^[[:space:]]*AxThemeStore \\' "$LUNARIS_MK"; then
    sed -i '/^[[:space:]]*AxThemeStore \\$/d' "$LUNARIS_MK"
    sed -i '/^[[:space:]]*# AxThemeStore \\.*$/d' "$LUNARIS_MK"
    echo "[disable-axthemestore] 已从 lunaris.mk 移除 AxThemeStore"
  elif grep -q 'AxThemeStore' "$LUNARIS_MK"; then
    echo "[disable-axthemestore] 警告: lunaris.mk 含 AxThemeStore 但格式未识别，请手动检查" >&2
  else
    echo "[disable-axthemestore] lunaris.mk 已禁用 AxThemeStore"
  fi
fi

echo "[disable-axthemestore] 完成。"
