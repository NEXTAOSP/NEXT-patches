#!/usr/bin/env bash
# 编译前快速校验 cerro 预装 APK，避免 Soong 跑一小时后才失败。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
PRE="$SOURCE_DIR/device/nubia/cerro/prebuilts/apps"
CHECK="$SOURCE_DIR/build/soong/scripts/check_prebuilt_presigned_apk.py"
AAPT2="$SOURCE_DIR/out/host/linux-x86/bin/aapt2"
ZIPALIGN="$SOURCE_DIR/out/host/linux-x86/bin/zipalign"

if [[ ! -f "$CHECK" ]]; then
  echo "[validate-prebuilts] 跳过：源码树未就绪 ($CHECK)" >&2
  exit 0
fi

if [[ ! -x "$AAPT2" ]] || [[ ! -x "$ZIPALIGN" ]]; then
  echo "[validate-prebuilts] 跳过：out/host 工具未就绪 (aapt2/zipalign)，bootstrap 后再校验" >&2
  exit 0
fi

if [[ ! -d "$PRE" ]]; then
  echo "[validate-prebuilts] 无 prebuilts 目录，跳过" >&2
  exit 0
fi

echo "[validate-prebuilts] 检查 Android.bp 引用的 APK ..."
fail=0
while IFS= read -r apk_rel; do
  [[ -z "$apk_rel" ]] && continue
  apk="$PRE/${apk_rel#*/apps/}"
  if [[ ! -f "$apk" ]]; then
    echo "[validate-prebuilts] ERROR: Android.bp 引用但文件不存在: $apk_rel" >&2
    fail=1
    continue
  fi
  preprocessed=""
  skip=""
  bp_ctx=$(grep -A10 "apk: \"${apk_rel#*/apps/}\"" "$PRE/Android.bp" || true)
  if grep -q 'certificate: "platform"' <<<"$bp_ctx"; then
    echo "[validate-prebuilts] skip (platform resign): $(basename "$apk")"
    continue
  fi
  if grep -q 'preprocessed: true' <<<"$bp_ctx"; then
    preprocessed="--preprocessed"
  fi
  if grep -q 'skip_preprocessed_apk_checks: true' <<<"$bp_ctx"; then
    skip="--skip-preprocessed-apk-checks"
  fi
  stamp=$(mktemp)
  if ! python3 "$CHECK" --aapt2 "$AAPT2" --zipalign "$ZIPALIGN" $preprocessed $skip "$apk" "$stamp" 2>&1; then
    echo "[validate-prebuilts] ERROR: $apk" >&2
    fail=1
  else
    echo "[validate-prebuilts] ok: $(basename "$apk")"
  fi
  rm -f "$stamp"
done < <(grep -E '^\s*apk:' "$PRE/Android.bp" | sed -E 's/.*apk: "([^"]+)".*/\1/')

if [[ "$fail" -ne 0 ]]; then
  echo "[validate-prebuilts] 失败。见 devices/nubia/cerro/POLICY.md" >&2
  exit 1
fi
echo "[validate-prebuilts] 全部通过"
