#!/usr/bin/env bash
# chromium-webview 预编译 APK 在独立 git-lfs 子仓库里，sync 后需单独 pull.
# cerro 产品为 arm64；其它 arch 的 LFS 常卡住且本机不需要，默认只保证 arm64。
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BASE="$ROOT/source/external/chromium-webview/prebuilt"
PULL_ALL="${PULL_ALL_WEBVIEW_ARCHES:-0}"

pull_one() {
  local arch="$1"
  local dir="$BASE/$arch"
  [[ -d "$dir/.git" ]] || return 0
  local apk="$dir/webview.apk"
  local sz=0
  [[ -f "$apk" ]] && sz=$(wc -c < "$apk")
  if [[ "$sz" -lt 1000000 ]]; then
    echo "[pull-webview-lfs] $arch ..."
    (cd "$dir" && git lfs pull)
  else
    echo "[pull-webview-lfs] $arch OK ($sz bytes)"
  fi
}

if [[ "$PULL_ALL" == "1" ]]; then
  for arch in arm arm64 x86 x86_64; do
    pull_one "$arch"
  done
else
  pull_one arm64
fi
echo "[pull-webview-lfs] 完成"
