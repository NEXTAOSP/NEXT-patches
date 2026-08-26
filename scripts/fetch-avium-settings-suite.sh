#!/usr/bin/env bash
# 下载 Avium「绝招 / 便利建议」及系统设置里所有额外功能相关源码与依赖
# 代理：scripts/proxy-env.sh（flclash 127.0.0.1:7890）
set -uo pipefail
export PATH="/usr/bin:/bin:/usr/local/bin:${HOME}/bin:${PATH}"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"
export GIT_HTTP_PROXY="$http_proxy"
export GIT_HTTPS_PROXY="$https_proxy"

DEST="${AVIUM_DEST:-$ROOT/vendor/aviumui}"
ORG="https://github.com/AviumUI"
BRANCH="${AVIUM_BRANCH:-avium-16.2}"
FALLBACK="${AVIUM_FALLBACK_BRANCH:-avium-16}"
mkdir -p "$DEST"

# 绝招=FeatureSettings；便利建议=AviumUseful/ExthmUseful；
# Settings 本体把这些入口挂进系统设置；其余为各开关/子页依赖。
ITEMS=(
  # —— 设置 UI 本体与入口 ——
  "android_packages_apps_Settings"
  "android_packages_apps_FeatureSettings"
  "android_packages_apps_AviumUseful"
  "android_packages_apps_ExthmUseful"
  "android_packages_apps_SystemUITools"
  "android_packages_apps_LineageParts"
  "android_lineage-sdk"
  "android_packages_resources_devicesettings"
  "android_packages_overlays_Lineage"
  "android_vendor_lineage"

  # —— 绝招子功能依赖 ——
  "android_packages_apps_AviumLyricBarCore"          # 状态栏歌词
  "android_packages_apps_AviumLockscreenEdit"        # 万象时钟
  "AviumLockscreenStore"
  "android_packages_apps_AviumSystemUIEX"            # 快捷设置/手势等
  "android_packages_apps_DepthWallpaperHelper"       # 景深壁纸
  "android_packages_apps_ScreenshotEdit"             # 截图相关
  "android_packages_apps_Launcher3"                  # 桌面过渡模糊/更多桌面设置
  "android_external_blurview"
  "android_frameworks_libs_systemui"
  "android_frameworks_base"                          # SystemUI/framework 实现
  "android_frameworks_native"
  "android_system_security"                          # TEE / KeyAttestation 相关
  "android_packages_modules_Wifi"                    # 强制 6GHz 热点
  "android_packages_apps_MoonOCR"
  "android_packages_apps_MoonWidget"
  "android_packages_apps_GameSpace"
  "android_packages_apps_ColumbusService"
  "android_packages_apps_ParanoidSense"
  "android_packages_apps_PocketMode"
  "android_packages_apps_OmniJaws"
  "android_packages_apps_Starmoment"
  "android_packages_apps_CatShare"
  "android_packages_apps_BtHelper"
  "android_packages_apps_Note"
  "android_packages_apps_AviumSetup"
  "android_packages_apps_AviumFreeWindow"
  "android_vendor_avium"
  "android_manifests"
)

clone_one() {
  local repo="$1"
  local dir="$DEST/$repo"
  local url="$ORG/$repo.git"
  local branch="$BRANCH"

  if ! git ls-remote --exit-code --heads "$url" "$branch" >/dev/null 2>&1; then
    if git ls-remote --exit-code --heads "$url" "$FALLBACK" >/dev/null 2>&1; then
      branch="$FALLBACK"
      echo "[avium-settings] $repo 无 $BRANCH，改用 $branch"
    else
      echo "[avium-settings] SKIP $repo（无 $BRANCH/$FALLBACK）" >&2
      return 1
    fi
  fi

  if [[ -d "$dir/.git" ]]; then
    echo "[avium-settings] update $repo ($branch)"
    git -C "$dir" remote set-url origin "$url" || true
    if ! git -C "$dir" fetch --depth 1 origin "$branch"; then
      return 1
    fi
    git -C "$dir" checkout -f -B "$branch" FETCH_HEAD
    git -C "$dir" reset --hard FETCH_HEAD
    git -C "$dir" clean -fdx || true
  else
    rm -rf "$dir"
    echo "[avium-settings] clone $repo -b $branch (proxy=$http_proxy)"
    # Settings / Launcher3 / frameworks 较大
    case "$repo" in
      android_packages_apps_Settings|android_packages_apps_Launcher3|android_frameworks_base|android_vendor_lineage)
        git clone --filter=blob:none --depth 1 -b "$branch" "$url" "$dir"
        ;;
      *)
        git clone --depth 1 -b "$branch" "$url" "$dir"
        ;;
    esac
  fi
  echo "[avium-settings] OK $repo $(git -C "$dir" rev-parse --short HEAD) ($branch)"
}

echo "[avium-settings] proxy=$http_proxy dest=$DEST"
failed=0
for repo in "${ITEMS[@]}"; do
  if ! clone_one "$repo"; then
    echo "[avium-settings] FAIL $repo"
    failed=$((failed + 1))
  fi
done

echo "[avium-settings] done failed=$failed"
for repo in "${ITEMS[@]}"; do
  d="$DEST/$repo"
  [[ -d $d/.git ]] || { echo "MISSING $repo"; continue; }
  printf '%-50s %-12s %s  ' "$repo" "$(git -C "$d" branch --show-current)" "$(git -C "$d" rev-parse --short HEAD)"
  du -sh "$d" | awk '{print $1}'
done
