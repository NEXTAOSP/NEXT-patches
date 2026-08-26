#!/usr/bin/env bash
# ASCP OS cerro 编译（envsetup 与 bash nounset 不兼容，勿开 set -u）
# 历史脚本曾面向 Lunaris lunch artist_cerro；迁 ASCP 后需确认 lunch 目标存在。
set -e

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"
# shellcheck source=unlimit-build-env.sh
source "$ROOT/scripts/unlimit-build-env.sh"
export PATH="$HOME/bin:$PATH"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VARIANT="${1:-va}"
JOBS="${JOBS:-14}"
# VoltageOS 17 cerro；可用 LUNCH_TARGET 覆盖
LUNCH_TARGET="${LUNCH_TARGET:-voltage_cerro-cp2a-user}"

if [[ ! -f "$SOURCE_DIR/build/envsetup.sh" ]]; then
  echo "[build-cerro] 错误: 源码未就绪，请先 bash scripts/init-source.sh（需 flclash 代理）"
  exit 1
fi

if [[ -x "$ROOT/scripts/prepare-build-swap.sh" ]]; then
  bash "$ROOT/scripts/prepare-build-swap.sh"
fi

if [[ ! -d "$SOURCE_DIR/device/nubia/cerro" ]]; then
  echo "[build-cerro] 错误: 缺少 device/nubia/cerro — 请确认 .repo/local_manifests/cerro.xml 并 repo sync" >&2
  exit 1
fi

bash "$ROOT/scripts/pull-chromium-webview-lfs.sh"

bash "$ROOT/scripts/validate-plasmaaosp-tree.sh"

if [[ "${SKIP_APPLY:-0}" != "1" ]]; then
  bash "$ROOT/scripts/apply-cerro-lunaris-build.sh"
else
  echo "[build-cerro] SKIP_APPLY=1，跳过 apply 链（直接编译）"
fi

if [[ -f "$ROOT/devices/nubia/cerro/prebuilts/apps/Gboard/gboard.apk" ]]; then
  echo "[build-cerro] Gboard 预装 APK 已就绪"
elif [[ -x "$ROOT/scripts/fetch-gboard-prebuilt.sh" ]]; then
  bash "$ROOT/scripts/fetch-gboard-prebuilt.sh" || echo "[build-cerro] WARN: 无 Gboard APK，将保留 AOSP LatinIME" >&2
fi

if ! bash "$ROOT/scripts/validate-cerro-prebuilts.sh"; then
  echo "[build-cerro] 预装 APK 校验失败" >&2
  exit 1
fi

cd "$SOURCE_DIR"

if [[ ! -f vendor/lineage-priv/keys/releasekey.pk8 ]]; then
  echo "[build-cerro] 生成签名密钥 (openssl)..."
  mkdir -p vendor/lineage-priv/keys
  subj='/C=US/ST=California/L=Mountain View/O=PlasmaAOSP/CN=PlasmaAOSP/emailAddress=dev@localhost'
  for k in releasekey platform shared media networkstack; do
    openssl genrsa -out "vendor/lineage-priv/keys/$k.pem" 4096
    openssl pkcs8 -topk8 -inform PEM -outform DER \
      -in "vendor/lineage-priv/keys/$k.pem" \
      -out "vendor/lineage-priv/keys/$k.pk8" -nocrypt
    openssl req -new -x509 -key "vendor/lineage-priv/keys/$k.pem" \
      -out "vendor/lineage-priv/keys/$k.x509.pem" -days 10000 -subj "$subj"
    rm -f "vendor/lineage-priv/keys/$k.pem"
  done
fi

export WITH_GMS=false
if [[ "$VARIANT" == "gms" || "$VARIANT" == "GMS" ]]; then
  export WITH_GMS=true
fi

export LINEAGE_BUILD=cerro

set +e
# shellcheck disable=SC1091
source build/envsetup.sh
set -e

echo "[build-cerro] lunch $LUNCH_TARGET"
if ! lunch "$LUNCH_TARGET"; then
  echo "[build-cerro] lunch 失败。可用: LUNCH_TARGET=... bash scripts/build-cerro.sh" >&2
  exit 1
fi

echo "[build-cerro] 开始 m bacon -j${JOBS} ($(date -Iseconds))"
m bacon -j"$JOBS"

echo "[build-cerro] 输出: $SOURCE_DIR/out/target/product/cerro/"
