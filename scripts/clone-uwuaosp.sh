#!/usr/bin/env bash
# Clone uwuAOSP fork repos into ~/uwuaosp/ for apply-aurora-uwuaosp-plus.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"

UWUAOSP_ROOT="${UWUAOSP_ROOT:-$HOME/uwuaosp}"
BRANCH="${UWUAOSP_BRANCH:-uwu-16.2}"
ORG="https://github.com/uwuAOSP"

declare -A REPOS=(
  ["frameworks/base"]="platform_frameworks_base"
  ["frameworks/native"]="platform_frameworks_native"
  ["frameworks/opt/telephony"]="platform_frameworks_opt_telephony"
  ["packages/apps/Launcher3"]="platform_packages_apps_Launcher3"
  ["packages/apps/ThemePicker"]="platform_packages_apps_ThemePicker"
  ["packages/apps/WallpaperPicker2"]="platform_packages_apps_WallpaperPicker2"
  ["packages/apps/uwuSettingsExt"]="platform_packages_apps_uwuSettingsExt"
  ["packages/apps/LyricFetchExt"]="platform_packages_apps_LyricFetchExt"
  ["packages/apps/uwuClocks"]="platform_packages_apps_uwuClocks"
  ["vendor/custom"]="platform_vendor_custom"
  ["vendor/pixel/clocks"]="platform_vendor_pixel_clocks"
  ["device/custom/sepolicy"]="platform_device_custom_sepolicy"
  ["system/core"]="platform_system_core"
  ["system/security"]="platform_system_security"
  ["system/sepolicy"]="platform_system_sepolicy"
)

mkdir -p "$UWUAOSP_ROOT"

clone_one() {
  local relpath="$1"
  local repo="$2"
  local dst="$UWUAOSP_ROOT/$relpath"
  if [[ -d "$dst/.git" ]]; then
    echo "[clone-uwuaosp] 已存在: $relpath"
    return 0
  fi
  mkdir -p "$(dirname "$dst")"
  echo "[clone-uwuaosp] git clone -b $BRANCH $ORG/$repo -> $relpath"
  git clone --depth 1 -b "$BRANCH" "$ORG/$repo.git" "$dst"
}

for relpath in "${!REPOS[@]}"; do
  clone_one "$relpath" "${REPOS[$relpath]}"
done

# vendor/custom-preference lives inside vendor/custom on uwuAOSP
if [[ -d "$UWUAOSP_ROOT/vendor/custom/custom-preference" ]]; then
  ln -sfn custom/custom-preference "$UWUAOSP_ROOT/vendor/custom-preference"
  echo "[clone-uwuaosp] symlink vendor/custom-preference"
elif [[ -d "$UWUAOSP_ROOT/vendor/custom-preference" ]]; then
  echo "[clone-uwuaosp] vendor/custom-preference OK"
else
  echo "[clone-uwuaosp] WARN: vendor/custom-preference 未找到，请检查 vendor/custom 结构" >&2
fi

echo "[clone-uwuaosp] 完成: $UWUAOSP_ROOT"
