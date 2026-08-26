#!/usr/bin/env bash
# 准备 Gboard 预装 APK。优先级：
#   1) GBOARD_APK_SRC
#   2) 已存在 gboard.apk
#   3) InfinityX_cerro_src LatinImeGoogle.apk（与 InfinityX gboard.mk 同源）
#   4) adb pm path com.google.android.inputmethod.latin
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/devices/nubia/cerro/prebuilts/apps/Gboard/gboard.apk"
BP_IN="$ROOT/devices/nubia/cerro/prebuilts/apps/Gboard/Android.bp.in"
PKG=com.google.android.inputmethod.latin
INFINITYX_SRC="${INFINITYX_SRC:-/home/rong/InfinityX_cerro_src}"
IX_APK="$INFINITYX_SRC/vendor/google/gms/proprietary/product/app/LatinImeGoogle/LatinImeGoogle.apk"

mkdir -p "$(dirname "$DEST")"

install_bp() {
  if [[ -f "$BP_IN" ]]; then
    install -D "$BP_IN" "$(dirname "$DEST")/Android.bp"
  fi
}

sync_to_source() {
  local src_dir="${SOURCE_DIR:-$ROOT/source}/device/nubia/cerro/prebuilts/apps/Gboard"
  if [[ -d "${SOURCE_DIR:-$ROOT/source}/device/nubia/cerro" ]]; then
    mkdir -p "$src_dir"
    cp -a "$DEST" "$src_dir/gboard.apk"
    [[ -f "$(dirname "$DEST")/Android.bp" ]] && cp -a "$(dirname "$DEST")/Android.bp" "$src_dir/"
  fi
}

# hiddenAPI allowlist（Gboard 需要）
install_hiddenapi_allowlist() {
  local src="$INFINITYX_SRC/vendor/google/gms/proprietary/system/etc/sysconfig/google-hiddenapi-package-allowlist.xml"
  local dst_dev="$ROOT/devices/nubia/cerro/prebuilts/apps/Gboard/google-hiddenapi-package-allowlist.xml"
  [[ -f "$src" ]] || return 0
  cp -a "$src" "$dst_dev"
  local src_tree="${SOURCE_DIR:-$ROOT/source}"
  if [[ -d "$src_tree/device/nubia/cerro" ]]; then
    mkdir -p "$src_tree/device/nubia/cerro/prebuilts/apps/Gboard"
    cp -a "$src" "$src_tree/device/nubia/cerro/prebuilts/apps/Gboard/"
  fi
}

if [[ -n "${GBOARD_APK_SRC:-}" && -f "$GBOARD_APK_SRC" ]]; then
  cp -a "$GBOARD_APK_SRC" "$DEST"
  install_bp
  install_hiddenapi_allowlist
  sync_to_source
  echo "[fetch-gboard] -> $DEST (from GBOARD_APK_SRC)"
  exit 0
fi

if [[ -f "$DEST" ]]; then
  install_bp
  install_hiddenapi_allowlist
  sync_to_source
  echo "[fetch-gboard] 已存在 $DEST"
  exit 0
fi

if [[ -f "$IX_APK" ]]; then
  cp -a "$IX_APK" "$DEST"
  install_bp
  install_hiddenapi_allowlist
  sync_to_source
  echo "[fetch-gboard] -> $DEST (from InfinityX LatinImeGoogle)"
  exit 0
fi

if command -v adb >/dev/null 2>&1; then
  serial="${ADB_SERIAL:-}"
  adb_args=()
  [[ -n "$serial" ]] && adb_args+=(-s "$serial")
  if adb "${adb_args[@]}" get-state >/dev/null 2>&1; then
    apk_path=$(adb "${adb_args[@]}" shell pm path "$PKG" 2>/dev/null | head -1 | sed 's/package://')
    if [[ -n "$apk_path" ]]; then
      adb "${adb_args[@]}" pull "$apk_path" "$DEST"
      install_bp
      install_hiddenapi_allowlist
      sync_to_source
      echo "[fetch-gboard] -> $DEST (adb pull)"
      exit 0
    fi
  fi
fi

cat >&2 <<EOF
[fetch-gboard] 未找到 Gboard APK。
请任选其一：
  1) 将官方 / InfinityX LatinImeGoogle APK 放到: $DEST
  2) export GBOARD_APK_SRC=/path/to/gboard.apk && bash $0
  3) 确保 InfinityX_cerro_src 含 vendor/google/gms/.../LatinImeGoogle.apk
  4) 手机已装 Gboard 时用 adb 拉取
EOF
exit 1
