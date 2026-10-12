#!/usr/bin/env bash
# 补下手机 AuroraAOSP dump 里用过、但 vendor/aviumui 尚缺的 AviumUI 仓库
set -uo pipefail
export PATH="/usr/bin:/bin:/usr/local/bin:${HOME}/bin:${PATH}"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"
export GIT_HTTP_PROXY="$http_proxy"
export GIT_HTTPS_PROXY="$https_proxy"

DEST="$ROOT/vendor/aviumui"
ORG="https://github.com/AviumUI"
mkdir -p "$DEST"

# repo branch（已确认存在）
ITEMS=(
  "android_packages_apps_MoonWidget:avium-16.2"
  "android_packages_apps_ColumbusService:avium-16.2"
  "android_packages_apps_OmniJaws:avium-16.2"
  "android_external_blurview:avium-16.2"
  "android_frameworks_libs_systemui:avium-16.2"
  "android_packages_apps_DepthWallpaperHelper:avium-16.2"
)

echo "[avium-phone] proxy=$http_proxy"
failed=0
for item in "${ITEMS[@]}"; do
  repo="${item%%:*}"
  branch="${item##*:}"
  dir="$DEST/$repo"
  url="$ORG/$repo.git"
  echo "[avium-phone] === $repo ($branch) ==="
  if [[ -d "$dir/.git" ]]; then
    git -C "$dir" remote set-url origin "$url" || true
    if ! git -C "$dir" fetch --depth 1 origin "$branch"; then
      echo "[avium-phone] FAIL fetch $repo"; failed=$((failed+1)); continue
    fi
    git -C "$dir" checkout -f -B "$branch" FETCH_HEAD
    git -C "$dir" reset --hard FETCH_HEAD
    git -C "$dir" clean -fdx || true
  else
    rm -rf "$dir"
    if ! git clone --depth 1 -b "$branch" "$url" "$dir"; then
      echo "[avium-phone] FAIL clone $repo"; failed=$((failed+1)); continue
    fi
  fi
  echo "[avium-phone] OK $repo $(git -C "$dir" rev-parse --short HEAD)"
done
echo "[avium-phone] failed=$failed"

echo "[avium-phone] 完成"
for item in "${ITEMS[@]}"; do
  repo="${item%%:*}"
  d="$DEST/$repo"
  [[ -d $d/.git ]] || continue
  printf '%-50s %-12s %s  ' "$repo" "$(git -C "$d" branch --show-current)" "$(git -C "$d" rev-parse --short HEAD)"
  du -sh "$d" | awk '{print $1}'
done
