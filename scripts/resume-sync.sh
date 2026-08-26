#!/usr/bin/env bash
# 继续/重启 repo sync（默认 ASCP sixteen-qpr2，-j4 更稳定）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"
export PATH="$HOME/bin:$PATH"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
JOBS="${JOBS:-4}"
MANIFEST_URL="${MANIFEST_URL:-https://github.com/ascp-oss/manifest.git}"
MANIFEST_BRANCH="${MANIFEST_BRANCH:-sixteen-qpr2}"

if [[ ! -d "$SOURCE_DIR/.repo" ]]; then
  echo "[resume-sync] 错误: 请先 bash scripts/init-source.sh" >&2
  exit 1
fi

mkdir -p "$SOURCE_DIR/.repo/local_manifests"
for mf in cerro.xml slim.xml artistos.xml; do
  for src in \
    "$ROOT/artist-patches/.repo/local_manifests/$mf" \
    "$ROOT/.repo/local_manifests/$mf"
  do
    if [[ -f "$src" ]]; then
      cp -a "$src" "$SOURCE_DIR/.repo/local_manifests/$mf"
      break
    fi
  done
done

cd "$SOURCE_DIR"
REPO_INIT_FLAGS=(--depth=1 --partial-clone --no-clone-bundle)
if [[ "${WITH_GIT_LFS:-0}" == "1" ]]; then
  REPO_INIT_FLAGS+=(--git-lfs)
else
  REPO_INIT_FLAGS+=(--no-git-lfs)
fi
# 确保仍是浅克隆策略（已有树也会更新 manifest 配置）
repo init -u "$MANIFEST_URL" -b "$MANIFEST_BRANCH" "${REPO_INIT_FLAGS[@]}" >/dev/null

echo "[resume-sync] repo sync -c --no-tags --optimized-fetch -j$JOBS (ASCP $MANIFEST_BRANCH)..."
echo "=== resume-sync j$JOBS ASCP $(date) ===" >> "$SOURCE_DIR/init.log"
exec repo sync -c --no-tags --optimized-fetch -j"$JOBS"
