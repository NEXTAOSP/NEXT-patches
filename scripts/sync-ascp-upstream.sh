#!/usr/bin/env bash
# Pull latest ASCP OS sixteen-qpr2 upstream into AuroraAOSP/source/
# Does NOT run AuroraAOSP apply/patch scripts — use apply-all.sh after.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"
export PATH="$HOME/bin:$PATH"

SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
MANIFEST_URL="${MANIFEST_URL:-https://github.com/ascp-oss/manifest.git}"
MANIFEST_BRANCH="${MANIFEST_BRANCH:-sixteen-qpr2}"
JOBS="${JOBS:-4}"
LOG="${SYNC_LOG:-$SOURCE_DIR/ascp-upstream-sync.log}"

if ! command -v repo >/dev/null 2>&1; then
  bash "$ROOT/scripts/install-repo.sh"
  export PATH="$HOME/bin:$PATH"
fi

mkdir -p "$SOURCE_DIR"
cd "$SOURCE_DIR"

REPO_INIT_FLAGS=(--depth=1 --partial-clone --no-clone-bundle)
if [[ "${WITH_GIT_LFS:-0}" == "1" ]]; then
  REPO_INIT_FLAGS+=(--git-lfs)
else
  REPO_INIT_FLAGS+=(--no-git-lfs)
fi
echo "[ascp-upstream] repo init -u $MANIFEST_URL -b $MANIFEST_BRANCH ${REPO_INIT_FLAGS[*]}"
repo init -u "$MANIFEST_URL" -b "$MANIFEST_BRANCH" "${REPO_INIT_FLAGS[@]}"

mkdir -p .repo/local_manifests
for mf in cerro.xml slim.xml artistos.xml; do
  for src in \
    "$ROOT/artist-patches/.repo/local_manifests/$mf" \
    "$ROOT/.repo/local_manifests/$mf"
  do
    if [[ -f "$src" ]]; then
      cp -a "$src" ".repo/local_manifests/$mf"
      echo "[ascp-upstream] local manifest: $mf"
      break
    fi
  done
done

MANIFEST_REV=$(git -C .repo/manifests rev-parse --short HEAD 2>/dev/null || echo unknown)
echo "[ascp-upstream] manifest @ $MANIFEST_REV"
echo "[ascp-upstream] 丢弃 source/ 内已跟踪项目的本地修改（不打 AuroraAOSP 补丁）"
repo forall -c 'git reset --hard HEAD && git clean -fd' 2>&1 | tail -5 || true
echo "[ascp-upstream] repo sync -c --force-sync --no-tags --optimized-fetch -j$JOBS (log: $LOG)"

{
  echo "=== ascp upstream sync $(date -Is) manifest=$MANIFEST_REV shallow ==="
  repo sync -c --force-sync --no-tags --optimized-fetch -j"$JOBS"
} 2>&1 | tee -a "$LOG"

echo "[ascp-upstream] 完成（未打 AuroraAOSP 补丁）"
echo "[ascp-upstream] 打补丁: bash scripts/apply-all.sh"
