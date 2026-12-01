#!/usr/bin/env bash
# Prevent historical apply/build entry points from mutating the new uwuAOSP tree.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${1:-${SOURCE_DIR:-$ROOT/source}}"
MANIFEST_GIT="$SOURCE_DIR/.repo/manifests.git"
URL="$(git --git-dir="$MANIFEST_GIT" config --get remote.origin.url 2>/dev/null || true)"
case "${URL%.git}" in
  https://github.com/VoltageOS/manifest) ;;
  *)
    echo "[legacy] 此入口属于旧 Voltage 补丁/构建链，拒绝操作其他基线: $SOURCE_DIR" >&2
    echo "[legacy] 新版源码入口: bash scripts/init-uwu-source.sh；旧功能需要逐项迁移。" >&2
    exit 1
    ;;
esac
