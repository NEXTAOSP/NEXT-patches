#!/usr/bin/env bash
# Validate PlasmaAOSP project tree before apply/build (no full compile)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ERR=0

check() {
  if [[ -e "$1" ]]; then
    echo "[validate] OK $2"
  else
    echo "[validate] MISSING $2 ($1)" >&2
    ERR=1
  fi
}

check "$ROOT/devices/nubia/cerro/artist_cerro.mk" "artist_cerro product"
check "$ROOT/vendor/plasmaos/product/plasma_aosp.mk" "artist_aosp product"
check "$ROOT/scripts/apply-plasma-appjump.sh" "appjump apply script"
check "$ROOT/vendor/plasmaos/appjump/integrate_appjump.py" "appjump integrate"
check "$ROOT/vendor/plasmaos/personalizations/src/com/custom/settings/fragments/PlasmaOsPrivacyProtectionFragment.java" "app jump settings"
if [[ -f "$ROOT/vendor/aviumui/android_packages_apps_AviumUseful/app/Android.bp" ]]; then
  echo "[validate] OK AviumUseful app"
else
  echo "[validate] WARN AviumUseful missing (PLASMA_AVIUM=0 时可忽略；需要时 bash scripts/fetch-aviumui.sh)" >&2
fi
if [[ -f "$ROOT/vendor/aviumui/android_packages_apps_MoonOCR/app/Android.bp" ]]; then
  echo "[validate] OK MoonOCR app"
else
  echo "[validate] WARN MoonOCR missing (optional Avium tree)" >&2
fi
if [[ -f "$ROOT/vendor/aviumui/AviumLockscreenStore/lockscreen-product/Avium-clock.zip" ]]; then
  echo "[validate] OK AviumLockscreenStore default theme"
else
  echo "[validate] WARN AviumLockscreenStore theme missing (optional)" >&2
fi
check "$ROOT/vendor/plasmaos/prebuilt/AviumFreeWindow/AviumFreeWindow.apk" "AviumFreeWindow prebuilt"
check "$ROOT/vendor/plasmaos/product/udfps.mk" "udfps product"
# Settings UDFPS page may live under fragments/ or personalizations/disabled/ (Voltage path)
if [[ -f "$ROOT/vendor/plasmaos/personalizations/src/com/custom/settings/fragments/UdfpsCustomization.java" ]] \
  || [[ -f "$ROOT/vendor/plasmaos/personalizations/disabled/UdfpsCustomization.java" ]]; then
  echo "[validate] OK UDFPS settings"
else
  echo "[validate] MISSING UDFPS settings (fragments/ or disabled/UdfpsCustomization.java)" >&2
  ERR=1
fi
check "$ROOT/vendor/plasmaos/personalizations/src/com/custom/settings/fragments/PlasmaOsButtonsSettings.java" "Buttons settings"
check "$ROOT/scripts/apply-plasma-gapps-reserved.sh" "gapps reserved apply"
check "$ROOT/devices/nubia/cerro/plasma_gapps_reserved.mk" "gapps reserved mk"
check "$ROOT/vendor/plasmaos/device/cerro-opt/patches/patch_cerro_gapps_reserved.py" "gapps reserved patcher"
check "$ROOT/scripts/apply-plasma-launcher-burnin.sh" "launcher burn-in apply"
check "$ROOT/vendor/plasmaos/launcher3/patches/patch_launcher_burnin_toggle.py" "launcher burn-in patcher"
check "$ROOT/scripts/apply-plasma-notif-bubbles.sh" "notification bubbles apply"
check "$ROOT/vendor/plasmaos/systemui/src/com/android/systemui/statusbar/notification/PlasmaNotificationBubbles.java" "bubble helper"
check "$ROOT/vendor/plasmaos/systemui/patches/patch_plasma_app_bubbles_api.py" "app bubble API patcher"
check "$ROOT/vendor/plasmaos/systemui/patches/patch_notification_header_bubble_button.py" "bubble header patcher"
check "$ROOT/vendor/plasmaos/systemui/patches/patch_plasma_notif_bubbles_systemui.py" "bubble SystemUI patcher"
check "$ROOT/scripts/cleanup-iconify-from-source.sh" "iconify cleanup"
check "$ROOT/vendor/plasmaos/bootanimation/fetch-bootanimations.sh" "bootanimation fetch"
check "$ROOT/vendor/plasmaos/bootanimation/bin/plasma-bootanim.sh" "bootanimation adb helper"
if [[ ! -f "$ROOT/vendor/plasmaos/bootanimation/prebuilts/bootanimation.zip" ]]; then
  bash "$ROOT/vendor/plasmaos/bootanimation/fetch-bootanimations.sh" >/dev/null
fi
check "$ROOT/vendor/plasmaos/bootanimation/prebuilts/bootanimation.zip" "bootanimation default zip"
check "$ROOT/scripts/proxy-env.sh" "flclash proxy env"
check "$ROOT/scripts/apply-plasma-adb-root.sh" "user adb root apply"
check "$ROOT/vendor/plasmaos/adb/patches/patch_adbd_user_root.py" "adbd user-root patcher"
check "$ROOT/scripts/apply-plasma-spoof-dev-settings.sh" "spoof dev settings apply"
check "$ROOT/vendor/plasmaos/settings/patches/patch_settingsprovider_spoof_dev.py" "SettingsProvider spoof patcher"
check "$ROOT/scripts/apply-plasma-privexec.sh" "privexec apply"
check "$ROOT/vendor/plasmaos/privexec/app/src/org/plasmaos/privexec/server/PrivexecService.java" "privexec server"
check "$ROOT/vendor/plasmaos/privexec/plasma_privexec.rc" "privexec init rc"
check "$ROOT/docs/features/20260826-privexec-adb-root.md" "privexec feature doc"
check "$ROOT/scripts/build-plasma-installerx.sh" "InstallerX GPL build"

if [[ ! -f "$ROOT/vendor/plasmaos/privexec/prebuilt/InstallerX.apk" ]]; then
  echo "[validate] WARN InstallerX.apk missing — run bash scripts/build-plasma-installerx.sh (JDK / gpr may be required)" >&2
fi

if [[ -d "$ROOT/vendor/plasmaos/iconify" ]] || [[ -d "$ROOT/source/vendor/plasmaos/iconify" ]]; then
  echo "[validate] FAIL Iconify tree must not be present (see vendor/plasmaos/disabled/iconify/README.md)" >&2
  ERR=1
else
  echo "[validate] OK no Iconify vendor tree"
fi

UWUAOSP="${UWUAOSP_ROOT:-$HOME/uwuaosp}"
if [[ -f "$UWUAOSP/frameworks/base/core/java/com/android/internal/app/AppJumpPromptActivity.java" ]]; then
  echo "[validate] OK uwuaosp AppJumpPromptActivity source"
else
  echo "[validate] WARN uwuaosp AppJump source missing ($UWUAOSP) — apply-plasma-appjump.sh 需要本地 uwuaosp 树" >&2
fi

if [[ -d "$ROOT/source/build" ]]; then
  echo "[validate] source/ 已 sync，可运行 apply-all.sh"
  if [[ -f "$ROOT/source/frameworks/base/core/java/com/android/internal/app/AppJumpPromptActivity.java" ]]; then
    echo "[validate] OK source app jump framework"
  else
    echo "[validate] WARN source 未集成 app jump — 请先: bash scripts/apply-all.sh" >&2
  fi
else
  echo "[validate] source/ 未就绪 — 运行: bash scripts/init-source.sh（使用 flclash 代理）"
fi

exit "$ERR"
