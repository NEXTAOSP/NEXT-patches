#!/usr/bin/env bash
# AuroraOS cerro device optimization (OP12 SF/perf + thermal FPS + camera cpuset)
# Truth source: vendor/auroraos/device/cerro-opt/
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"

SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
OPT="$ROOT/vendor/auroraos/device/cerro-opt"
COMMON="$SOURCE_DIR/device/nubia/sm8650-common"
CERRO="$SOURCE_DIR/device/nubia/cerro"
VENDOR_COMMON="$SOURCE_DIR/vendor/nubia/sm8650-common"
VENDOR_CERRO="$SOURCE_DIR/vendor/nubia/cerro"

if [[ ! -d "$COMMON" ]]; then
  echo "[cerro-opt] 错误: 缺少 $COMMON — 请先 repo sync device/nubia/*" >&2
  exit 1
fi
if [[ ! -d "$CERRO" ]]; then
  echo "[cerro-opt] 错误: 缺少 $CERRO" >&2
  exit 1
fi

echo "[cerro-opt] SOURCE_DIR=$SOURCE_DIR"

# --- OP12 SF props ---
if patch_enabled CERRO_OP12_SF; then
  echo "[patch-toggles] ON  CERRO_OP12_SF"
  python3 "$OPT/patches/patch_common_vendor_prop.py" "$COMMON/vendor.prop" --sf-only
  python3 "$OPT/patches/patch_cerro_vendor_prop.py" "$CERRO/vendor.prop"
else
  echo "[patch-toggles] OFF CERRO_OP12_SF (skip)"
fi

# --- OP12 perf props + XML ---
if patch_enabled CERRO_OP12_PERF; then
  echo "[patch-toggles] ON  CERRO_OP12_PERF"
  python3 "$OPT/patches/patch_common_vendor_prop.py" "$COMMON/vendor.prop" --perf-only
  mkdir -p "$COMMON/configs/perf"
  cp -a "$OPT/configs/perf/perfboostsconfig.xml" "$COMMON/configs/perf/"
  cp -a "$OPT/configs/perf/perfconfigstore.xml" "$COMMON/configs/perf/"
  python3 "$OPT/patches/patch_common_mk_perf.py" "$COMMON/common.mk"
else
  echo "[patch-toggles] OFF CERRO_OP12_PERF (skip)"
fi

# --- thermal FPS map (peak 120) ---
if patch_enabled CERRO_THERMAL_FPS_ALIGN; then
  echo "[patch-toggles] ON  CERRO_THERMAL_FPS_ALIGN"
  DST_FPS=""
  for cand in \
    "$VENDOR_COMMON/proprietary/vendor/etc/display/thermallevel_to_fps.xml" \
    "$COMMON/configs/display/thermallevel_to_fps.xml"
  do
    if [[ -f "$cand" ]] || [[ -d "$(dirname "$cand")" ]]; then
      DST_FPS="$cand"
      break
    fi
  done
  if [[ -z "$DST_FPS" ]]; then
    mkdir -p "$COMMON/configs/display"
    DST_FPS="$COMMON/configs/display/thermallevel_to_fps.xml"
  fi
  mkdir -p "$(dirname "$DST_FPS")"
  cp -a "$OPT/configs/display/thermallevel_to_fps.xml" "$DST_FPS"
  echo "[cerro-opt] -> $DST_FPS"
else
  echo "[patch-toggles] OFF CERRO_THERMAL_FPS_ALIGN (skip)"
fi

# --- optional A16 thermal-engine overlay (if extracted) ---
if patch_enabled CERRO_THERMAL_ENGINE_A16; then
  TE_SRC="$OPT/overlays/thermal-engine.conf"
  if [[ -f "$TE_SRC" ]]; then
    echo "[patch-toggles] ON  CERRO_THERMAL_ENGINE_A16"
    TE_DST="$VENDOR_CERRO/proprietary/vendor/etc/thermal-engine.conf"
    if [[ -d "$(dirname "$TE_DST")" ]]; then
      cp -a "$TE_SRC" "$TE_DST"
      echo "[cerro-opt] -> $TE_DST"
    else
      echo "[cerro-opt] WARN: vendor cerro etc 不存在，跳过 thermal-engine" >&2
    fi
  else
    echo "[cerro-opt] WARN: $TE_SRC 不存在 — 先跑 scripts/extract-nebula-a16-camera-thermal.sh" >&2
  fi
else
  echo "[patch-toggles] OFF CERRO_THERMAL_ENGINE_A16 (skip)"
fi

# --- camera cpuset ---
if patch_enabled CERRO_CAMERA_CPUSET; then
  echo "[patch-toggles] ON  CERRO_CAMERA_CPUSET"
  python3 "$OPT/patches/patch_init_camera_cpuset.py" "$COMMON/rootdir/etc/init.target.rc"
else
  echo "[patch-toggles] OFF CERRO_CAMERA_CPUSET (skip)"
fi

# --- NubiaCamera bootstrap: init script + platform_app_36 sepolicy + use_aux ---
if patch_enabled CERRO_CAMERA_BOOTSTRAP; then
  echo "[patch-toggles] ON  CERRO_CAMERA_BOOTSTRAP"
  python3 "$OPT/patches/patch_cerro_camera_bootstrap.py" "$OPT" "$CERRO" "$COMMON"
else
  echo "[patch-toggles] OFF CERRO_CAMERA_BOOTSTRAP (skip)"
fi

# --- optional GPU mod props ---
if patch_enabled CERRO_GPU_MOD_PROPS; then
  echo "[patch-toggles] ON  CERRO_GPU_MOD_PROPS"
  python3 "$OPT/patches/patch_gpu_mod_props.py" "$COMMON/vendor.prop"
else
  echo "[patch-toggles] OFF CERRO_GPU_MOD_PROPS (skip)"
fi

# --- optional GPU mod blobs (default off; documented only unless files present) ---
if patch_enabled CERRO_GPU_MOD_BLOB; then
  BLOB_DIR="$OPT/overlays/gpu-mod-vendor"
  if [[ -d "$BLOB_DIR/lib64" ]]; then
    echo "[patch-toggles] ON  CERRO_GPU_MOD_BLOB"
    echo "[cerro-opt] WARN: 魔改 GPU .so 覆盖风险高；仅当 overlays/gpu-mod-vendor 已准备好" >&2
    # Intentionally not auto-rsyncing into proprietary vendor without explicit YES_GPU_BLOB=1
    if [[ "${YES_GPU_BLOB:-0}" == "1" ]]; then
      rsync -a "$BLOB_DIR/" "$VENDOR_COMMON/proprietary/vendor/"
      echo "[cerro-opt] GPU blobs rsynced into vendor/nubia/sm8650-common"
    else
      echo "[cerro-opt] 跳过实际拷贝。确认后: YES_GPU_BLOB=1 bash scripts/apply-aurora-cerro-device-opt.sh" >&2
    fi
  else
    echo "[cerro-opt] CERRO_GPU_MOD_BLOB=1 但缺少 $BLOB_DIR — 见功能文档" >&2
  fi
else
  echo "[patch-toggles] OFF CERRO_GPU_MOD_BLOB (skip)"
fi

# --- A16 camera blob staging (if extract produced files) ---
if patch_enabled CERRO_CAMERA_A16_BLOBS; then
  CAM_STAGE="$OPT/overlays/camera-a16"
  if [[ -d "$CAM_STAGE" ]] && find "$CAM_STAGE" -type f -print -quit 2>/dev/null | grep -q .; then
    echo "[patch-toggles] ON  CERRO_CAMERA_A16_BLOBS"
    # Toggle already means "write". YES_CAMERA_A16=0 is an explicit skip;
    # default 1 so apply-all.sh actually lands A16 HAL/CHI/APK/ICP.
    if [[ "${YES_CAMERA_A16:-1}" == "1" ]]; then
      python3 "$OPT/patches/patch_cerro_camera_elf.py" "$CAM_STAGE" || true
      # Only vendor/ + system/ trees — never rsync README/stamp junk into proprietary
      [[ -d "$CAM_STAGE/vendor" ]] && rsync -a --exclude '.plasma*' "$CAM_STAGE/vendor/" "$VENDOR_CERRO/proprietary/vendor/"
      [[ -d "$CAM_STAGE/system" ]] && rsync -a --exclude '.plasma*' "$CAM_STAGE/system/" "$VENDOR_CERRO/proprietary/system/"
      # legacy layout: files already under CAM_STAGE/vendor via old extract
      if [[ ! -d "$CAM_STAGE/vendor" ]] && [[ ! -d "$CAM_STAGE/system" ]]; then
        rsync -a --exclude 'EXTRACT-README.txt' --exclude '.plasma*' \
          "$CAM_STAGE/" "$VENDOR_CERRO/proprietary/"
      fi
      python3 "$OPT/patches/patch_cerro_camera_bp_elf.py" "$VENDOR_CERRO/Android.bp"
      echo "[cerro-opt] camera A16 staging rsynced -> vendor/nubia/cerro/proprietary"
      date -Iseconds > "$VENDOR_CERRO/.plasma-camera-a16-applied"
      echo "[cerro-opt] stamp: $VENDOR_CERRO/.plasma-camera-a16-applied"
    else
      echo "[cerro-opt] YES_CAMERA_A16=0 — skip writing proprietary" >&2
    fi
  else
    echo "[cerro-opt] CERRO_CAMERA_A16_BLOBS=1 但 staging 为空 — 先 extract-nebula-a16-camera-thermal.sh" >&2
  fi
else
  echo "[patch-toggles] OFF CERRO_CAMERA_A16_BLOBS (skip)"
fi

echo "[cerro-opt] done"

# Voltage + Artist slim.xml: no cuttlefish → soong fails on automotive_vsock_proxy
python3 "$OPT/patches/patch_automotive_vsock_no_cuttlefish.py" "$SOURCE_DIR"

# Trusty QEMU host stubs (phone builds don't need real qemu; unlocks soong graph)
mkdir -p "$SOURCE_DIR/vendor/auroraos/soong-stubs"
rsync -a "$ROOT/vendor/auroraos/soong-stubs/" "$SOURCE_DIR/vendor/auroraos/soong-stubs/"
echo "[cerro-opt] -> vendor/auroraos/soong-stubs/ (trusty qemu placeholders)"

# --- audio-kernel UAPI into generated_kernel_includes ---
if patch_enabled CERRO_AUDIO_UAPI; then
  echo "[patch-toggles] ON  CERRO_AUDIO_UAPI"
  SOONG_BP=""
  for cand in \
    "$SOURCE_DIR/vendor/lineage/build/soong/Android.bp" \
    "$SOURCE_DIR/vendor/onlyaosp_soong/Android.bp"
  do
    [[ -f "$cand" ]] && SOONG_BP="$cand" && break
  done
  if [[ -n "$SOONG_BP" ]]; then
    python3 "$OPT/patches/patch_soong_audio_uapi.py" "$SOONG_BP"
  else
    echo "[cerro-opt] WARN: soong Android.bp not found" >&2
  fi
else
  echo "[patch-toggles] OFF CERRO_AUDIO_UAPI (skip)"
fi
