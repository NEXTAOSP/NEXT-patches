#!/usr/bin/env bash
# 下载 InfinityX QS / 灵动岛（AxDynamicBar）移植所需上游到 reference/feature-mirrors/infinityx
# frameworks_base / Settings / Launcher3 / InfinitySuite 在 gitea LFS；其余在 GitHub ProjectInfinity-X
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"
export GIT_HTTP_PROXY="$http_proxy" GIT_HTTPS_PROXY="$https_proxy"
# gitea.com LFS often breaks OpenSSL EOF via some proxies; allow insecure TLS for this mirror only
export GIT_SSL_NO_VERIFY="${GIT_SSL_NO_VERIFY:-1}"
git config --global --replace-all http.sslVerify false 2>/dev/null || true

DEST="${INFINITYX_MIRROR:-$ROOT/reference/feature-mirrors/infinityx}"
GH="https://github.com/ProjectInfinity-X"
LFS="https://gitea.com/projectInfinity-x"
BRANCH="${INFINITYX_BRANCH:-16}"
mkdir -p "$DEST"

# path|url|branch
ITEMS=(
  "frameworks_base|$LFS/frameworks_base.git|$BRANCH"
  "packages_apps_Settings|$LFS/packages_apps_Settings.git|$BRANCH"
  "packages_apps_Launcher3|$LFS/packages_apps_Launcher3.git|$BRANCH"
  "packages_apps_InfinitySuite|$LFS/packages_apps_InfinitySuite.git|$BRANCH"
  "frameworks_libs_systemui|$GH/frameworks_libs_systemui.git|$BRANCH"
  "vendor_infinity|$GH/vendor_infinity.git|$BRANCH"
  "vendor_support|$GH/vendor_support.git|$BRANCH"
  "vendor_extras|$GH/vendor_extras.git|$BRANCH"
  "custom-sdk|$GH/custom-sdk.git|$BRANCH"
  "packages_apps_LMOFreeform|$GH/packages_apps_LMOFreeform.git|$BRANCH"
  "packages_apps_Parts|$GH/packages_apps_Parts.git|$BRANCH"
  "packages_services_AxQuickLook|$GH/packages_services_AxQuickLook.git|$BRANCH"
  "packages_apps_ThemeStore|$GH/packages_apps_ThemeStore.git|$BRANCH"
  "external_FadingEdgeLayout|$GH/external_FadingEdgeLayout.git|$BRANCH"
  "manifest|$GH/manifest.git|$BRANCH"
)

clone_one() {
  local name="$1" url="$2" branch="$3"
  local dir="$DEST/$name"
  if [[ -d "$dir/.git" ]]; then
    echo "[ix-mirror] update $name ($branch)"
    git -C "$dir" remote set-url origin "$url" || true
    if git -C "$dir" fetch --depth 1 origin "$branch"; then
      git -C "$dir" checkout -f -B "$branch" FETCH_HEAD
      git -C "$dir" reset --hard FETCH_HEAD
      echo "[ix-mirror] OK $name $(git -C "$dir" rev-parse --short HEAD)"
      return 0
    fi
    echo "[ix-mirror] FAIL fetch $name" >&2
    return 1
  fi
  rm -rf "$dir"
  echo "[ix-mirror] clone $name -b $branch"
  case "$name" in
    frameworks_base|packages_apps_Settings|packages_apps_Launcher3)
      git clone --filter=blob:none --depth 1 -b "$branch" "$url" "$dir"
      ;;
    *)
      git clone --depth 1 -b "$branch" "$url" "$dir"
      ;;
  esac
}

echo "[ix-mirror] proxy=$http_proxy dest=$DEST"
failed=0
for item in "${ITEMS[@]}"; do
  IFS='|' read -r name url branch <<<"$item"
  if ! clone_one "$name" "$url" "$branch"; then
    failed=$((failed + 1))
  fi
done

# 快速索引：灵动岛 / QS 路径是否存在
if [[ -d "$DEST/frameworks_base" ]]; then
  echo "[ix-mirror] axdynamicbar paths:"
  find "$DEST/frameworks_base/packages/SystemUI" -type d -name 'axdynamicbar' 2>/dev/null | head
  echo "[ix-mirror] qs/panels:"
  find "$DEST/frameworks_base/packages/SystemUI" -type d -path '*/qs/panels' 2>/dev/null | head
fi

echo "[ix-mirror] done failed=$failed"
du -sh "$DEST" 2>/dev/null || true
for item in "${ITEMS[@]}"; do
  IFS='|' read -r name _ _ <<<"$item"
  d="$DEST/$name"
  [[ -d $d/.git ]] || { echo "MISSING $name"; continue; }
  printf '%-40s %s  ' "$name" "$(git -C "$d" rev-parse --short HEAD)"
  du -sh "$d" | awk '{print $1}'
done
