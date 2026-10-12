#!/usr/bin/env bash
# Pull latest Lunaris-AOSP 16.2 into the reference tree (default: source-lunaris/).
# Mainline base is ASCP under source/ — use sync-ascp-upstream.sh for that.
# Does NOT run AuroraAOSP apply/patch scripts.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"
export PATH="$HOME/bin:$PATH"

SOURCE_DIR="${SOURCE_DIR:-$ROOT/source-lunaris}"
MANIFEST_URL="${MANIFEST_URL:-https://github.com/Lunaris-AOSP/android}"
MANIFEST_BRANCH="${MANIFEST_BRANCH:-16.2}"
JOBS="${JOBS:-4}"
LOG="${SYNC_LOG:-$SOURCE_DIR/lunaris-upstream-sync.log}"

if ! command -v repo >/dev/null 2>&1; then
  bash "$ROOT/scripts/install-repo.sh"
  export PATH="$HOME/bin:$PATH"
fi

mkdir -p "$SOURCE_DIR"
cd "$SOURCE_DIR"

REPO_INIT_FLAGS=(--depth=1 --partial-clone --no-clone-bundle --no-git-lfs)
echo "[lunaris-upstream] repo init -u $MANIFEST_URL -b $MANIFEST_BRANCH ${REPO_INIT_FLAGS[*]}"
repo init -u "$MANIFEST_URL" -b "$MANIFEST_BRANCH" "${REPO_INIT_FLAGS[@]}"

mkdir -p .repo/local_manifests
for mf in cerro.xml slim.xml artistos.xml; do
  for src in \
    "$ROOT/artist-patches/.repo/local_manifests/$mf" \
    "$ROOT/.repo/local_manifests/$mf"
  do
    if [[ -f "$src" ]]; then
      cp -a "$src" ".repo/local_manifests/$mf"
      echo "[lunaris-upstream] local manifest: $mf"
      break
    fi
  done
done

MANIFEST_REV=$(git -C .repo/manifests rev-parse --short HEAD 2>/dev/null || echo unknown)
echo "[lunaris-upstream] manifest @ $MANIFEST_REV"
echo "[lunaris-upstream] 丢弃 $SOURCE_DIR 内已跟踪项目的本地修改（不打 AuroraAOSP 补丁）"
repo forall -c 'git reset --hard HEAD && git clean -fd' 2>&1 | tail -5 || true
echo "[lunaris-upstream] repo sync -c --force-sync --no-tags --optimized-fetch -j$JOBS (log: $LOG)"

{
  echo "=== lunaris upstream sync $(date -Is) manifest=$MANIFEST_REV shallow ==="
  repo sync -c --force-sync --no-tags --optimized-fetch -j"$JOBS"
} 2>&1 | tee -a "$LOG"

VERSION_MK="$SOURCE_DIR/vendor/lineage/config/version.mk"
if [[ -f "$VERSION_MK" ]]; then
  LUNARIS_VER=$(grep -E '^LUNARIS_VERSION' "$VERSION_MK" | head -1 || true)
  echo "[lunaris-upstream] $LUNARIS_VER"
else
  echo "[lunaris-upstream] WARN: $VERSION_MK not present yet"
fi

echo "[lunaris-upstream] 完成（参考树，未打 AuroraAOSP 补丁）"
echo "[lunaris-upstream] 主线基线是 ASCP: bash scripts/sync-ascp-upstream.sh"
echo "[lunaris-upstream] 主线打补丁: bash scripts/apply-all.sh"
