#!/usr/bin/env bash
# Initialize ASCP OS (sixteen-qpr2) source tree under AuroraAOSP/source/
# Cerro device tree comes from .repo/local_manifests/cerro.xml
# Lunaris reference tree (optional): SOURCE_DIR=$ROOT/source-lunaris bash scripts/sync-lunaris-upstream.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"
export PATH="$HOME/bin:$PATH"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
MANIFEST_URL="${MANIFEST_URL:-https://github.com/ascp-oss/manifest.git}"
MANIFEST_BRANCH="${MANIFEST_BRANCH:-sixteen-qpr2}"
JOBS="${JOBS:-4}"

if ! command -v repo >/dev/null 2>&1; then
  bash "$ROOT/scripts/install-repo.sh"
  export PATH="$HOME/bin:$PATH"
fi

mkdir -p "$SOURCE_DIR"
cd "$SOURCE_DIR"

# 只拉当前分支 tip（depth=1）；ASCP README 建议 --git-lfs，可用 WITH_GIT_LFS=1 打开
REPO_INIT_FLAGS=(--depth=1 --partial-clone --no-clone-bundle)
if [[ "${WITH_GIT_LFS:-0}" == "1" ]]; then
  REPO_INIT_FLAGS+=(--git-lfs)
else
  REPO_INIT_FLAGS+=(--no-git-lfs)
fi
echo "[init-source] repo init -u $MANIFEST_URL -b $MANIFEST_BRANCH ${REPO_INIT_FLAGS[*]}"
repo init -u "$MANIFEST_URL" -b "$MANIFEST_BRANCH" "${REPO_INIT_FLAGS[@]}"

mkdir -p .repo/local_manifests
# 优先 artist-patches，其次仓库根 .repo/local_manifests
for mf in cerro.xml slim.xml artistos.xml; do
  for src in \
    "$ROOT/artist-patches/.repo/local_manifests/$mf" \
    "$ROOT/.repo/local_manifests/$mf"
  do
    if [[ -f "$src" ]]; then
      cp -a "$src" ".repo/local_manifests/$mf"
      echo "[init-source] local manifest: $mf <- $src"
      break
    fi
  done
done

echo "[init-source] repo sync -c --no-tags --optimized-fetch -j$JOBS (仅最新，无历史)..."
if ! repo sync -c --no-tags --optimized-fetch -j"$JOBS"; then
  echo "[init-source] WARN: repo sync 失败或未完成，可修复 manifest 后重跑本脚本" >&2
  echo "[init-source] 进度: bash scripts/sync-status.sh" >&2
  exit 1
fi

echo "[init-source] 完成: $SOURCE_DIR (ASCP $MANIFEST_BRANCH)"
