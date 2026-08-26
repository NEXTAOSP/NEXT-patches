#!/usr/bin/env bash
# Sync AviumUI apps + framework/SystemUI hooks into the synced source tree.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AVIUM_SRC="$ROOT/vendor/aviumui"
PATCHES="$ROOT/vendor/plasmaos/avium/patches"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[artistos-avium] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

mkdir -p "$SOURCE_DIR/vendor/plasmaos/product"
install -D "$ROOT/vendor/plasmaos/product/avium.mk" "$SOURCE_DIR/vendor/plasmaos/product/avium.mk"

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
if block in text:
    bp.write_text(text.replace(block, "\n", 1), encoding="utf-8")
    print(f"[artistos-avium] removed duplicate accompanist import in {bp}")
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
  local dst="$SOURCE_DIR/vendor/plasmaos/prebuilt/AviumFreeWindow"
  if [[ ! -f "$src/AviumFreeWindow.apk" ]]; then
    echo "[artistos-avium] 跳过 AviumFreeWindow（未找到 APK）"
    return 0
  fi
  mkdir -p "$dst"
  install -D "$src/Android.bp" "$dst/Android.bp"
  install -D "$src/AviumFreeWindow.apk" "$dst/AviumFreeWindow.apk"
  install -D "$src/privapp-permissions-aviumwindow.xml" "$dst/privapp-permissions-aviumwindow.xml"
  echo "[artistos-avium] -> vendor/plasmaos/prebuilt/AviumFreeWindow"
}

sync_depth_wallpaper_helper() {
  local src="$ROOT/vendor/plasmaos/avium/apps/DepthWallpaperHelper"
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
  local dst="$SOURCE_DIR/system_ext/media/lockscreen"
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
  mkdir -p "$dst"
  rsync -a "$src/"*.zip "$dst/"
  echo "[artistos-avium] -> system_ext/media/lockscreen ($count themes)"
}

sync_avium_product_extras() {
  mkdir -p "$SOURCE_DIR/vendor/plasmaos/avium/prebuilt" "$SOURCE_DIR/vendor/plasmaos/avium/sepolicy"
  install -D "$ROOT/vendor/plasmaos/avium/prebuilt/init.avium.rc" \
    "$SOURCE_DIR/vendor/plasmaos/avium/prebuilt/init.avium.rc"
  rsync -a "$ROOT/vendor/plasmaos/avium/sepolicy/" "$SOURCE_DIR/vendor/plasmaos/avium/sepolicy/"
  echo "[artistos-avium] -> vendor/plasmaos/avium (init + sepolicy)"
}

sync_freeform_app
# InfinityX depth wallpaper replaces Avium DepthWallpaperHelper
sync_lockscreen_store
sync_avium_product_extras

python3 "$PATCHES/apply_avium_apps.py" "$SOURCE_DIR"

echo "[artistos-avium] 打 framework 手势补丁..."
python3 "$PATCHES/apply_gesture_framework.py" "$SOURCE_DIR"
python3 "$PATCHES/revert_input_dispatcher_freeze.py" "$SOURCE_DIR"

echo "[artistos-avium] 打 ExthmUseful framework 补丁..."
python3 "$PATCHES/apply_exthm_framework.py" "$SOURCE_DIR"

echo "[artistos-avium] 打 AviumUI framework 补丁..."
python3 "$PATCHES/apply_avium_framework.py" "$SOURCE_DIR"

echo "[artistos-avium] 打 AviumUI SystemUI 补丁..."
# Avium SystemUI: 万象时钟隐藏原生锁屏通知默认开启；设 PLASMA_AVIUM_HIDE_LOCKSCREEN_NOTIFICATIONS=0 可关闭
python3 "$PATCHES/apply_avium_systemui.py" "$SOURCE_DIR"

python3 "$PATCHES/apply_sms_verification_systemui.py" "$SOURCE_DIR"

python3 "$PATCHES/apply_force_screenshot.py" "$SOURCE_DIR"

# Avium vendor depth assets superseded by InfinityX depth wallpaper flow
# DEPTH_SRC=... skipped intentionally

echo "[artistos-avium] 完成"
