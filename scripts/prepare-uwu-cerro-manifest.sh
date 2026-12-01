#!/usr/bin/env bash
# 把 cerro 的 local manifest 挂进当前 uwuAOSP 源码的 .repo，便于随后 repo sync。
# 不会自动 sync，也不会自动 migrate。
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
SRC_XML="$ROOT/local_manifests/cerro.xml"
DEST_DIR="$SOURCE_DIR/.repo/local_manifests"
DEST_XML="$DEST_DIR/cerro.xml"

if [[ ! -f "$SRC_XML" ]]; then
  echo "[prepare-uwu-cerro] 找不到 $SRC_XML" >&2
  exit 1
fi
if [[ ! -d "$SOURCE_DIR/.repo" ]]; then
  echo "[prepare-uwu-cerro] 找不到 $SOURCE_DIR/.repo，请先 bash scripts/init-uwu-source.sh" >&2
  exit 1
fi

mkdir -p "$DEST_DIR"
cp "$SRC_XML" "$DEST_XML"
echo "[prepare-uwu-cerro] 已写入 $DEST_XML"
echo "[prepare-uwu-cerro] 下一步请在源码树同步设备树（不会由本脚本自动执行）:"
echo "  cd $SOURCE_DIR"
echo "  repo sync -c -j$(nproc) --force-sync --no-clone-bundle --no-tags --optimized-fetch --prune"
echo "[prepare-uwu-cerro] 同步完成后，按官方 bringup 把 Lineage 产品迁成 uwu_cerro:"
echo "  source build/envsetup.sh"
echo "  uwu product migrate lineage apply --device cerro --type phone --telephony"
echo "[prepare-uwu-cerro] 然后再编译:"
echo "  bash $ROOT/scripts/build-cerro.sh"
echo "官方文档: https://uwuaosp.uwuniverse.org/en/guide/platform-manifests/uwu-17.0.html"
echo "         https://uwuaosp.uwuniverse.org/en/docs/bringup-17/"
echo "         https://uwuaosp.uwuniverse.org/en/docs/uni/"
