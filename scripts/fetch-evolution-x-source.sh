#!/usr/bin/env bash
# 拉取 Evolution X 完整 AOSP 源码（官方 manifest + cerro 本地 manifest）
#
# 用法:
#   bash scripts/fetch-evolution-x-source.sh          # init + sync
#   bash scripts/fetch-evolution-x-source.sh init     # 仅 repo init
#   bash scripts/fetch-evolution-x-source.sh sync     # 仅 repo sync
#
# 环境变量:
#   EVOX_SRC=/path/to/tree        默认 /home/rong/EvolutionX_src
#   EVOLUTIONX_BRANCH=bka          manifest 分支（Android 16 / lineage-23.2）
#   EVOLUTIONX_CERRO_BRANCH=bka   cerro 设备树分支（与 Evo 设备仓对齐）
#   NUBIA_CERRO_FALLBACK_BRANCH=lineage-23.2  Evo 空仓时的 vendor/devicetrees 回退分支
#   REPO_JOBS=4                   repo sync 并行数（默认 4，j 太大易出错）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EVOX_SRC="${EVOX_SRC:-/home/rong/EvolutionX_src}"
EVOLUTIONX_BRANCH="${EVOLUTIONX_BRANCH:-bka}"
EVOLUTIONX_CERRO_BRANCH="${EVOLUTIONX_CERRO_BRANCH:-bka}"
NUBIA_CERRO_FALLBACK_BRANCH="${NUBIA_CERRO_FALLBACK_BRANCH:-lineage-23.2}"
REPO_JOBS="${REPO_JOBS:-4}"
MODE="${1:-all}"

if ! command -v repo >/dev/null 2>&1; then
  echo "[evo-x] 错误: 未找到 repo，请安装 Android repo 工具" >&2
  exit 1
fi

mkdir -p "$EVOX_SRC"
cd "$EVOX_SRC"

write_cerro_local_manifest() {
  mkdir -p .repo/local_manifests
  cat > .repo/local_manifests/cerro.xml <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<manifest>
    <!-- Nubia Z60 Ultra (cerro) — 使用主 manifest 已有的 evo-devices remote -->

    <project path="device/nubia/cerro"
            name="device_nubia_cerro"
            remote="evo-devices"
            revision="${EVOLUTIONX_CERRO_BRANCH}" />

    <project path="device/nubia/sm8650-common"
            name="device_nubia_sm8650-common"
            remote="evo-devices"
            revision="${EVOLUTIONX_CERRO_BRANCH}" />

    <project path="kernel/nubia/sm8650"
            name="kernel_nubia_sm8650"
            remote="evo-devices"
            revision="${EVOLUTIONX_CERRO_BRANCH}" />

    <project path="kernel/nubia/sm8650-devicetrees"
            name="nubia-sm8650-devs/android_kernel_nubia_sm8650-devicetrees"
            remote="github-non-los"
            revision="${NUBIA_CERRO_FALLBACK_BRANCH}" />

    <project path="kernel/nubia/sm8650-modules"
            name="kernel_nubia_sm8650-modules"
            remote="evo-devices"
            revision="${EVOLUTIONX_CERRO_BRANCH}" />

    <project path="vendor/nubia/cerro"
            name="nubia-sm8650-devs/proprietary_vendor_nubia_cerro"
            remote="github-non-los"
            revision="${NUBIA_CERRO_FALLBACK_BRANCH}" />

    <project path="vendor/nubia/sm8650-common"
            name="vendor_nubia_sm8650-common"
            remote="evo-devices"
            revision="${EVOLUTIONX_CERRO_BRANCH}" />

    <project path="packages/apps/NubiaParts"
            name="packages_apps_NubiaParts"
            remote="evo-devices"
            revision="${EVOLUTIONX_CERRO_BRANCH}" />
</manifest>
EOF
  echo "[evo-x] 已写入 .repo/local_manifests/cerro.xml (branch=${EVOLUTIONX_CERRO_BRANCH})"
}

do_init() {
  if [[ -d .repo ]]; then
    echo "[evo-x] .repo 已存在，跳过 repo init（删除 $EVOX_SRC/.repo 可重新 init）"
    write_cerro_local_manifest
    return 0
  fi
  echo "[evo-x] repo init -u https://github.com/Evolution-X/manifest -b ${EVOLUTIONX_BRANCH} --git-lfs"
  repo init -u https://github.com/Evolution-X/manifest -b "${EVOLUTIONX_BRANCH}" --git-lfs
  write_cerro_local_manifest
}

do_sync() {
  echo "[evo-x] repo sync -j${REPO_JOBS}（完整源码体积很大，请耐心等待）"
  repo sync -c -j"${REPO_JOBS}" --force-sync --no-clone-bundle --no-tags
  echo "[evo-x] sync 完成: $EVOX_SRC"
  echo "[evo-x] 编译示例:"
  echo "  cd $EVOX_SRC && source build/envsetup.sh"
  echo "  lunch lineage_cerro-bp4a-userdebug"
  echo "  m evolution"
}

case "$MODE" in
  init) do_init ;;
  sync) do_sync ;;
  all)
    do_init
    do_sync
    ;;
  *)
    echo "用法: $0 [init|sync|all]" >&2
    exit 1
    ;;
esac
