#!/usr/bin/env bash
# RisingOS 9.0 Alpha (manifest: sixteen-qpr2) — QS 面板 / 样式 / 可自定义电源菜单参考源码
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"
export PATH="/usr/bin:/bin:/usr/local/bin:${HOME}/bin:${PATH}"

DEST="${RISING_REF:-$ROOT/reference/risingos}"
ORG="https://github.com/RisingOS-Revived"
# RisingOS 9 Alpha 官方 README: repo init -b sixteen-qpr2
BRANCH="${RISING_BRANCH:-sixteen-qpr2}"
# OmniStyle 无 sixteen-qpr2 分支
OMNISTYLE_BRANCH="${RISING_OMNISTYLE_BRANCH:-sixteen}"
# SystemUI：manifest sixteen-qpr2 使用 RisingOS-Revived/frameworks_base
FB_REPO="${RISING_FB_REPO:-frameworks_base}"

mkdir -p "$DEST"
cd "$DEST"

clone_full() {
  local repo="$1" branch="$2" dir="$3"
  local url="$ORG/$repo.git"
  if ! git ls-remote --exit-code --heads "$url" "$branch" >/dev/null 2>&1; then
    echo "[rising9] 跳过 $repo：无分支 $branch" >&2
    return 1
  fi
  if [[ -d "$dir/.git" ]]; then
    echo "[rising9] update $dir ($branch)"
    git -C "$dir" remote set-url origin "$url"
    git -C "$dir" fetch --depth 1 origin "$branch"
    git -C "$dir" checkout -f -B "$branch" "FETCH_HEAD"
    git -C "$dir" clean -fdx
  else
    rm -rf "$dir"
    echo "[rising9] clone $repo -b $branch -> $dir"
    git clone --depth 1 -b "$branch" "$url" "$dir"
  fi
}

clone_systemui_sparse() {
  local dir="frameworks_base"
  local url="$ORG/$FB_REPO.git"
  # 需要 QS + 电源菜单相关 SystemUI 源码
  local sparse_paths=(
    packages/SystemUI
  )
  if [[ -d "$dir/.git" ]]; then
    # 若之前误克隆了别的 repo，重建
    local cur
    cur="$(git -C "$dir" remote get-url origin 2>/dev/null || true)"
    # 精确匹配仓库名，避免 android_frameworks_base-new 误匹配 frameworks_base
    if [[ "$cur" != *"/${FB_REPO}.git" && "$cur" != *"/${FB_REPO}" ]]; then
      echo "[rising9] 重建 frameworks_base（原 remote=$cur）"
      rm -rf "$dir"
    fi
  fi
  if [[ -d "$dir/.git" ]]; then
    echo "[rising9] update sparse $dir ($BRANCH)"
    git -C "$dir" fetch --depth 1 origin "$BRANCH"
    git -C "$dir" checkout -f -B "$BRANCH" "FETCH_HEAD"
    git -C "$dir" sparse-checkout set "${sparse_paths[@]}"
  else
    rm -rf "$dir"
    echo "[rising9] sparse clone $FB_REPO -b $BRANCH (SystemUI)"
    git clone --filter=blob:none --sparse --depth 1 -b "$BRANCH" "$url" "$dir"
    git -C "$dir" sparse-checkout set "${sparse_paths[@]}"
  fi
}

echo "[rising9] 目标分支: $BRANCH （RisingOS 9.0 Alpha / sixteen-qpr2）"
clone_systemui_sparse
clone_full android_vendor_addons "$BRANCH" vendor_addons
clone_full android_vendor_rising "$BRANCH" vendor_rising
clone_full android_vendor_pixel-style "$BRANCH" vendor_pixel-style
clone_full android_packages_apps_OmniStyle "$OMNISTYLE_BRANCH" OmniStyle || true
clone_full android_frameworks_libs_systemui "$BRANCH" frameworks_libs_systemui || \
  clone_full android_frameworks_libs_systemui sixteen frameworks_libs_systemui || true

# 记录核对信息
{
  echo "# RisingOS 9.0 Alpha 参考源码"
  echo
  echo "- 对齐版本: RisingOS 9.0 Alpha（本地包 \`RisingOS-9-Alpha-260719-*\`）"
  echo "- Manifest 分支: \`$BRANCH\`（官方 README: \`repo init -b sixteen-qpr2\`）"
  echo "- frameworks_base: \`$FB_REPO@$BRANCH\` → packages/SystemUI（QS + GlobalActions/电源菜单）"
  echo "- 样式/电源菜单 RRO: \`vendor_addons@$BRANCH\` → themes/qs、themes/powermenu、themes/UiStyles 等"
  echo "- 其它: vendor_rising / vendor_pixel-style @$BRANCH；OmniStyle @$OMNISTYLE_BRANCH"
  echo "- 拉取时间: $(date -Iseconds)"
  echo
  echo "## git tips"
  for d in frameworks_base vendor_addons vendor_rising vendor_pixel-style OmniStyle frameworks_libs_systemui; do
    [[ -d $d/.git ]] || continue
    echo "- $d: $(git -C "$d" rev-parse --short HEAD) $(git -C "$d" branch --show-current) ← $(git -C "$d" remote get-url origin)"
  done
} > "$DEST/README.md"

echo "[rising9] 完成 -> $DEST"
du -sh "$DEST"/* 2>/dev/null || true
# 快速确认 powermenu / qs 目录存在
ls -d "$DEST/vendor_addons/themes/powermenu" "$DEST/vendor_addons/themes/qs" 2>/dev/null
