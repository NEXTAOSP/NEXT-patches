#!/usr/bin/env bash
# 扩大 zram swap（Fedora/Nobara 默认仅 8GB）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="$ROOT/vendor/auroraos/build/zram-generator-plasma.conf"
DST="/etc/systemd/zram-generator.conf.d/50-plasma-build.conf"

if [[ ! -f "$SRC" ]]; then
  echo "[install-build-swap] 缺少 $SRC" >&2
  exit 1
fi

if [[ ! -f /usr/lib/systemd/system/systemd-zram-setup@.service ]]; then
  echo "[install-build-swap] 未找到 systemd-zram-setup，本脚本适用于 Fedora/Nobara zram swap。" >&2
  exit 1
fi

echo "[install-build-swap] 当前 swap:"
swapon --show || true

sudo install -D -m 644 "$SRC" "$DST"
sudo systemctl daemon-reload

# 重新创建 zram（需先关 swap）
if swapon --show | grep -q zram0; then
  echo "[install-build-swap] 关闭旧 zram swap..."
  sudo swapoff /dev/zram0
fi

echo "[install-build-swap] 按新配置创建 zram..."
sudo systemctl restart systemd-zram-setup@zram0.service
sleep 1
sudo systemctl start dev-zram0.swap 2>/dev/null || true

echo "[install-build-swap] 新 swap:"
swapon --show || echo "(swapon 暂无输出，请执行 free -h 或重启)"
free -h | sed -n '1,3p'

echo "[install-build-swap] 完成。若 swapon 失败，重启一次即可生效。"
