#!/usr/bin/env bash
# 编译前准备：在 /mnt/data 上启用大容量 swap 文件，避免 Soong 阶段 OOM（zram 30G 常不够）
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SWAPFILE="${PLASMA_SWAPFILE:-/mnt/data/swapfile-aosp-build}"
SWAP_GB="${PLASMA_SWAP_GB:-80}"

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

sudo sysctl -w vm.swappiness="${PLASMA_SWAPPINESS:-180}"
sudo sysctl -w vm.vfs_cache_pressure="${PLASMA_VFS_CACHE_PRESSURE:-200}"

echo "[prepare-swap] $(free -h | sed -n '1,3p')"
swapon --show
