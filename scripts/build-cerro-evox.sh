#!/usr/bin/env bash
# 在 EvolutionX_src 树编译 cerro 完整 Evolution X ROM（圆角 QS，便于与 AuroraAOSP 对比测试）
#
# 用法:
#   bash scripts/build-cerro-evox.sh              # 默认 userdebug + -j14
#   bash scripts/build-cerro-evox.sh user         # user 版
#   JOBS=8 bash scripts/build-cerro-evox.sh
#
# 环境变量:
#   EVOX_SRC=/home/rong/EvolutionX_src
#   JOBS=14
#   LOG=/home/rong/AuroraAOSP/build-evox-cerro-$(date +%Y%m%d-%H%M%S).log
set -e

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EVOX_SRC="${EVOX_SRC:-/home/rong/EvolutionX_src}"
VARIANT="${1:-userdebug}"
JOBS="${JOBS:-14}"
LOG="${LOG:-$ROOT/build-evox-cerro-$(date +%Y%m%d-%H%M%S).log}"

if [[ ! -d "$EVOX_SRC/build" ]]; then
  echo "[build-evox] 错误: Evolution X 源码未就绪: $EVOX_SRC" >&2
  echo "[build-evox] 先运行: bash $ROOT/scripts/fetch-evolution-x-source.sh" >&2
  exit 1
fi

if [[ ! -d "$EVOX_SRC/device/nubia/cerro" ]]; then
  echo "[build-evox] 错误: 未找到 cerro 设备树，请检查 EvoX local manifest" >&2
  exit 1
fi

LUNCH="lineage_cerro-bp4a-${VARIANT}"
echo "[build-evox] 目标: $LUNCH"
echo "[build-evox] 日志: $LOG"
echo "[build-evox] 并行: -j${JOBS}"

cd "$EVOX_SRC"
source build/envsetup.sh
breakfast "$LUNCH"

echo "[build-evox] 开始 mka evolution -j${JOBS} ..."
mka evolution -j"${JOBS}" 2>&1 | tee "$LOG"

shopt -s nullglob
zips=(
  "$EVOX_SRC/out/target/product/cerro"/EvolutionX-*.zip
  "$EVOX_SRC/out/target/product/cerro"/evolution-*.zip
)
ZIP=""
if ((${#zips[@]})); then
  # 取最新修改的包
  ZIP="$(ls -t "${zips[@]}" | head -1)"
fi
if [[ -n "${ZIP:-}" && -f "$ZIP" ]]; then
  ln -sfn "$ZIP" "$ROOT/evox-cerro-latest.zip"
  echo "[build-evox] 完成: $ZIP"
  echo "[build-evox] 快捷链接: $ROOT/evox-cerro-latest.zip"
else
  echo "[build-evox] 警告: 未在 out/target/product/cerro 找到 EvolutionX-*.zip，请检查日志" >&2
  exit 1
fi
