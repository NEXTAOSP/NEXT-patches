#!/usr/bin/env bash
# 删除可再下载的 ASCP source/ 树（保留 devices/vendor/scripts；不删 source-lunaris）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
MARKER="$ROOT/backups/migration-20260712/SOURCE-PURGED.txt"

if [[ ! -d "$SOURCE_DIR" ]]; then
  echo "[purge-source] source/ 已不存在"
  exit 0
fi

echo "[purge-source] 删除前体积: $(du -sh "$SOURCE_DIR" | cut -f1)"
echo "[purge-source] 将删除: $SOURCE_DIR"
echo "[purge-source] 保留: devices/ vendor/ scripts/ .repo/local_manifests/"

if [[ "${YES:-}" != "1" ]]; then
  echo "[purge-source] 确认请运行: YES=1 bash scripts/purge-source.sh"
  exit 0
fi

# 删除前尝试回写漂移
if [[ -d "$SOURCE_DIR/build" ]]; then
  bash "$ROOT/scripts/extract-source-drift-to-vendor.sh" || true
fi

rm -rf "$SOURCE_DIR"
mkdir -p "$(dirname "$MARKER")"
echo "purged $(date -Iseconds)" > "$MARKER"
echo "[purge-source] 完成。项目根: $(du -sh "$ROOT" | cut -f1)"
