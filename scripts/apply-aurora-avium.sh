#!/usr/bin/env bash
# Sync AviumUI apps + framework/SystemUI hooks into the synced source tree.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"
export AURORA_AVIUM_LOCKSCREEN="${PATCH_AURORA_AVIUM_LOCKSCREEN:-1}"
AVIUM_SRC="$ROOT/vendor/aviumui"
PATCHES="$ROOT/vendor/auroraos/avium/patches"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[artistos-avium] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

mkdir -p "$SOURCE_DIR/vendor/auroraos/product"
install -D "$ROOT/vendor/auroraos/product/avium.mk" "$SOURCE_DIR/vendor/auroraos/product/avium.mk"
if [[ -f "$ROOT/vendor/auroraos/product/lockscreen_store.mk" ]]; then
  install -D "$ROOT/vendor/auroraos/product/lockscreen_store.mk" \
    "$SOURCE_DIR/vendor/auroraos/product/lockscreen_store.mk"
fi
if [[ -f "$ROOT/vendor/auroraos/prebuilt/MoonWidget/MoonWidget.apk" ]]; then
  mkdir -p "$SOURCE_DIR/vendor/auroraos/prebuilt/MoonWidget"
  rsync -a "$ROOT/vendor/auroraos/prebuilt/MoonWidget/" "$SOURCE_DIR/vendor/auroraos/prebuilt/MoonWidget/"
  echo "[artistos-avium] -> vendor/auroraos/prebuilt/MoonWidget"
fi

fix_privapp_whitelist() {
  local file="$1"
  [[ -f "$file" ]] || return 0
  if grep -q 'aandroid.permission.SYSTEM_ALERT_WINDOW' "$file"; then
    sed -i 's/aandroid.permission.SYSTEM_ALERT_WINDOW/android.permission.SYSTEM_ALERT_WINDOW/' "$file"
    echo "[artistos-avium] fixed privapp typo in $(basename "$file")"
  fi
}

normalize_gradle_app() {
  local dst="$1"
  local bp="$dst/src/main/Android.bp"
  [[ -f "$bp" ]] || return 0
  if [[ ! -f "$dst/Android.bp" ]]; then
  python3 - "$dst" <<'PY'
import sys
from pathlib import Path

dst = Path(sys.argv[1])
bp = dst / "src/main/Android.bp"
text = bp.read_text(encoding="utf-8")
text = text.replace('srcs: [\n        "**/*.kt", \n    ],', 'srcs: ["src/main/**/*.kt"],')
text = text.replace('resource_dirs: ["res"],', 'resource_dirs: ["src/main/res"],')
text = text.replace('manifest: "AndroidManifest.xml",', 'manifest: "src/main/AndroidManifest.xml",')
text = text.replace(
    'src: "privapp-permissions-org.avium.alivenotifscore.xml",',
    'src: "src/main/privapp-permissions-org.avium.alivenotifscore.xml",',
)
text = text.replace(
    'src: "privapp-permissions-org.avium.lockscreenedit.xml",',
    'src: "src/main/privapp-permissions-org.avium.lockscreenedit.xml",',
)
text = text.replace(
    'aars: ["libs/accompanist-systemuicontroller-0.36.0.aar"],',
    'aars: ["src/main/libs/accompanist-systemuicontroller-0.36.0.aar"],',
)
if dst.name == "AviumLyricBarCore":
    text = text.replace('        "accompanist-systemuicontroller",\n', '')
(dst / "Android.bp").write_text(text, encoding="utf-8")
bp.unlink(missing_ok=True)
print(f"[artistos-avium] normalized Android.bp for {dst.name}")
PY
  fi
}

fix_avium_android_bp() {
  local dst="$1"
  [[ -f "$dst/Android.bp" ]] || return 0
  python3 - "$dst/Android.bp" <<'PY'
import sys
from pathlib import Path

bp = Path(sys.argv[1])
text = bp.read_text(encoding="utf-8")
changed = False
if 'libs/accompanist-systemuicontroller' in text:
    text = text.replace(
        'aars: ["libs/accompanist-systemuicontroller-0.36.0.aar"],',
        'aars: ["src/main/libs/accompanist-systemuicontroller-0.36.0.aar"],',
    )
    changed = True
if bp.parent.name == "AviumLyricBarCore" and '"accompanist-systemuicontroller"' in text:
    text = text.replace('        "accompanist-systemuicontroller",\n', '')
    changed = True
icons_core = "androidx.compose.material_material-icons-core"
icons_ext = "androidx.compose.material_material-icons-extended"
if '"androidx.compose.material3_material3"' in text and f'"{icons_core}"' not in text:
    text = text.replace(
        '        "androidx.compose.material3_material3",\n',
        '        "androidx.compose.material3_material3",\n'
        f'        "{icons_core}",\n'
        f'        "{icons_ext}",\n',
        1,
    )
    changed = True
if bp.parent.name == "MoonOCR":
    if '"androidx.exifinterface_exifinterface"' not in text:
        text = text.replace(
            '        "androidx.lifecycle_lifecycle-process",\n',
            '        "androidx.lifecycle_lifecycle-process",\n'
            '        "androidx.exifinterface_exifinterface",\n',
            1,
        )
        changed = True
    if "shrink_resources: true" in text:
        text = text.replace("shrink_resources: true", "shrink_resources: false", 1)
        changed = True
    if "optimize: true" in text:
        text = text.replace("optimize: true", "optimize: false", 1)
        changed = True
if changed:
    bp.write_text(text, encoding="utf-8")
    print(f"[artistos-avium] fixed Android.bp paths in {bp.parent.name}")
PY
}

sync_app() {
  local repo_name="$1"
  local dest_name="${2:-$1}"
  local src="$AVIUM_SRC/android_packages_apps_${repo_name}"
  local dst="$SOURCE_DIR/packages/apps/$dest_name"

  if [[ ! -d "$src/app" ]]; then
    echo "[artistos-avium] 跳过 $dest_name（未找到 $src/app）"
    return 0
  fi

  mkdir -p "$dst"
  rsync -a --delete \
    --exclude '.git' \
    --exclude 'build.gradle.kts' \
    --exclude 'settings.gradle.kts' \
    --exclude 'gradle' \
    --exclude 'gradlew' \
    --exclude 'gradlew.bat' \
    --exclude 'gradle.properties' \
    "$src/app/" "$dst/"
  echo "[artistos-avium] -> packages/apps/$dest_name"

  fix_privapp_whitelist "$dst/privapp_whitelist_org.avium.aviumuseful.xml"
  fix_privapp_whitelist "$dst/privapp_whitelist_org.exthm.rmoonorc.xml"
  fix_privapp_whitelist "$dst/privapp_whitelist_org.avium.systemuiex.xml"
  normalize_gradle_app "$dst"
  fix_avium_android_bp "$dst"
  if [[ "$dest_name" == "MoonOCR" ]]; then
    local pg="$dst/proguard-rules.pro"
    if [[ -f "$pg" ]] && ! grep -q 'dontwarn com.google.android.odml' "$pg"; then
      cat >> "$pg" <<'EOF'

# AuroraOS: Voltage R8 — ML Kit optional deps not shipped
-dontwarn androidx.exifinterface.**
-dontwarn com.google.android.odml.image.**
EOF
      echo "[artistos-avium] MoonOCR proguard dontwarn"
    fi
  fi

  if [[ -f "$dst/Android.bp" ]]; then
    python3 - "$dst/Android.bp" <<'PY'
import sys
from pathlib import Path
bp = Path(sys.argv[1])
text = bp.read_text(encoding="utf-8")
block = (
    "\nandroid_library_import {\n"
    "    name: \"accompanist-drawablepainter\",\n"
    "    aars: [\"src/main/libs/accompanist-drawablepainter-0.37.3.aar\"],\n"
    "    sdk_version: \"current\",\n"
    "}\n"
)
n = text.count('name: "accompanist-drawablepainter"')
changed = False
while n > 1 and block in text:
    text = text.replace(block, "\n", 1)
    n -= 1
    changed = True
if 'accompanist-drawablepainter' in text and n == 0:
    text = text.rstrip() + "\n" + block
    changed = True
if changed:
    bp.write_text(text, encoding="utf-8")
    print(f"[artistos-avium] normalized accompanist import in {bp.parent.name}")
PY
  fi
}

echo "[artistos-avium] 同步 AviumUI 应用包..."
sync_app AviumUseful AviumUseful
sync_app AviumSystemUIEX AviumSystemUIEX
sync_app FeatureSettings FeatureSettings
sync_app MoonOCR MoonOCR
sync_app AviumLyricBarCore AviumLyricBarCore
sync_app AviumLockscreenEdit AviumLockscreenEdit

sync_freeform_app() {
  local src="$AVIUM_SRC/android_packages_apps_AviumFreeWindow"
  local dst="$SOURCE_DIR/vendor/auroraos/prebuilt/AviumFreeWindow"
  if [[ ! -f "$src/AviumFreeWindow.apk" ]]; then
    echo "[artistos-avium] 跳过 AviumFreeWindow（未找到 APK）"
    return 0
  fi
  mkdir -p "$dst"
  install -D "$src/Android.bp" "$dst/Android.bp"
  install -D "$src/AviumFreeWindow.apk" "$dst/AviumFreeWindow.apk"
  install -D "$src/privapp-permissions-aviumwindow.xml" "$dst/privapp-permissions-aviumwindow.xml"
  echo "[artistos-avium] -> vendor/auroraos/prebuilt/AviumFreeWindow"
}

sync_depth_wallpaper_helper() {
  local src="$ROOT/vendor/auroraos/avium/apps/DepthWallpaperHelper"
  local dst="$SOURCE_DIR/packages/apps/DepthWallpaperHelper"
  if [[ ! -d "$src" ]]; then
    echo "[artistos-avium] 跳过 DepthWallpaperHelper（未找到源码）"
    return 0
  fi
  mkdir -p "$dst"
  rsync -a --delete \
    --exclude '.git' \
    "$src/" "$dst/"
  echo "[artistos-avium] -> packages/apps/DepthWallpaperHelper"
}

sync_lockscreen_store() {
  local src="$AVIUM_SRC/AviumLockscreenStore/lockscreen-product"
  local aurora_themes="$ROOT/vendor/auroraos/product/lockscreen-themes"
  local dst_make="$SOURCE_DIR/vendor/auroraos/product/lockscreen-themes"
  local dst_media="$SOURCE_DIR/system_ext/media/lockscreen"
  if [[ ! -d "$src" ]]; then
    echo "[artistos-avium] 跳过 AviumLockscreenStore（未找到 lockscreen-product/）"
    return 0
  fi
  local count
  count=$(find "$src" -maxdepth 1 -name '*.zip' | wc -l)
  if [[ "$count" -eq 0 ]]; then
    echo "[artistos-avium] 跳过 AviumLockscreenStore（无 .zip 主题）"
    return 0
  fi
  # Keep truth-source staging dir for lockscreen_store.mk PRODUCT_COPY_FILES.
  # Never symlink all of vendor/aviumui into SOURCE_DIR — Soong picks up
  # android_vendor_avium aconfig sets and breaks the Voltage tree.
  mkdir -p "$aurora_themes" "$dst_make" "$dst_media"
  rsync -a --delete "$src/"*.zip "$aurora_themes/"
  rsync -a --delete "$aurora_themes/" "$dst_make/"
  rsync -a "$src/"*.zip "$dst_media/"
  # Drop a stale full-tree symlink if a previous apply created one.
  if [[ -L "$SOURCE_DIR/vendor/aviumui" ]]; then
    rm -f "$SOURCE_DIR/vendor/aviumui"
    echo "[artistos-avium] removed stale source/vendor/aviumui symlink"
  fi
  echo "[artistos-avium] -> vendor/auroraos/product/lockscreen-themes + system_ext/media/lockscreen ($count themes)"
}

sync_avium_product_extras() {
  mkdir -p "$SOURCE_DIR/vendor/auroraos/avium/prebuilt" "$SOURCE_DIR/vendor/auroraos/avium/sepolicy"
  install -D "$ROOT/vendor/auroraos/avium/prebuilt/init.avium.rc" \
    "$SOURCE_DIR/vendor/auroraos/avium/prebuilt/init.avium.rc"
  rsync -a "$ROOT/vendor/auroraos/avium/sepolicy/" "$SOURCE_DIR/vendor/auroraos/avium/sepolicy/"
  echo "[artistos-avium] -> vendor/auroraos/avium (init + sepolicy)"
}

sync_thermal_app() {
  local src="$ROOT/vendor/auroraos/avium/apps/AuroraThermalProfiles"
  local dst="$SOURCE_DIR/packages/apps/AuroraThermalProfiles"
  if [[ ! -d "$src" ]]; then
    echo "[artistos-avium] 跳过 AuroraThermalProfiles（未找到源码）"
    return 0
  fi
  mkdir -p "$dst"
  rsync -a --delete --exclude '.git' "$src/" "$dst/"
  echo "[artistos-avium] -> packages/apps/AuroraThermalProfiles"
}

sync_freeform_app
sync_depth_wallpaper_helper
sync_thermal_app
sync_lockscreen_store
sync_avium_product_extras

python3 "$PATCHES/apply_avium_apps.py" "$SOURCE_DIR"

ensure_avium_inherit() {
  # voltage_cerro inherits plasma_branding.mk (not aurora_branding.mk)
  local mk
  for mk in \
    "$SOURCE_DIR/device/nubia/cerro/plasma_branding.mk" \
    "$SOURCE_DIR/device/nubia/cerro/aurora_branding.mk" \
    "$ROOT/devices/nubia/cerro/plasma_branding.mk" \
    "$ROOT/devices/nubia/cerro/aurora_branding.mk"; do
    [[ -f "$mk" ]] || continue
    if grep -qE 'vendor/(auroraos|plasmaos)/product/avium\.mk' "$mk"; then
      echo "[artistos-avium] avium inherit already in $(basename "$mk")"
      continue
    fi
    printf '\n$(call inherit-product-if-exists, vendor/plasmaos/product/avium.mk)\n' >> "$mk"
    echo "[artistos-avium] inherit avium.mk in $mk"
  done
}
ensure_avium_inherit

run_avium_py() {
  local py="$1"
  if python3 "$PATCHES/$py" "$SOURCE_DIR"; then
    echo "[artistos-avium] $py ok"
  else
    echo "[artistos-avium] WARN $py failed; continuing" >&2
  fi
}

echo "[artistos-avium] 打 framework 手势补丁..."
run_avium_py apply_gesture_framework.py
run_avium_py revert_input_dispatcher_freeze.py

echo "[artistos-avium] 打 ExthmUseful framework 补丁..."
run_avium_py apply_exthm_framework.py

echo "[artistos-avium] 打 AviumUI framework 补丁..."
run_avium_py apply_avium_framework.py

echo "[artistos-avium] 打 AviumUI SystemUI 补丁 (AURORA_AVIUM_LOCKSCREEN=${AURORA_AVIUM_LOCKSCREEN})..."
run_avium_py apply_avium_systemui.py

python3 "$PATCHES/apply_sms_verification_systemui.py" "$SOURCE_DIR"
python3 "$PATCHES/apply_bubble_ext.py" "$SOURCE_DIR"
python3 "$PATCHES/apply_force_screenshot.py" "$SOURCE_DIR"

echo "[artistos-avium] 打 Rising PopUp 轻量小窗 WMS..."
run_avium_py apply_avium_popup_wms.py

# Avium vendor depth assets superseded by InfinityX depth wallpaper flow
# DEPTH_SRC=... skipped intentionally

echo "[artistos-avium] 完成"
