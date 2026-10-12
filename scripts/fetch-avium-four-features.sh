#!/usr/bin/env bash
# 四功能移植对照：补全 AAR、Flyme-FreeForm 源码、Lineage Xiaomi parts（优化配置对照）
# 不碰 source/，不影响正在编的 bacon。
set -uo pipefail
export PATH="/usr/bin:/bin:/usr/local/bin:${HOME}/bin:${PATH}"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"
export GIT_HTTP_PROXY="$http_proxy"
export GIT_HTTPS_PROXY="$https_proxy"

DEST="${AVIUM_FOUR_DEST:-$ROOT/reference/feature-mirrors/avium-four}"
AVIUM="$ROOT/vendor/aviumui"
mkdir -p "$DEST"

clone_git() {
  local url="$1" dir="$2" branch="${3:-}"
  if [[ -d "$dir/.git" ]]; then
    echo "[avium-four] update $dir"
    git -C "$dir" remote set-url origin "$url" || true
    if [[ -n "$branch" ]]; then
      git -C "$dir" fetch --depth 1 origin "$branch" && git -C "$dir" checkout -f -B "$branch" FETCH_HEAD
    else
      git -C "$dir" fetch --depth 1 origin && git -C "$dir" reset --hard FETCH_HEAD
    fi
    return 0
  fi
  rm -rf "$dir"
  echo "[avium-four] clone $url -> $dir"
  if [[ -n "$branch" ]]; then
    git clone --depth 1 -b "$branch" "$url" "$dir"
  else
    git clone --depth 1 "$url" "$dir"
  fi
}

echo "[avium-four] proxy=$http_proxy dest=$DEST"

# SystemUIEX 编译缺的 AAR
AAR_DIR="$AVIUM/android_packages_apps_AviumSystemUIEX/app/src/main/libs"
AAR="$AAR_DIR/accompanist-drawablepainter-0.37.3.aar"
mkdir -p "$AAR_DIR"
if [[ ! -f "$AAR" ]]; then
  echo "[avium-four] download accompanist-drawablepainter AAR"
  curl -fsSL --proxy "$http_proxy" \
    -o "$AAR" \
    "https://repo1.maven.org/maven2/com/google/accompanist/accompanist-drawablepainter/0.37.3/accompanist-drawablepainter-0.37.3.aar" \
    || echo "[avium-four] FAIL accompanist AAR" >&2
else
  echo "[avium-four] AAR already present"
fi
cp -a "$AAR" "$DEST/" 2>/dev/null || true

# FreeWindow 上游源码（Avium 仓只有 APK）
clone_git "https://github.com/Live-Block/Flyme-FreeForm.git" "$DEST/Flyme-FreeForm" "" \
  || clone_git "https://github.com/live-block/Flyme-FreeForm.git" "$DEST/Flyme-FreeForm" "" \
  || true

if ! clone_git "https://github.com/LineageOS/android_device_xiaomi_sm8250-common.git" \
    "$DEST/xiaomi-sm8250-common-l20" "lineage-20"; then
  echo "[avium-four] WARN sm8250-common lineage-20 (thermal parts)" >&2
fi

# Avium sepolicy 设备侧（FeatureSettings / Useful 特权）
clone_git "https://github.com/AviumUI/android_device_lineage_sepolicy.git" \
  "$DEST/android_device_lineage_sepolicy" "avium-16.2" || true

echo "[avium-four] suite apps present?"
for r in \
  android_packages_apps_FeatureSettings \
  android_packages_apps_AviumUseful \
  android_packages_apps_AviumSystemUIEX \
  android_packages_apps_AviumFreeWindow \
  android_packages_resources_devicesettings \
  android_frameworks_base
do
  if [[ -d "$AVIUM/$r/.git" ]]; then
    printf 'OK  %-50s %s\n' "$r" "$(git -C "$AVIUM/$r" rev-parse --short HEAD)"
  else
    echo "MISSING $r"
  fi
done

echo "[avium-four] mirrors:"
du -sh "$DEST"/* 2>/dev/null || true
ls -l "$AAR" 2>/dev/null || echo "no AAR"
echo "[avium-four] done"
