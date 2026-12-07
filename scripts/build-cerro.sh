#!/usr/bin/env bash
# 为 nubia Z60 Ultra (cerro) 打 AuroraAOSP OTA 包（上游基线：uwuAOSP 17.0）。
# https://uwuaosp.uwuniverse.org/en/guide/platform-manifests/uwu-17.0.html
# https://uwuaosp.uwuniverse.org/en/docs/uni/
#
#   source build/envsetup.sh
#   lunch aurora_cerro-cp2a-userdebug
#   uni -jN otapackage
#
# 实际编译在用户级 systemd 服务里运行（scripts/start-uwu-build.py），
# 不在当前 shell 里持有长编译进程。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
JOBS="${JOBS:-12}"
LUNCH_TARGET="${LUNCH_TARGET:-aurora_cerro-cp2a-userdebug}"

if [[ ! -f "$SOURCE_DIR/build/envsetup.sh" ]]; then
  echo "[build-cerro] 错误: 源码未就绪，请先 bash scripts/init-uwu-source.sh" >&2
  exit 1
fi

# 确保 cerro.xml 已挂到 source/.repo/local_manifests（不会自动 repo sync）。
bash "$ROOT/scripts/prepare-uwu-cerro-manifest.sh"

if [[ ! -d "$SOURCE_DIR/device/nubia/cerro" ]]; then
  echo "[build-cerro] 错误: 缺少 device/nubia/cerro。" >&2
  echo "[build-cerro] 请先在 $SOURCE_DIR 执行 repo sync，再用官方 uwuCLI 迁移:" >&2
  echo "  source build/envsetup.sh" >&2
  echo "  uwu product migrate lineage apply --device cerro --type phone --telephony" >&2
  echo "参见 https://uwuaosp.uwuniverse.org/en/docs/bringup-17/" >&2
  exit 1
fi

if [[ -x "$ROOT/scripts/validate-cerro-prebuilts.sh" ]]; then
  bash "$ROOT/scripts/validate-cerro-prebuilts.sh" || {
    echo "[build-cerro] 预装 APK 校验失败" >&2
    exit 1
  }
fi

echo "[build-cerro] 按官方路径启动: lunch $LUNCH_TARGET && uni -j${JOBS} otapackage"
python3 "$ROOT/scripts/start-uwu-build.py" \
  --product "$LUNCH_TARGET" \
  --jobs "$JOBS" \
  --unbounded \
  --stop-oomd \
  otapackage
