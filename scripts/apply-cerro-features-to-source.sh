#!/usr/bin/env bash
# 将 cerro 发布功能直接写入已 sync 的 source/（不含隐私指示器 overlay，那走 device overlay）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
DEVICE="cerro"
DEVICE_SRC="$ROOT/devices/nubia/$DEVICE"
TARGET="device/nubia/$DEVICE"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[cerro-features] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

stage_agc_apk() {
  local src="${AGC_APK_SRC:-$HOME/InfinityX_cerro_src/AGC8.7.250.apk}"
  local backup="$ROOT/backups/portable/cerro-features/agc/AGC8.7.250.apk"
  local dst="$DEVICE_SRC/prebuilts/apps/AGC/AGC8.7.250.apk"
  mkdir -p "$(dirname "$dst")"
  if [[ -f "$dst" ]]; then
    install -D "$DEVICE_SRC/prebuilts/apps/AGC/Android.bp.in" "$(dirname "$dst")/Android.bp"
    echo "[cerro-features] AGC apk 已就绪"
  elif [[ -f "$backup" ]]; then
    cp -a "$backup" "$dst"
    install -D "$DEVICE_SRC/prebuilts/apps/AGC/Android.bp.in" "$(dirname "$dst")/Android.bp"
    echo "[cerro-features] AGC apk <- 备份"
  elif [[ -f "$src" ]]; then
    cp -a "$src" "$dst"
    install -D "$DEVICE_SRC/prebuilts/apps/AGC/Android.bp.in" "$(dirname "$dst")/Android.bp"
    echo "[cerro-features] AGC apk <- $src"
  else
    echo "[cerro-features] WARN: 未找到 AGC apk，请放入 $dst 或设置 AGC_APK_SRC"
  fi
}

sync_device_tree() {
  cd "$SOURCE_DIR"
  for f in device.mk artist_cerro.mk AndroidProducts.mk BoardConfig.mk vendor.prop; do
    if [[ -f "$DEVICE_SRC/$f" ]]; then
      mkdir -p "$(dirname "$TARGET/$f")"
      cp -a "$DEVICE_SRC/$f" "$TARGET/$f"
      echo "[cerro-features] -> $TARGET/$f"
    fi
  done
  if [[ -d "$DEVICE_SRC/etc" ]]; then
    cp -a "$DEVICE_SRC/etc" "$TARGET/"
    echo "[cerro-features] -> $TARGET/etc/"
  fi
  if [[ -d "$DEVICE_SRC/configs" ]]; then
    cp -a "$DEVICE_SRC/configs" "$TARGET/"
    echo "[cerro-features] -> $TARGET/configs/"
  fi
  if [[ -d "$DEVICE_SRC/rootdir" ]]; then
    cp -a "$DEVICE_SRC/rootdir" "$TARGET/"
    echo "[cerro-features] -> $TARGET/rootdir/"
  fi
  if [[ -d "$DEVICE_SRC/prebuilts" ]]; then
    rm -rf "$TARGET/prebuilts"
    cp -a "$DEVICE_SRC/prebuilts" "$TARGET/"
    echo "[cerro-features] -> $TARGET/prebuilts/"
  fi
  # 仅同步非 SystemUI 隐私 overlay 的 RRO（Framework/SettingsProvider 等）
  if [[ -d "$DEVICE_SRC/overlay" ]]; then
    mkdir -p "$TARGET/overlay"
    for d in "$DEVICE_SRC/overlay"/*; do
      [[ -d "$d" ]] || continue
      base=$(basename "$d")
      rm -rf "$TARGET/overlay/$base"
      cp -a "$d" "$TARGET/overlay/$base"
      echo "[cerro-features] -> $TARGET/overlay/$base"
    done
  fi
  if [[ -d "$DEVICE_SRC/sepolicy" ]]; then
    cp -a "$DEVICE_SRC/sepolicy" "$TARGET/"
    echo "[cerro-features] -> $TARGET/sepolicy/"
  fi
  if [[ -d "$DEVICE_SRC/init" ]]; then
    cp -a "$DEVICE_SRC/init" "$TARGET/"
    echo "[cerro-features] -> $TARGET/init/"
  fi
  if [[ -f "$DEVICE_SRC/Android.bp" ]]; then
    cp -a "$DEVICE_SRC/Android.bp" "$TARGET/Android.bp"
    echo "[cerro-features] -> $TARGET/Android.bp"
  fi
}

sync_nubiaparts() {
  local mirror="$DEVICE_SRC/extras/NubiaParts-mirror"
  local dst="$SOURCE_DIR/packages/apps/NubiaParts"
  if [[ ! -d "$mirror" ]]; then
    echo "[cerro-features] WARN: 未找到 NubiaParts mirror: $mirror"
    return 0
  fi
  mkdir -p "$(dirname "$dst")"
  rsync -a --delete --exclude='.git' "$mirror/" "$dst/"
  echo "[cerro-features] -> packages/apps/NubiaParts/"
}

echo "[cerro-features] 1/3 AGC APK..."
stage_agc_apk

echo "[cerro-features] 1b/3 Gboard (InfinityX LatinImeGoogle)..."
bash "$ROOT/scripts/fetch-gboard-prebuilt.sh" || true

echo "[cerro-features] 2/3 设备树 -> source/..."
sync_device_tree

echo "[cerro-features] 2b/3 NubiaParts -> source/..."
sync_nubiaparts

AGC_BP="$SOURCE_DIR/device/nubia/cerro/prebuilts/apps/Android.bp"
if [[ -f "$AGC_BP" ]] && [[ ! -f "$SOURCE_DIR/device/nubia/cerro/prebuilts/apps/AGC/AGC8.7.250.apk" ]]; then
  python3 - "$AGC_BP" <<'PY'
import re
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
if "name: \"AGCCamera\"" not in text:
    print(f"[cerro-features] {path.name}: AGCCamera 已移除")
    raise SystemExit(0)
text = re.sub(
    r"\nandroid_app_import \{\n    name: \"AGCCamera\",[\s\S]*?\n\}\n",
    "\n",
    text,
    count=1,
)
path.write_text(text, encoding="utf-8")
print(f"[cerro-features] {path.name}: 无 AGC apk，已移除 AGCCamera 模块")
PY
  cp -a "$AGC_BP" "$ROOT/devices/nubia/cerro/prebuilts/apps/Android.bp"
fi

echo "[cerro-features] 3/3 字体..."
if [[ -d "$SOURCE_DIR/vendor/extras" ]]; then
  echo "[cerro-features] -> vendor/extras (Lunaris)"
  bash "$ROOT/scripts/apply-aurora-lunaris-fonts.sh"
else
  echo "[cerro-features] 跳过 Lunaris 字体（无 vendor/extras；Voltage 见 apply-aurora-system / vendor/voltage/fonts）"
fi

bash "$ROOT/scripts/patch-cerro-no-latinime.sh"

bash "$ROOT/scripts/patch-sm8650-tflite.sh" "$SOURCE_DIR" 2>/dev/null || true
bash "$ROOT/scripts/patch-voltage-wfd-elf.sh" "$SOURCE_DIR" 2>/dev/null || true
cd "$SOURCE_DIR"
common_prop="device/nubia/sm8650-common/vendor.prop"
if [[ -f "$common_prop" && -f "$DEVICE_SRC/vendor.prop" ]]; then
  while IFS= read -r line; do
    [[ "$line" =~ ^[[:space:]]*# ]] && continue
    [[ "$line" =~ ^[[:space:]]*$ ]] && continue
    if [[ "$line" =~ ^([^=]+)= ]]; then
      key="${BASH_REMATCH[1]}"
      if grep -q "^${key}=" "$common_prop"; then
        sed -i "/^${key}=/d" "$common_prop"
        echo "[cerro-features] sm8650-common/vendor.prop: 移除 ${key}"
      fi
    fi
  done < "$DEVICE_SRC/vendor.prop"
fi

# sysfs_fan: declare on device tree unless NubiaParts public sepolicy already does
sepolicy_file="$SOURCE_DIR/device/nubia/sm8650-common/sepolicy/private/file.te"
nubia_parts_fan="$SOURCE_DIR/packages/apps/NubiaParts/sepolicy/public/file.te"
if [[ -f "$sepolicy_file" ]]; then
  if [[ -f "$nubia_parts_fan" ]] && grep -q '^type sysfs_fan,' "$nubia_parts_fan"; then
    if grep -q '^type sysfs_fan,' "$sepolicy_file"; then
      sed -i '/^# Fan control$/,/^type sysfs_fan, fs_type, sysfs_type;$/d' "$sepolicy_file"
      sed -i '/^# AuroraOS: declare here/,/^type sysfs_fan, fs_type, sysfs_type;$/d' "$sepolicy_file"
      if ! grep -q 'sysfs_fan is declared in packages/apps/NubiaParts' "$sepolicy_file"; then
        sed -i '1i# sysfs_fan is declared in packages/apps/NubiaParts/sepolicy/public/file.te (avoid duplicate with NubiaParts).' "$sepolicy_file"
      fi
      echo "[cerro-features] sm8650-common/sepolicy: 移除重复 sysfs_fan（NubiaParts 已声明）"
    fi
  else
    if ! grep -q '^type sysfs_fan,' "$sepolicy_file"; then
      printf '%s\n' \
        '# AuroraOS: declare here — NubiaParts sepolicy may be absent on Voltage' \
        'type sysfs_fan, fs_type, sysfs_type;' \
        '' >> "$sepolicy_file"
      echo "[cerro-features] sm8650-common/sepolicy: 声明 sysfs_fan（无 NubiaParts）"
    fi
  fi
fi

# AuroraAOSP ROM zip naming (AuroraAOSP-cerro-Community-26.0702-VANILLA-*.zip)
version_mk="$SOURCE_DIR/vendor/lineage/config/version.mk"
version_patch="$ROOT/vendor/auroraos/patches/version.mk.artist"
if [[ -f "$version_mk" && -f "$version_patch" ]]; then
  if ! grep -q 'ARTIST_AOSP_VERSION' "$version_mk"; then
    python3 - "$version_mk" "$version_patch" <<'PY'
import sys
from pathlib import Path

path = Path(sys.argv[1])
patch = Path(sys.argv[2]).read_text(encoding="utf-8")
text = path.read_text(encoding="utf-8")
old = """# Internal version
LINEAGE_VERSION := Lunaris-AOSP-$(LINEAGE_BUILD)-$(LUNARIS_BUILD_TYPE)-$(LUNARIS_VERSION)-$(LUNARIS_BUILD_VARIANT)-$(shell date -u +%Y%m%d%H)

# Display version
LINEAGE_DISPLAY_VERSION := v$(LUNARIS_VERSION)-$(shell date -u +%Y%m%d)
"""
if old not in text:
    raise SystemExit(f"[cerro-features] {path}: version.mk 已 patch 或格式变化")
path.write_text(text.replace(old, patch.rstrip() + "\n", 1), encoding="utf-8")
print(f"[cerro-features] -> {path} (AuroraAOSP zip naming)")
PY
  fi
fi

echo "[cerro-features] 完成（source/ 已写入 AGC/Via/字体/5G/Gboard/NubiaParts/温控 槽位；默认 IME 走 apply-cerro-gboard-default；隐私指示器请 apply-cerro-privacy-overlay）。"

# Voltage Launcher3 stub resources (missing upstream strings/dimens)
STUB_SRC="$ROOT/vendor/auroraos/launcher3/res/values/aurora_launcher_stubs.xml"
STUB_DST="$SOURCE_DIR/packages/apps/Launcher3/res/values/aurora_launcher_stubs.xml"
if [[ -f "$STUB_SRC" && -d "$(dirname "$STUB_DST")" ]]; then
  cp -a "$STUB_SRC" "$STUB_DST"
  echo "[cerro-features] Launcher3 aurora_launcher_stubs.xml"
fi

