#!/usr/bin/env bash
# One-shot: restore vendor/scripts/devices and apply patches when source is ready
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

bash "$ROOT/scripts/require-legacy-voltage-source.sh" "$SOURCE_DIR"

echo "[apply-all] PlasmaAOSP project root: $ROOT"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[apply-all] 源码未 sync，请先: bash scripts/init-source.sh"
  echo "[apply-all] uwuAOSP: bash scripts/clone-uwuaosp.sh"
  exit 1
fi

# restore-lunaris 会删 frameworks/base 等目录；仅有 build/ 不代表树完整
MISSING=()
for relpath in frameworks/base frameworks/native packages/apps/Launcher3 system/core; do
  [[ -d "$SOURCE_DIR/$relpath" ]] || MISSING+=("$relpath")
done
if ((${#MISSING[@]} > 0)); then
  echo "[apply-all] 错误: 源码树不完整，缺少: ${MISSING[*]}" >&2
  echo "[apply-all] 常见原因: restore-lunaris-after-uwu.sh 已删目录但 repo sync 未完成。" >&2
  echo "[apply-all] 修复: cd $SOURCE_DIR && repo sync ${MISSING[*]} -j4" >&2
  echo "[apply-all] 或: bash $ROOT/scripts/restore-lunaris-after-uwu.sh" >&2
  exit 1
fi

bash "$ROOT/scripts/apply-cerro-lunaris-build.sh"
echo "[apply-all] 完成"
