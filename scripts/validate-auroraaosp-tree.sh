#!/usr/bin/env bash
# Validate AuroraAOSP project tree before apply/build (no full compile)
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
check "$ROOT/vendor/auroraos/product/aurora_aosp.mk" "artist_aosp product"
check "$ROOT/scripts/apply-aurora-appjump.sh" "appjump apply script"
check "$ROOT/vendor/auroraos/appjump/integrate_appjump.py" "appjump integrate"
check "$ROOT/vendor/auroraos/personalizations/src/com/custom/settings/fragments/AuroraOsPrivacyProtectionFragment.java" "app jump settings"
if [[ -f "$ROOT/vendor/aviumui/android_packages_apps_AviumUseful/app/Android.bp" ]]; then
  echo "[validate] OK AviumUseful app"
else
  echo "[validate] WARN AviumUseful missing (AURORA_AVIUM=0 时可忽略；需要时 bash scripts/fetch-aviumui.sh)" >&2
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
check "$ROOT/vendor/auroraos/prebuilt/AviumFreeWindow/AviumFreeWindow.apk" "AviumFreeWindow prebuilt"
check "$ROOT/vendor/auroraos/product/udfps.mk" "udfps product"
# Settings UDFPS page may live under fragments/ or personalizations/disabled/ (Voltage path)
if [[ -f "$ROOT/vendor/auroraos/personalizations/src/com/custom/settings/fragments/UdfpsCustomization.java" ]] \
  || [[ -f "$ROOT/vendor/auroraos/personalizations/disabled/UdfpsCustomization.java" ]]; then
  echo "[validate] OK UDFPS settings"
else
  echo "[validate] MISSING UDFPS settings (fragments/ or disabled/UdfpsCustomization.java)" >&2
  ERR=1
fi
check "$ROOT/vendor/auroraos/personalizations/src/com/custom/settings/fragments/AuroraOsButtonsSettings.java" "Buttons settings"
check "$ROOT/vendor/auroraos/personalizations/src/com/custom/settings/fragments/LayoutSettings.java" "QS layout settings fragment"
check "$ROOT/vendor/auroraos/personalizations/res/xml/aurora_qs_layout_settings.xml" "QS layout settings xml"
check "$ROOT/docs/features/20260827-infinity-qs-panel-style.md" "Infinity QS panel style feature doc"
check "$ROOT/scripts/apply-aurora-qs-style.sh" "Voltage QS panel style apply"
check "$ROOT/vendor/auroraos/systemui/qs-style/AuroraQsStyle.kt" "Voltage QS style remember helpers"
check "$ROOT/vendor/auroraos/systemui/qs-style/patches/patch_aurora_qs_style.py" "Voltage QS style patcher"
check "$ROOT/vendor/auroraos/systemui/qs-style/patches/cleanup_infinity_systemui_dump.py" "Infinity dump leftover cleanup"
check "$ROOT/scripts/apply-aurora-gapps-reserved.sh" "gapps reserved apply"
check "$ROOT/devices/nubia/cerro/aurora_gapps_reserved.mk" "gapps reserved mk"
check "$ROOT/vendor/auroraos/device/cerro-opt/patches/patch_cerro_gapps_reserved.py" "gapps reserved patcher"
check "$ROOT/scripts/apply-aurora-launcher-burnin.sh" "launcher burn-in apply"
check "$ROOT/vendor/auroraos/launcher3/patches/patch_launcher_burnin_toggle.py" "launcher burn-in patcher"
check "$ROOT/scripts/apply-aurora-notif-bubbles.sh" "notification bubbles apply"
check "$ROOT/vendor/auroraos/systemui/src/com/android/systemui/statusbar/notification/AuroraNotificationBubbles.java" "bubble helper"
check "$ROOT/vendor/auroraos/systemui/patches/patch_aurora_app_bubbles_api.py" "app bubble API patcher"
check "$ROOT/vendor/auroraos/systemui/patches/patch_aurora_bubble_flag_helper.py" "create-any-bubble flag helper"
check "$ROOT/vendor/auroraos/systemui/patches/patch_notification_header_bubble_button.py" "bubble header patcher"
check "$ROOT/vendor/auroraos/systemui/patches/patch_aurora_notif_bubbles_systemui.py" "bubble SystemUI patcher"
check "$ROOT/scripts/cleanup-iconify-from-source.sh" "iconify cleanup"
check "$ROOT/vendor/auroraos/bootanimation/fetch-bootanimations.sh" "bootanimation fetch"
check "$ROOT/vendor/auroraos/bootanimation/bin/aurora-bootanim.sh" "bootanimation adb helper"
check "$ROOT/scripts/generate-aurora-assets.py" "plasma asset generator"
check "$ROOT/scripts/generate-aurora-assets.sh" "plasma asset generator wrapper"
check "$ROOT/scripts/render-shadertoy-frames.py" "shadertoy frame renderer"
check "$ROOT/vendor/auroraos/bootanimation/shaders/XtGGRt_auroras.frag" "XtGGRt auroras shader"
check "$ROOT/docs/features/20261004-plasma-asset-generator.md" "plasma asset generator feature doc"
check "$ROOT/docs/features/20261005-aurora-scene-wallpaper.md" "scene wallpaper feature doc"
check "$ROOT/scripts/apply-aurora-scene-wallpaper.sh" "scene wallpaper apply"
check "$ROOT/scripts/generate-scene-mountain-assets.py" "scene mountain asset generator"
check "$ROOT/vendor/auroraos/alphadroid/WallpaperEffects/src/com/android/axion/wallpapereffects/service/SceneWeatherService.kt" "SceneWeatherService"
check "$ROOT/vendor/auroraos/wallpapers/scene-mountain/sky.png" "scene mountain sky.png"
if [[ ! -f "$ROOT/vendor/auroraos/bootanimation/prebuilts/bootanimation.zip" ]]; then
  bash "$ROOT/vendor/auroraos/bootanimation/fetch-bootanimations.sh" >/dev/null
fi
check "$ROOT/vendor/auroraos/bootanimation/prebuilts/bootanimation.zip" "bootanimation default zip"
check "$ROOT/scripts/proxy-env.sh" "flclash proxy env"
check "$ROOT/scripts/apply-aurora-adb-root.sh" "user adb root apply"
check "$ROOT/vendor/auroraos/adb/patches/patch_adbd_user_root.py" "adbd user-root patcher"
check "$ROOT/vendor/auroraos/adb/patches/patch_recovery_usb_wait.py" "recovery usb wait timeout"
check "$ROOT/scripts/apply-aurora-spoof-dev-settings.sh" "spoof dev settings apply"
check "$ROOT/vendor/auroraos/settings/patches/patch_settingsprovider_spoof_dev.py" "SettingsProvider spoof patcher"
check "$ROOT/scripts/apply-aurora-privexec.sh" "privexec apply"
check "$ROOT/scripts/apply-aurora-local-flash.sh" "local flash apply"
check "$ROOT/scripts/apply-aurora-skyward.sh" "skyward build rule replay"
check "$ROOT/scripts/build-skyward.py" "skyward ramdisk overlay build"
check "$ROOT/scripts/build-aurora-skyward.sh" "skyward Android product build"
check "$ROOT/patches/uwu/skyward/build-make.patch" "skyward Android build rule"
check "$ROOT/patches/uwu/skyward/init-permissive.patch" "skyward recovery SELinux default"
check "$ROOT/vendor/auroraos/skyward-devices/skyward-aosp.rc" "skyward AOSP init rules"
check "$ROOT/scripts/generate-skyward-config.py" "skyward generated device defaults"
check "$ROOT/scripts/fetch-skyward.sh" "skyward fetch"
check "$ROOT/vendor/auroraos/skyward-devices/UPSTREAM_REVISION" "skyward upstream revision"
check "$ROOT/vendor/auroraos/skyward-devices/cerro.toml" "skyward cerro device toml"
check "$ROOT/docs/features/20261122-skyward-recovery.md" "skyward feature doc"
if grep -q '^AURORA_SKYWARD=0' "$ROOT/docs/aurora-patch-toggles.md" 2>/dev/null; then
  echo "[validate] OK AURORA_SKYWARD opt-in default"
else
  echo "[validate] MISSING AURORA_SKYWARD=0 in aurora-patch-toggles.md" >&2
  ERR=1
fi
check "$ROOT/scripts/apply-aurora-nr-signal.sh" "nr signal apply"
check "$ROOT/vendor/auroraos/telephony/patches/patch_nr_signal_display.py" "nr signal patcher"
check "$ROOT/docs/features/20260830-nr-signal-display.md" "nr signal feature doc"
check "$ROOT/vendor/auroraos/recovery-flash/settings/src/com/custom/settings/fragments/PlasmaLocalFlashFragment.java" "local flash fragment"
check "$ROOT/docs/features/20260830-local-flash-uncrypt.md" "local flash feature doc"
check "$ROOT/docs/features/20260830-avium-four-settings.md" "Avium four settings feature doc"
check "$ROOT/vendor/auroraos/avium/patches/apply_bubble_ext.py" "Avium BubbleExt patcher"
check "$ROOT/vendor/auroraos/avium/snippets/BubbleExt.java" "Avium BubbleExt snippet"
check "$ROOT/vendor/auroraos/avium/apps/AuroraThermalProfiles/Android.bp" "Plasma thermal profiles app"
check "$ROOT/vendor/auroraos/avium/sepolicy/system_app.te" "Avium system_app sepolicy"
check "$ROOT/vendor/auroraos/systemui/patches/patch_udc_camera_protection.py" "UDC camera protection patcher"
check "$ROOT/vendor/auroraos/device/cerro-opt/overlays/SystemUIResCerro/res/values/bools.xml" "cerro UDC SystemUI overlay bool"
check "$ROOT/devices/nubia/cerro/overlay/SystemUIResCerro/res/values/bools.xml" "cerro UDC overlay in devices"
check "$ROOT/docs/features/20260825-udc-visual-top-dot.md" "UDC feature doc"
check "$ROOT/docs/features/20260829-multi-device-vs-cerro.md" "multi-device vs cerro audit"
check "$ROOT/vendor/auroraos/privexec/app/src/org/auroraos/privexec/server/PrivexecService.java" "privexec server"
check "$ROOT/vendor/auroraos/privexec/settings/src/com/custom/settings/fragments/AuroraPrivexecAppPickerSettings.kt" "privexec hide-applist picker"
check "$ROOT/vendor/auroraos/privexec/patches/patch_powerhub_misc_privexec.py" "PowerHub Misc privexec unpatcher"
check "$ROOT/vendor/auroraos/privexec/aurora_privexec.rc" "privexec init rc"
check "$ROOT/vendor/auroraos/privexec/aurora_sync_adb_root.sh" "adb root settings sync"
check "$ROOT/vendor/auroraos/privexec/patches/patch_strip_adbroot_sepolicy.py" "strip adbroot sepolicy"
check "$ROOT/vendor/auroraos/privexec/patches/patch_custom_rom_hide_adbroot.py" "hide adbroot in libc"
check "$ROOT/vendor/auroraos/product/adb_keys" "host adb public key"
check "$ROOT/vendor/auroraos/product/aurora_adb.rc" "user-build default adb init"
check "$ROOT/docs/features/20260826-privexec-adb-root.md" "privexec feature doc"
check "$ROOT/scripts/build-aurora-installerx.sh" "InstallerX GPL build"
check "$ROOT/vendor/auroraos/privexec/patches/patch_installerx_internet_permission.py" "InstallerX INTERNET checkbox patch"
check "$ROOT/vendor/auroraos/privexec/patches/patch_installerx_force_shizuku.py" "InstallerX force Shizuku patch"

if [[ ! -f "$ROOT/vendor/auroraos/privexec/prebuilt/InstallerX.apk" ]]; then
  echo "[validate] WARN InstallerX.apk missing — run bash scripts/build-aurora-installerx.sh (JDK / gpr may be required)" >&2
fi

if [[ -d "$ROOT/vendor/auroraos/iconify" ]] || [[ -d "$ROOT/source/vendor/auroraos/iconify" ]]; then
  echo "[validate] FAIL Iconify tree must not be present (see vendor/auroraos/disabled/iconify/README.md)" >&2
  ERR=1
else
  echo "[validate] OK no Iconify vendor tree"
fi

UWUAOSP="${UWUAOSP_ROOT:-$HOME/uwuaosp}"
if [[ -f "$UWUAOSP/frameworks/base/core/java/com/android/internal/app/AppJumpPromptActivity.java" ]]; then
  echo "[validate] OK uwuaosp AppJumpPromptActivity source"
else
  echo "[validate] WARN uwuaosp AppJump source missing ($UWUAOSP) — apply-aurora-appjump.sh 需要本地 uwuaosp 树" >&2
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
