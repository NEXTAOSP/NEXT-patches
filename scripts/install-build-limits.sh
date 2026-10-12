#!/usr/bin/env bash
# 一次性安装系统 limits（memlock/stack），需 sudo
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="$ROOT/vendor/auroraos/build/limits-plasma-build.conf"
DST="/etc/security/limits.d/99-plasma-build.conf"

if [[ ! -f "$SRC" ]]; then
  echo "[install-build-limits] 缺少 $SRC" >&2
  exit 1
fi

sudo install -D -m 644 "$SRC" "$DST"
echo "[install-build-limits] 已安装 $DST"
echo "[install-build-limits] 请重新登录终端，然后 ulimit -l 应显示 unlimited"
