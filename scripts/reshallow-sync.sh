#!/usr/bin/env bash
# 丢掉错误拉满的 git 对象库，按 depth=1 / 仅最新 重新 sync（保留已检出工作区文件，尽量少重下）
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"
export PATH="$HOME/bin:$PATH"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
JOBS="${JOBS:-4}"

cd "$SOURCE_DIR"
# 停旧 sync
pkill -TERM -f "$SOURCE_DIR/.repo/repo/main.py.*sync" 2>/dev/null || true
sleep 2

echo "[reshallow] 安装 local manifests..."
mkdir -p .repo/local_manifests
for mf in cerro.xml slim.xml artistos.xml; do
  for src in \
    "$ROOT/artist-patches/.repo/local_manifests/$mf" \
    "$ROOT/.repo/local_manifests/$mf"
  do
    [[ -f "$src" ]] || continue
    cp -a "$src" ".repo/local_manifests/$mf"
    echo "  $mf"
    break
  done
done

echo "[reshallow] repo init --depth=1 --partial-clone ..."
repo init -u https://github.com/Lunaris-AOSP/android -b 16.2 \
  --depth=1 --partial-clone --no-clone-bundle --no-git-lfs \
  --repo-url=https://github.com/GerritCodeReview/git-repo --repo-rev=v2.65

echo "[reshallow] 删除膨胀的 project-objects（主要是错误的全历史/垃圾 pack）..."
# 只删对象库；工作区文件保留，后续 force-sync 用浅克隆重建 .git
rm -rf .repo/project-objects
mkdir -p .repo/project-objects

echo "[reshallow] 删除已 remove 的无用工作区（若存在）..."
rm -rf \
  prebuilts/android-emulator \
  prebuilts/qemu-kernel \
  prebuilts/clang/host/darwin-x86 \
  device/google/cuttlefish \
  device/google/cuttlefish_prebuilts \
  device/google/cuttlefish_vmm \
  device/google/trout \
  device/generic/goldfish \
  device/generic/trusty \
  device/google/atv \
  device/google_car \
  device/generic/car \
  device/lineage/car \
  device/lineage/atv \
  2>/dev/null || true

echo "[reshallow] 开始浅 sync（日志: lunaris-init-sync.log）..."
echo "=== reshallow $(date -Iseconds) ===" >> lunaris-init-sync.log
exec repo sync -c --no-tags --optimized-fetch --force-sync -j"$JOBS" 2>&1 | tee -a lunaris-init-sync.log
