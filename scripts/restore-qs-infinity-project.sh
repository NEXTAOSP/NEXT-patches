#!/usr/bin/env bash
# 从 qs-infinity-project baseline 恢复（vendor + scripts + source 子树）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
BASE="${1:-}"

if [[ -z "$BASE" ]]; then
  LATEST=$(readlink -f "$ROOT/backups/baselines/LATEST-QS-INFINITY" 2>/dev/null || true)
  BASE="${LATEST:-}"
fi
if [[ -z "$BASE" || ! -d "$BASE/tree" ]]; then
  echo "用法: $0 [backups/baselines/qs-infinity-project-pre-...]" >&2
  ls -1dt "$ROOT/backups/baselines"/qs-infinity-project-pre-* 2>/dev/null | head -5 >&2
  exit 1
fi

echo "[restore-qs-infinity] 来源: $BASE"
cp -a "$BASE/tree/vendor" "$BASE/tree/scripts" "$ROOT/"
if [[ -d "$BASE/tree/source" ]]; then
  cp -a "$BASE/tree/source/." "$SOURCE_DIR/"
  echo "[restore-qs-infinity] -> $SOURCE_DIR"
fi
if [[ -d "$BASE/tree/portable" ]]; then
  mkdir -p /home/rong/backups/portable/reinstall-pack
  cp -a "$BASE/tree/portable/." /home/rong/backups/portable/reinstall-pack/
fi
echo "[restore-qs-infinity] 完成"
