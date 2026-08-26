#!/usr/bin/env bash
# RisingOS 9.0 Alpha 设置/个性化/样式扩展补全（对齐 Avium settings-suite 做法）
# 版本线：manifest sixteen-qpr2；个别仓库仅有 sixteen / qpr2 时自动回退
# 代理：scripts/proxy-env.sh（flclash）
set -uo pipefail
export PATH="/usr/bin:/bin:/usr/local/bin:${HOME}/bin:${PATH}"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"
export GIT_HTTP_PROXY="$http_proxy"
export GIT_HTTPS_PROXY="$https_proxy"

DEST="${RISING_REF:-$ROOT/reference/risingos}"
ORG="https://github.com/RisingOS-Revived"
PRIMARY="${RISING_BRANCH:-sixteen-qpr2}"
mkdir -p "$DEST"

# repo:preferred_branch（空则按 sixteen-qpr2 → sixteen → qpr2 探测）
# 本地目录名:github 仓库名:首选分支
ITEMS=(
  # —— 已有，确保更新 ——
  "vendor_addons:android_vendor_addons:${PRIMARY}"
  "vendor_rising:android_vendor_rising:${PRIMARY}"
  "vendor_pixel-style:android_vendor_pixel-style:${PRIMARY}"
  "OmniStyle:android_packages_apps_OmniStyle:sixteen"
  "frameworks_libs_systemui:android_frameworks_libs_systemui:sixteen"

  # —— 设置 / 个性化入口（Rising 的「绝招」等价物）——
  "Settings:android_packages_apps_Settings:sixteen"
  "Personalizations:android_packages_apps_Personalizations:sixteen"
  "SystemUIFlagFlipper:android_packages_apps_SystemUIFlagFlipper:qpr2"
  "LineageParts:android_packages_apps_LineageParts:sixteen"
  "lineage-sdk:android_lineage-sdk:${PRIMARY}"
  "vendor_lineage:android_vendor_lineage:${PRIMARY}"

  # —— 桌面 / 主题 / 壁纸 ——
  "Launcher3:android_packages_apps_Launcher3:sixteen"
  "WallpaperPicker2:android_packages_apps_WallpaperPicker2:${PRIMARY}"
  "Backgrounds:android_packages_apps_Backgrounds:${PRIMARY}"
  "RisingWalls:android_packages_apps_RisingWalls:${PRIMARY}"
  "pixel-framework:android_vendor_pixel-framework:sixteen"
  "pixeloverlays:android_vendor_pixeloverlays:${PRIMARY}"
  "ThemeIcons:android_vendor_google_overlays_ThemeIcons:${PRIMARY}"

  # —— 功能依赖（rising.mk / packages）——
  "BtHelper:android_packages_apps_BtHelper:${PRIMARY}"
  "ColumbusService:android_packages_apps_ColumbusService:${PRIMARY}"
  "FaceUnlock:android_packages_apps_FaceUnlock:${PRIMARY}"
  "SetupWizard:android_packages_apps_SetupWizard:${PRIMARY}"
  "Wifi:android_packages_modules_Wifi:${PRIMARY}"
  "OmniJaws:android_packages_services_OmniJaws:sixteen"
  "FadingEdgeLayout:android_external_FadingEdgeLayout:${PRIMARY}"
  "frameworks_native:android_frameworks_native:${PRIMARY}"
)

pick_branch() {
  local url="$1"
  local prefer="$2"
  local b
  for b in "$prefer" sixteen-qpr2 sixteen qpr2; do
    [[ -n "$b" ]] || continue
    if git ls-remote --exit-code --heads "$url" "$b" >/dev/null 2>&1; then
      echo "$b"
      return 0
    fi
  done
  return 1
}

clone_one() {
  local dir="$1" repo="$2" prefer="$3"
  local url="$ORG/$repo.git"
  local branch
  if ! branch="$(pick_branch "$url" "$prefer")"; then
    echo "[rising-suite] SKIP $repo（无可用分支）" >&2
    return 1
  fi
  if [[ "$branch" != "$prefer" ]]; then
    echo "[rising-suite] $repo 无 $prefer，用 $branch"
  fi

  if [[ -d "$DEST/$dir/.git" ]]; then
    echo "[rising-suite] update $dir ($branch)"
    git -C "$DEST/$dir" remote set-url origin "$url" || true
    if ! git -C "$DEST/$dir" fetch --depth 1 origin "$branch"; then
      return 1
    fi
    git -C "$DEST/$dir" checkout -f -B "$branch" FETCH_HEAD
    git -C "$DEST/$dir" reset --hard FETCH_HEAD
    git -C "$DEST/$dir" clean -fdx || true
  else
    rm -rf "$DEST/$dir"
    echo "[rising-suite] clone $repo -b $branch -> $dir (proxy=$http_proxy)"
    case "$repo" in
      android_packages_apps_Settings|android_packages_apps_Launcher3|android_vendor_lineage|android_frameworks_native|android_vendor_pixeloverlays)
        git clone --filter=blob:none --depth 1 -b "$branch" "$url" "$DEST/$dir"
        ;;
      *)
        git clone --depth 1 -b "$branch" "$url" "$DEST/$dir"
        ;;
    esac
  fi
  echo "[rising-suite] OK $dir $(git -C "$DEST/$dir" rev-parse --short HEAD) ($branch)"
}

# 扩大 frameworks_base sparse：SystemUI + 与样式/电源相关的 core 资源可选
ensure_frameworks_base() {
  local dir="$DEST/frameworks_base"
  local url="$ORG/frameworks_base.git"
  if [[ ! -d "$dir/.git" ]]; then
    echo "[rising-suite] sparse clone frameworks_base SystemUI"
    git clone --filter=blob:none --sparse --depth 1 -b "$PRIMARY" "$url" "$dir"
  fi
  git -C "$dir" fetch --depth 1 origin "$PRIMARY" || true
  git -C "$dir" checkout -f -B "$PRIMARY" FETCH_HEAD 2>/dev/null || true
  git -C "$dir" sparse-checkout set packages/SystemUI
  echo "[rising-suite] OK frameworks_base sparse SystemUI"
}

echo "[rising-suite] dest=$DEST primary=$PRIMARY proxy=$http_proxy"
ensure_frameworks_base

failed=0
for item in "${ITEMS[@]}"; do
  IFS=':' read -r dir repo prefer <<<"$item"
  if ! clone_one "$dir" "$repo" "$prefer"; then
    echo "[rising-suite] FAIL $repo"
    failed=$((failed + 1))
  fi
done

cat > "$DEST/SETTINGS-SUITE.md" <<EOF
# RisingOS 9.0 Alpha 设置 / 个性化套件

对齐 Avium「绝招+便利建议+依赖」补全方式。

- Manifest: \`sixteen-qpr2\`（官方 RisingOS 9）
- Settings / Personalizations 上游仅有 \`sixteen\`（无 qpr2 分支），已按该分支拉取
- 样式主体仍在 \`vendor_addons/themes\`（qs / powermenu / fonts / UiStyles…）

## 入口

| 名称 | 目录 |
|------|------|
| 系统设置 | Settings |
| 个性化（Rising 主自定义页） | Personalizations |
| 样式选择 | OmniStyle + vendor_addons |
| Feature flags | SystemUIFlagFlipper |
| Lineage 附加设置 | LineageParts + lineage-sdk |

拉取脚本: \`scripts/fetch-risingos-settings-suite.sh\`
拉取时间: $(date -Iseconds)
EOF

echo "[rising-suite] done failed=$failed"
for item in "${ITEMS[@]}"; do
  IFS=':' read -r dir repo prefer <<<"$item"
  d="$DEST/$dir"
  [[ -d $d/.git ]] || { echo "MISSING $dir"; continue; }
  printf '%-28s %-14s %s  ' "$dir" "$(git -C "$d" branch --show-current)" "$(git -C "$d" rev-parse --short HEAD)"
  du -sh "$d" | awk '{print $1}'
done
du -sh "$DEST"
