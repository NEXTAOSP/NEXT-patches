#!/usr/bin/env bash
# Extract thermal-engine.conf + camera-related vendor files from NebulaAIOS 2.0.13 A16 9008 pack
# into vendor/auroraos/device/cerro-opt/overlays/ for later apply (YES_CAMERA_A16=1 / CERRO_THERMAL_ENGINE_A16=1).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OPT="$ROOT/vendor/auroraos/device/cerro-opt"
STAGE_TE="$OPT/overlays/thermal-engine.conf"
STAGE_CAM="$OPT/overlays/camera-a16"
WORK="${CERRO_A16_WORK:-}"
if [[ -z "$WORK" ]]; then
  # /mnt/data 常不够放 12G super.img；默认可写到 $HOME
  avail_mnt=$(df -BG --output=avail /mnt/data 2>/dev/null | tail -1 | tr -dc '0-9' || echo 0)
  if [[ "${avail_mnt:-0}" -lt 40 ]]; then
    WORK="$HOME/nebula-a16-work"
  else
    WORK="$ROOT/reference/stock-nebula-2.0.13"
  fi
fi
ARCHIVE="${NEBULA_A16_7Z:-$ROOT/网络资源/努比亚Z60Ultra_9008线刷救砖包_NebulaAIOS2.0.13正式版_NX721J_安卓16_2026.7.14_未测试.7z}"

mkdir -p "$WORK" "$STAGE_CAM" "$(dirname "$STAGE_TE")"

if [[ ! -f "$ARCHIVE" ]]; then
  echo "[extract-a16] 错误: 找不到 $ARCHIVE" >&2
  exit 1
fi

echo "[extract-a16] WORK=$WORK"
echo "[extract-a16] 需要较大磁盘：super.img ≈12GB + 解包"

if [[ ! -f "$WORK/super.img" ]]; then
  echo "[extract-a16] 从 7z 抽出 super.img（耗时较长）..."
  7z e -y -o"$WORK" "$ARCHIVE" super.img
fi

SUPER="$WORK/super.img"
# sparse?
if command -v simg2img >/dev/null 2>&1; then
  if file "$SUPER" | grep -qi sparse; then
    echo "[extract-a16] simg2img..."
    simg2img "$SUPER" "$WORK/super.raw.img"
    SUPER="$WORK/super.raw.img"
  fi
fi

LPUNPACK=""
for c in lpunpack "$ROOT/source/out/host/linux-x86/bin/lpunpack" \
  "$ROOT/source-lunaris/out/host/linux-x86/bin/lpunpack"; do
  if command -v "$c" >/dev/null 2>&1 || [[ -x "$c" ]]; then
    LPUNPACK="$c"
    break
  fi
done

mkdir -p "$WORK/super_parts"
if [[ -n "$LPUNPACK" ]]; then
  if [[ ! -f "$WORK/super_parts/vendor_a.img" ]] && [[ ! -f "$WORK/super_parts/vendor.img" ]]; then
    echo "[extract-a16] lpunpack -> $WORK/super_parts"
    "$LPUNPACK" "$SUPER" "$WORK/super_parts"
  fi
else
  echo "[extract-a16] 未找到 lpunpack。尝试: apt/pacman 安装 android-tools，或先编 host 工具" >&2
  echo "[extract-a16] 也可手动把 vendor.img 放到 $WORK/super_parts/vendor.img 后重跑" >&2
fi

VENDOR_IMG=""
for cand in "$WORK/super_parts/vendor_a.img" "$WORK/super_parts/vendor.img" \
  "$WORK/super_parts/vendor_b.img"; do
  [[ -f "$cand" ]] && VENDOR_IMG="$cand" && break
done

if [[ -z "$VENDOR_IMG" ]]; then
  echo "[extract-a16] 错误: 无 vendor*.img。目录内容:" >&2
  ls -la "$WORK/super_parts" >&2 || true
  exit 1
fi

MNT="$WORK/mnt_vendor"
mkdir -p "$MNT"
already=0
if mountpoint -q "$MNT" 2>/dev/null; then
  already=1
else
  echo "[extract-a16] mount $VENDOR_IMG (可能需要 sudo)"
  if ! sudo mount -o ro,loop "$VENDOR_IMG" "$MNT"; then
    # try unsparsed
    if command -v simg2img >/dev/null 2>&1; then
      simg2img "$VENDOR_IMG" "$WORK/vendor.raw.img"
      sudo mount -o ro,loop "$WORK/vendor.raw.img" "$MNT"
    else
      exit 1
    fi
  fi
fi

cleanup() {
  if [[ "$already" -eq 0 ]] && mountpoint -q "$MNT" 2>/dev/null; then
    sudo umount "$MNT" || true
  fi
}
trap cleanup EXIT

# thermal
if [[ -f "$MNT/etc/thermal-engine.conf" ]]; then
  cp -a "$MNT/etc/thermal-engine.conf" "$STAGE_TE"
  echo "[extract-a16] -> $STAGE_TE"
else
  echo "[extract-a16] WARN: vendor 无 etc/thermal-engine.conf" >&2
fi

# camera-related paths matching proprietary-files style
mkdir -p "$STAGE_CAM/vendor"
copy_tree() {
  local rel=$1
  if [[ -e "$MNT/$rel" ]]; then
    mkdir -p "$STAGE_CAM/vendor/$(dirname "$rel")"
    cp -a "$MNT/$rel" "$STAGE_CAM/vendor/$rel"
    echo "[extract-a16] cam: vendor/$rel"
  fi
}

copy_tree etc/camera
copy_tree etc/thermal-engine.conf
# firmware camera / chi libs commonly under lib64
if [[ -d "$MNT/lib64/camera" ]]; then
  mkdir -p "$STAGE_CAM/vendor/lib64"
  rsync -a "$MNT/lib64/camera" "$STAGE_CAM/vendor/lib64/"
  echo "[extract-a16] cam: vendor/lib64/camera"
fi
for so in hw/camera.qcom.so hw/camera.qcom.sm8650.so hw/com.qti.chi.override.so hw/com.qti.chi.offline.so \
  libtensorflowlite_gpu_jni.so libtensorflowlite_jni.so; do
  if [[ -f "$MNT/lib64/$so" ]]; then
    mkdir -p "$STAGE_CAM/vendor/lib64/$(dirname "$so")"
    cp -a "$MNT/lib64/$so" "$STAGE_CAM/vendor/lib64/$so"
    echo "[extract-a16] cam: vendor/lib64/$so"
  fi
done

# Full Lineage proprietary-files camera set (CHI feature2 / ICP firmware / …)
# Previous extract only copied etc/camera + lib64/camera + a few HAL .so, so
# apply mixed A16 HAL with A15 feature2 and old CAMERA_ICP — preview/SAT break.
copy_from_prop_list() {
  local list="$OPT/configs/camera-proprietary-files.txt"
  local src="" dst="" rel=""
  [[ -f "$list" ]] || { echo "[extract-a16] WARN: missing $list" >&2; return 0; }
  while IFS= read -r line || [[ -n "$line" ]]; do
    [[ -z "$line" || "$line" =~ ^[[:space:]]*# ]] && continue
    rel="${line%%;*}"
    rel="${rel#"${rel%%[![:space:]]*}"}"
    [[ -z "$rel" ]] && continue
    src=""
    dst="$STAGE_CAM/$rel"
    case "$rel" in
      vendor/*)
        src="$MNT/${rel#vendor/}"
        ;;
      system/*)
        if [[ -n "${MNT_SYS:-}" ]]; then
          if [[ -e "$MNT_SYS/$rel" ]]; then
            src="$MNT_SYS/$rel"
          elif [[ -e "$MNT_SYS/system/${rel#system/}" ]]; then
            src="$MNT_SYS/system/${rel#system/}"
          fi
        fi
        ;;
    esac
    if [[ -z "$src" || ! -e "$src" ]]; then
      echo "[extract-a16] WARN: missing on stock $rel" >&2
      continue
    fi
    mkdir -p "$(dirname "$dst")"
    cp --sparse=never -a "$src" "$dst"
    echo "[extract-a16] cam: $rel"
  done < "$list"
}

# Stock NubiaCamera APK lives on system (often EROFS)
SYSTEM_IMG=""
for cand in "$WORK/super_parts/system_a.img" "$WORK/super_parts/system.img" \
  "$WORK/super_parts/system_b.img"; do
  [[ -f "$cand" ]] && SYSTEM_IMG="$cand" && break
done
MNT_SYS="$WORK/mnt_system"
if [[ -n "$SYSTEM_IMG" ]]; then
  mkdir -p "$MNT_SYS"
  sys_already=0
  if mountpoint -q "$MNT_SYS" 2>/dev/null; then
    sys_already=1
  else
    echo "[extract-a16] mount system $SYSTEM_IMG (erofs/ext4)"
    sudo mount -t erofs -o loop,ro "$SYSTEM_IMG" "$MNT_SYS" 2>/dev/null \
      || sudo mount -o loop,ro "$SYSTEM_IMG" "$MNT_SYS"
  fi
  APK_SRC=""
  for cand in \
    "$MNT_SYS/system/priv-app/NubiaCamera/NubiaCamera.apk" \
    "$MNT_SYS/priv-app/NubiaCamera/NubiaCamera.apk"; do
    [[ -f "$cand" ]] && APK_SRC="$cand" && break
  done
  if [[ -n "$APK_SRC" ]]; then
    mkdir -p "$STAGE_CAM/system/priv-app/NubiaCamera"
    cp --sparse=never -f "$APK_SRC" "$STAGE_CAM/system/priv-app/NubiaCamera/NubiaCamera.apk"
    echo "[extract-a16] cam: system/priv-app/NubiaCamera/NubiaCamera.apk"
  else
    echo "[extract-a16] WARN: system 分区无 NubiaCamera.apk" >&2
  fi
else
  echo "[extract-a16] WARN: 无 system*.img，跳过 NubiaCamera APK" >&2
fi

# Copy remaining proprietary-files camera set (CHI feature2, ICP, pictureclassifier, …)
# Must run while vendor (and system, if present) are still mounted.
copy_from_prop_list

if [[ -n "${MNT_SYS:-}" ]] && [[ "${sys_already:-1}" -eq 0 ]] && mountpoint -q "$MNT_SYS" 2>/dev/null; then
  sudo umount "$MNT_SYS" || true
fi

# Lineage blob_fixup: allocator-V1-ndk.so → V2-ndk.so
python3 "$OPT/patches/patch_cerro_camera_elf.py" "$STAGE_CAM"

# Optional smali patches (SettingHighFps / generic gallery)
APK_STAGE="$STAGE_CAM/system/priv-app/NubiaCamera/NubiaCamera.apk"
if [[ -f "$APK_STAGE" && "${SKIP_NUBIA_APKTOOL:-0}" != "1" ]]; then
  bash "$ROOT/scripts/patch-nubia-camera-apk.sh" "$APK_STAGE" \
    || echo "[extract-a16] WARN: apktool patches failed; staging APK is stock A16" >&2
fi

# README outside vendor/system so apply rsync does not pollute proprietary root
cat > "$OPT/overlays/camera-a16.EXTRACT-README.txt" <<EOF
Extracted from NebulaAIOS 2.0.13 A16 on $(date -Iseconds)
Source archive: $ARCHIVE
Staging: $STAGE_CAM/{vendor,system}
Includes full camera proprietary-files set (CHI feature2, CAMERA_ICP, APK) +
patchelf allocator-V1-ndk → V2-ndk (Lineage blob_fixup).
Apply: CERRO_CAMERA_A16_BLOBS=1 bash scripts/apply-aurora-cerro-device-opt.sh
  (YES_CAMERA_A16=0 skips the rsync; default is write)
libtensorflowlite_gpu_jni stays a sm8650-common vendor module (soc_specific).
Keep device-tree nubia-camera-patches (apktool) — extract tries to apply them.
EOF
rm -f "$STAGE_CAM/EXTRACT-README.txt" 2>/dev/null || true

echo "[extract-a16] 完成。thermal -> CERRO_THERMAL_ENGINE_A16=1；相机 staging -> YES_CAMERA_A16=1"
ls -la "$STAGE_TE" 2>/dev/null || true
du -sh "$STAGE_CAM" 2>/dev/null || true
