#!/usr/bin/env bash
# AxionOS (AxionAOSP) QS 面板 / 样式参考源码
# Manifest: lineage-23.2（与 Rising 的 vendor_addons/themes/qs 结构相近）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"
export PATH="/usr/bin:/bin:/usr/local/bin:${HOME}/bin:${PATH}"
export GIT_HTTP_PROXY="${http_proxy}"
export GIT_HTTPS_PROXY="${https_proxy}"

DEST="${AXION_REF:-$ROOT/reference/axionaosp}"
ORG="https://github.com/AxionAOSP"
BRANCH="${AXION_BRANCH:-lineage-23.2}"

mkdir -p "$DEST"
cd "$DEST"

clone_full() {
  local repo="$1" branch="$2" dir="$3"
  local url="$ORG/$repo.git"
  if ! git ls-remote --exit-code --heads "$url" "$branch" >/dev/null 2>&1; then
    echo "[axion-qs] 跳过 $repo：无分支 $branch" >&2
    return 1
  fi
  if [[ -d "$dir/.git" ]]; then
    echo "[axion-qs] update $dir ($branch)"
    git -C "$dir" remote set-url origin "$url"
    git -C "$dir" fetch --depth 1 origin "$branch"
    git -C "$dir" checkout -f -B "$branch" "FETCH_HEAD"
    git -C "$dir" clean -fdx
  else
    rm -rf "$dir"
    echo "[axion-qs] clone $repo -b $branch -> $dir"
    git clone --depth 1 -b "$branch" "$url" "$dir"
  fi
}

clone_systemui_sparse() {
  local dir="frameworks_base"
  local repo="android_frameworks_base"
  local url="$ORG/$repo.git"
  local sparse_paths=(packages/SystemUI)
  if [[ -d "$dir/.git" ]]; then
    local cur
    cur="$(git -C "$dir" remote get-url origin 2>/dev/null || true)"
    if [[ "$cur" != *"/${repo}.git" && "$cur" != *"/${repo}" ]]; then
      echo "[axion-qs] 重建 frameworks_base（原 remote=$cur）"
      rm -rf "$dir"
    fi
  fi
  if [[ -d "$dir/.git" ]]; then
    echo "[axion-qs] update sparse $dir ($BRANCH)"
    git -C "$dir" fetch --depth 1 origin "$BRANCH"
    git -C "$dir" checkout -f -B "$BRANCH" "FETCH_HEAD"
    git -C "$dir" sparse-checkout set "${sparse_paths[@]}"
  else
    rm -rf "$dir"
    echo "[axion-qs] sparse clone $repo -b $BRANCH (SystemUI)"
    git clone --filter=blob:none --sparse --depth 1 -b "$BRANCH" "$url" "$dir"
    git -C "$dir" sparse-checkout set "${sparse_paths[@]}"
  fi
}

echo "[axion-qs] 目标分支: $BRANCH （AxionOS / AxionAOSP）"
failed=0

clone_systemui_sparse || failed=$((failed + 1))
clone_full android_vendor_addons "$BRANCH" vendor_addons || failed=$((failed + 1))
clone_full android_frameworks_libs_systemui "$BRANCH" frameworks_libs_systemui || failed=$((failed + 1))
clone_full android_packages_apps_Personalizations "$BRANCH" Personalizations || failed=$((failed + 1))
# QS 设置入口 / 定制页常见依赖
clone_full android_packages_apps_AxionParts "$BRANCH" AxionParts || true
clone_full android_packages_apps_Settings "$BRANCH" Settings || true
clone_full android_axion_sdk "$BRANCH" axion_sdk || true
clone_full android_vendor_lineage "$BRANCH" vendor_lineage || true

{
  echo "# AxionOS QS 面板参考源码"
  echo
  echo "- 组织: [AxionAOSP](https://github.com/AxionAOSP)"
  echo "- Manifest / 分支: \`$BRANCH\`（\`repo init -u https://github.com/AxionAOSP/android.git -b $BRANCH\`）"
  echo "- 拉取时间: $(date -Iseconds)"
  echo
  echo "## QS 相关仓库"
  echo
  echo "| 目录 | 用途 |"
  echo "|---|---|"
  echo "| \`frameworks_base/packages/SystemUI\` | QS 面板本体、reorder、shade |"
  echo "| \`vendor_addons/themes/qs\` + \`QSTileLayout\` | QS 样式 RRO（与 Rising 同名套件结构接近） |"
  echo "| \`frameworks_libs_systemui\` | SystemUI 共享库 |"
  echo "| \`Personalizations\` / \`AxionParts\` / \`Settings\` | QS 自定义入口与设置 |"
  echo
  echo "## 与 RisingOS 的关系"
  echo
  echo "- \`vendor_addons/themes/qs\` 目录命名与 Rising（A11QSUI / BetterQS / QSOutline 等）高度同构，同源多半是 crDroid/共用 theming 线。"
  echo "- SystemUI 本体在 Axion 上有独立 Rework（changelog 2.8：QuickSettings Reworked）。"
  echo
  echo "## git tips"
  for d in frameworks_base vendor_addons frameworks_libs_systemui Personalizations AxionParts Settings axion_sdk vendor_lineage; do
    [[ -d $d/.git ]] || continue
    echo "- $d: $(git -C "$d" rev-parse --short HEAD) $(git -C "$d" branch --show-current) ← $(git -C "$d" remote get-url origin)"
  done
} > "$DEST/README.md"

echo "[axion-qs] 完成 -> $DEST (failed=$failed)"
du -sh "$DEST"/* 2>/dev/null || true
ls -d "$DEST/vendor_addons/themes/qs" "$DEST/vendor_addons/themes/QSTileLayout" \
  "$DEST/frameworks_base/packages/SystemUI" 2>/dev/null || true
exit "$failed"
