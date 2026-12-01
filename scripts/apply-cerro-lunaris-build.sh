#!/usr/bin/env bash
# ASCP 编译前：按 docs/plasma-patch-toggles.md 选择性应用 PlasmaAOSP 补丁
# （脚本名保留 lunaris 历史；目标树为 SOURCE_DIR，默认 source/=ASCP）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

bash "$ROOT/scripts/require-legacy-voltage-source.sh" "$SOURCE_DIR"

# shellcheck source=load-plasma-patch-toggles.sh
source "$ROOT/scripts/load-plasma-patch-toggles.sh"

patch_run CERRO_DEVICE_FEATURES bash "$ROOT/scripts/apply-cerro-features-to-source.sh"
patch_run CERRO_PRIVACY_OVERLAY bash "$ROOT/scripts/apply-cerro-privacy-overlay.sh"
# Cerro 掉帧/功耗/相机设备树优化（子开关在 docs/plasma-patch-toggles.md）
if patch_enabled CERRO_DEVICE_OPT || patch_enabled CERRO_OP12_SF || patch_enabled CERRO_OP12_PERF \
  || patch_enabled CERRO_THERMAL_FPS_ALIGN || patch_enabled CERRO_CAMERA_CPUSET; then
  bash "$ROOT/scripts/apply-plasma-cerro-device-opt.sh"
else
  echo "[patch-toggles] OFF CERRO_DEVICE_OPT (and related subkeys)"
fi
patch_run PLASMA_APPJUMP bash "$ROOT/scripts/apply-plasma-appjump.sh"
patch_run PLASMA_DISABLE_AXTHEMESTORE bash "$ROOT/scripts/apply-plasma-disable-axthemestore.sh"
patch_run PLASMA_DISABLE_LMO_FREEFORM bash "$ROOT/scripts/apply-plasma-disable-lmo-freeform-sidebar.sh"
patch_run PLASMA_FRAMEWORK_MIN bash "$ROOT/scripts/apply-plasma-framework-min.sh"
patch_run PLASMA_SYSTEM bash "$ROOT/scripts/apply-plasma-system.sh"
patch_run RESTORE_LUNARIS_SYSTEMUI bash "$ROOT/scripts/restore-lunaris-systemui-build.sh"
patch_run PLASMA_QS_SLIDERS bash "$ROOT/scripts/apply-plasma-qs-sliders.sh"
patch_run PLASMA_AVIUM bash "$ROOT/scripts/apply-plasma-avium.sh"
bash "$ROOT/scripts/apply-plasma-infinity-depth.sh"
patch_run PLASMA_UDFPS bash "$ROOT/scripts/apply-plasma-udfps.sh"
# Always run: ON applies ReSukiSU; OFF unapplies kernel fragment / ksud / Root settings.
bash "$ROOT/scripts/apply-plasma-sukisu.sh"
patch_run PLASMA_ADB_ROOT bash "$ROOT/scripts/apply-plasma-adb-root.sh"
patch_run PLASMA_SPOOF_DEV_SETTINGS bash "$ROOT/scripts/apply-plasma-spoof-dev-settings.sh"
patch_run PLASMA_PRIVEXEC bash "$ROOT/scripts/apply-plasma-privexec.sh"
patch_run PLASMA_RISING_POWERMENU bash "$ROOT/scripts/apply-plasma-rising-powermenu.sh"
patch_run PLASMA_IDLE_MANAGER bash "$ROOT/scripts/apply-plasma-idle-manager.sh"
patch_run CERRO_GAPPS_RESERVED bash "$ROOT/scripts/apply-plasma-gapps-reserved.sh"
patch_run PLASMA_LAUNCHER_BURNIN bash "$ROOT/scripts/apply-plasma-launcher-burnin.sh"
patch_run PLASMA_NOTIF_BUBBLES bash "$ROOT/scripts/apply-plasma-notif-bubbles.sh"
patch_run PLASMA_VOLTAGE_LAUNCHER_POPUP bash "$ROOT/scripts/apply-plasma-voltage-launcher-popup.sh"
patch_run PLASMA_LUNARIS_LAUNCHER bash "$ROOT/scripts/apply-plasma-lunaris-launcher.sh"
bash "$ROOT/scripts/apply-plasma-branding.sh"
# 场景壁纸：引擎在 vendor/auroraos WallpaperEffects；脚本自读 aurora-patch-toggles
if [[ -x "$ROOT/scripts/apply-aurora-scene-wallpaper.sh" ]]; then
  bash "$ROOT/scripts/apply-aurora-scene-wallpaper.sh"
fi
patch_run CERRO_GBOARD_DEFAULT_IME bash "$ROOT/scripts/apply-cerro-gboard-default.sh"
# ASCP missing vendor/qcom/opensource/libvmmem (stub vmmem.h breaks gralloc)
bash "$ROOT/scripts/apply-libvmmem.sh"

if patch_enabled LAUNCHER_AVIUM_INDEX; then
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_avium_launcher_index.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF LAUNCHER_AVIUM_INDEX (skip)"
fi
if patch_enabled LAUNCHER_AVIUM_FEATURES; then
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/apply_avium_launcher_features.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF LAUNCHER_AVIUM_FEATURES (skip)"
fi
if patch_enabled LAUNCHER_AVIUM_LARGE_FOLDERS; then
  bash "$ROOT/scripts/apply-plasma-avium-large-folders.sh"
else
  echo "[patch-toggles] OFF LAUNCHER_AVIUM_LARGE_FOLDERS (skip)"
fi
if patch_enabled LAUNCHER_PIXEL_MOTION; then
  bash "$ROOT/scripts/apply-aurora-pixel-motion.sh"
else
  echo "[patch-toggles] OFF LAUNCHER_PIXEL_MOTION (skip)"
fi
if patch_enabled PLASMA_AXPCMODE; then
  bash "$ROOT/scripts/apply-plasma-axpcmode.sh"
else
  echo "[patch-toggles] OFF PLASMA_AXPCMODE (skip)"
fi
if patch_enabled LAUNCHER_THEMED_ICON_WALLPAPER; then
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/patch_themed_icon_wallpaper_refresh.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF LAUNCHER_THEMED_ICON_WALLPAPER (skip)"
fi
if patch_enabled LAUNCHER_THEMED_ICON_MONET; then
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/patch_themed_icon_monet_auto_detect.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF LAUNCHER_THEMED_ICON_MONET (skip)"
fi
if patch_enabled LAUNCHER_ICON_THEME_DEBUG; then
  python3 "$ROOT/vendor/plasmaos/launcher3/patches/patch_icon_theme_debug_settings.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF LAUNCHER_ICON_THEME_DEBUG (skip)"
fi

if patch_enabled QS_SHADE_VISIBILITY && ! patch_enabled QS_INFINITY; then
  echo "[patch-toggles] ON  QS_SHADE_VISIBILITY (standalone, QS_INFINITY=0)"
  python3 "$ROOT/vendor/plasmaos/systemui/patches/qs_shade_visibility_fixes.py" \
    "$SOURCE_DIR/frameworks/base/packages/SystemUI"
fi

python3 "$ROOT/vendor/plasmaos/systemui/patches/patch_adaptive_playback_user_tracker.py" "$SOURCE_DIR" \
  || echo "[patch-toggles] WARN: adaptive_playback patch skipped (Voltage/上游不匹配)"

bash "$ROOT/scripts/validate-plasmaaosp-tree.sh" || true

echo "[apply-cerro-lunaris] done (toggles: $TOGGLES_FILE)"
