#!/usr/bin/env bash
# uwu rsync 若未排除 .git/，会把 frameworks/base 的 Lunaris git 换成 uwuaosp，导致 repo sync / lunaris merge 失败。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
FB="$SOURCE_DIR/frameworks/base"

if [[ ! -d "$SOURCE_DIR/.repo" ]]; then
  echo "[repair-fb] 错误: 未找到 repo 树 $SOURCE_DIR" >&2
  exit 1
fi

remote=""
if [[ -f "$FB/.git/config" ]]; then
  remote=$(git -C "$FB" remote get-url origin 2>/dev/null || true)
elif [[ -e "$FB/.git" ]]; then
  remote=$(git -C "$FB" remote get-url origin 2>/dev/null || true)
fi

if [[ -n "$remote" && "$remote" != *"Lunaris"* && "$remote" != *"LineageOS"* ]]; then
  echo "[repair-fb] 检测到 frameworks/base origin 非 Lunaris: $remote"
else
  echo "[repair-fb] 将重新 checkout Lunaris frameworks/base（manifest: Lunaris-AOSP/frameworks_base @ 16.2）"
fi

echo "[repair-fb] 删除 $FB/.git 与工作区，由 repo 重新拉取..."
rm -rf "$FB"

cd "$SOURCE_DIR"
repo sync frameworks/base -j"${JOBS:-4}"

remote=$(git -C "$FB" remote get-url origin 2>/dev/null || echo "?")
echo "[repair-fb] 完成: origin=$remote"
echo "[repair-fb] 请重新运行: bash scripts/apply-all.sh"
