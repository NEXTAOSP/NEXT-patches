#!/usr/bin/env bash
# 编译前准备：在 /mnt/data 上启用大容量 swap 文件，避免 Soong 阶段 OOM（zram 30G 常不够）
# AURORA_SKIP_SWAP=1：不创建/不挂磁盘 swap（仅保留系统已有 swap，如 zram）
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SWAPFILE="${AURORA_SWAPFILE:-/mnt/data/swapfile-aosp-build}"
SWAP_GB="${AURORA_SWAP_GB:-80}"

if [[ "${AURORA_SKIP_SWAP:-0}" == "1" ]]; then
  echo "[prepare-swap] AURORA_SKIP_SWAP=1 — skip disk swapfile"
  echo "[prepare-swap] $(free -h | sed -n '1,3p')"
  swapon --show || true
  exit 0
fi

if [[ ! -f "$SWAPFILE" ]]; then
  echo "[prepare-swap] 创建 ${SWAP_GB}G swap: $SWAPFILE"
  sudo fallocate -l "${SWAP_GB}G" "$SWAPFILE"
  sudo chmod 600 "$SWAPFILE"
  sudo mkswap "$SWAPFILE"
fi

if ! sudo swapon --show | grep -qF "$SWAPFILE"; then
  echo "[prepare-swap] swapon $SWAPFILE"
  sudo swapon "$SWAPFILE"
fi

sudo sysctl -w vm.swappiness="${AURORA_SWAPPINESS:-180}"
sudo sysctl -w vm.vfs_cache_pressure="${AURORA_VFS_CACHE_PRESSURE:-200}"

echo "[prepare-swap] $(free -h | sed -n '1,3p')"
swapon --show
