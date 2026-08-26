#!/usr/bin/env bash
# 重新拉取 AviumUI 上游到 vendor/aviumui（默认 avium-16.2）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"

DEST="${AVIUM_DEST:-$ROOT/vendor/aviumui}"
ORG="https://github.com/AviumUI"
BRANCH="${AVIUM_BRANCH:-avium-16.2}"
# ExthmUseful 上游默认仍可能是 avium-16
FALLBACK_BRANCH="${AVIUM_FALLBACK_BRANCH:-avium-16}"

# 绝招/便利建议/设置扩展 + 手机 dump 组件 + 依赖
# 完整套件也可用: scripts/fetch-avium-settings-suite.sh
REPOS=(
  android_frameworks_base
  android_frameworks_native
  android_frameworks_libs_systemui
  android_manifests
  android_vendor_avium
  android_vendor_lineage
  android_lineage-sdk
  android_system_security
  android_external_blurview
  android_packages_apps_Settings
  android_packages_apps_FeatureSettings
  android_packages_apps_AviumUseful
  android_packages_apps_ExthmUseful
  android_packages_apps_SystemUITools
  android_packages_apps_LineageParts
  android_packages_apps_Launcher3
  android_packages_apps_ScreenshotEdit
  android_packages_apps_AviumFreeWindow
  android_packages_apps_AviumLockscreenEdit
  android_packages_apps_AviumLyricBarCore
  android_packages_apps_AviumSystemUIEX
  android_packages_apps_AviumSetup
  android_packages_apps_ColumbusService
  android_packages_apps_DepthWallpaperHelper
  android_packages_apps_GameSpace
  android_packages_apps_MoonOCR
  android_packages_apps_MoonWidget
  android_packages_apps_OmniJaws
  android_packages_apps_ParanoidSense
  android_packages_apps_PocketMode
  android_packages_apps_Starmoment
  android_packages_apps_CatShare
  android_packages_apps_BtHelper
  android_packages_apps_Note
  android_packages_modules_Wifi
  android_packages_resources_devicesettings
  android_packages_overlays_Lineage
  AviumLockscreenStore
)

mkdir -p "$DEST"
cd "$DEST"

clone_one() {
  local repo="$1"
  local dir="$repo"
  local branch="$BRANCH"
  local url="$ORG/$repo.git"

  # 探测分支
  if ! git ls-remote --exit-code --heads "$url" "$branch" >/dev/null 2>&1; then
    if git ls-remote --exit-code --heads "$url" "$FALLBACK_BRANCH" >/dev/null 2>&1; then
      branch="$FALLBACK_BRANCH"
      echo "[avium] $repo 无 $BRANCH，改用 $branch"
    else
      echo "[avium] 跳过 $repo：找不到 $BRANCH / $FALLBACK_BRANCH" >&2
      return 1
    fi
  fi

  if [[ -d "$dir/.git" ]]; then
    echo "[avium] re-fetch $dir ($branch)"
    git -C "$dir" remote set-url origin "$url"
    git -C "$dir" fetch --depth 1 origin "$branch"
    git -C "$dir" checkout -f -B "$branch" "FETCH_HEAD"
    git -C "$dir" reset --hard "FETCH_HEAD"
    git -C "$dir" clean -fdx
  else
    rm -rf "$dir"
    echo "[avium] clone $repo -b $branch"
    # frameworks_base 体积大：blob filter + sparse SystemUI 仍保留整树浅克隆以便 apply 脚本路径兼容
    if [[ "$repo" == "android_frameworks_base" ]]; then
      git clone --filter=blob:none --depth 1 -b "$branch" "$url" "$dir"
    else
      git clone --depth 1 -b "$branch" "$url" "$dir"
    fi
  fi
}

failed=0
for repo in "${REPOS[@]}"; do
  if ! clone_one "$repo"; then
    failed=$((failed + 1))
  fi
done

echo "[avium] 完成 -> $DEST (失败 $failed)"
du -sh "$DEST" 2>/dev/null || true
du -sh "$DEST"/* 2>/dev/null | sort -h | tail -20 || true
