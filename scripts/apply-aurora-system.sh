#!/usr/bin/env bash
# 将 AuroraOS 通用系统改动应用到已 sync 的源码树
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AURORAOS="$ROOT/vendor/auroraos"
FONTS="$AURORAOS/fonts"
BACKUP_TASK="apply-aurora-system"
BACKUP_PATHS=(
  vendor/auroraos/personalizations/src/com/custom/settings/AuroraOsDefaultAppsReceiver.java
  vendor/auroraos/personalizations/patches/AndroidManifest_default_apps.snippet
  vendor/auroraos/product/auroraos.mk
  scripts/apply-aurora-system.sh
  scripts/extract-oxygen-sounds.sh
  scripts/aurora-backup.sh
  devices/nubia/cerro/device.mk
  devices/nubia/cerro/prebuilts/apps/Android.bp
  devices/nubia/cerro/overlay/FrameworkResCerro/res/values/config.xml
)

if [[ -x "$ROOT/scripts/aurora-backup.sh" ]]; then
  bash "$ROOT/scripts/aurora-backup.sh" begin "$BACKUP_TASK" "${BACKUP_PATHS[@]}"
fi

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[plasma] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"

if ! should_run_aurora_system; then
  echo "[plasma] 跳过 apply-aurora-system（AURORA_SYSTEM=0 且无子项 =1）"
  exit 0
fi

FB="$SOURCE_DIR/frameworks/base"
L3="$SOURCE_DIR/packages/apps/Launcher3"
SETTINGS="$SOURCE_DIR/packages/apps/Settings"

if section_enabled AURORA_BOOTANIMATION; then
  echo "[plasma] 准备开机动画预置包..."
  chmod +x "$AURORAOS/bootanimation/fetch-bootanimations.sh"
  bash "$AURORAOS/bootanimation/fetch-bootanimations.sh"
  mkdir -p "$SOURCE_DIR/vendor/auroraos/bootanimation" "$SOURCE_DIR/vendor/auroraos/product"
  rsync -a "$AURORAOS/bootanimation/" "$SOURCE_DIR/vendor/auroraos/bootanimation/"
  install -D "$AURORAOS/product/auroraos.mk" "$SOURCE_DIR/vendor/auroraos/product/auroraos.mk"
  # Voltage Soong owns product/media/bootanimation.zip via vendor/voltage/bootanimation/*.zip
  # — override those sources so the default (style 0) is AuroraAOSP phone-z60u.
  AURORA_DEFAULT_ZIP="$AURORAOS/bootanimation/prebuilts/bootanimation.zip"
  VOLT_BA="$SOURCE_DIR/vendor/voltage/bootanimation"
  if [[ -f "$AURORA_DEFAULT_ZIP" && -d "$VOLT_BA" ]]; then
    for res in 1280 1920 2560; do
      if [[ -f "$VOLT_BA/${res}.zip" || -d "$VOLT_BA" ]]; then
        cp -f "$AURORA_DEFAULT_ZIP" "$VOLT_BA/${res}.zip"
        echo "[bootanim] override Voltage ${res}.zip <- AuroraAOSP phone-z60u"
      fi
    done
  else
    echo "[bootanim] WARN: skip Voltage override (missing $AURORA_DEFAULT_ZIP or $VOLT_BA)"
  fi
  if [[ -f "$SOURCE_DIR/frameworks/base/cmds/bootanimation/BootAnimation.cpp" ]]; then
    python3 "$AURORAOS/bootanimation/patches/apply_bootanimation_cpp.py" \
      "$SOURCE_DIR/frameworks/base/cmds/bootanimation/BootAnimation.cpp"
  fi
else
  echo "[patch-toggles] OFF AURORA_BOOTANIMATION (skip)"
fi

if section_enabled AURORA_FONTS; then
  echo "[plasma] 下载字体（Minecraft AE + GNU Unifont，不合并字形）..."
  bash "$FONTS/fetch-fonts.sh"

  if [[ -d "$SOURCE_DIR/vendor/extras" ]]; then
    # Lunaris：字体 overlay 在 vendor/extras；勿再复制到 vendor/addons（会 Soong 重复定义）
    bash "$ROOT/scripts/apply-aurora-lunaris-fonts.sh"
    rm -rf \
      "$SOURCE_DIR/vendor/addons/themes/fonts/FontMinecraftAEOverlay" \
      "$SOURCE_DIR/vendor/addons/themes/fonts/FontUnifontOverlay" \
      "$SOURCE_DIR/vendor/addons/themes/fonts/FontMinecraftOverlay"
  elif [[ -d "$SOURCE_DIR/vendor/addons" ]]; then
    FONT_DIR="$SOURCE_DIR/vendor/addons/prebuilt/product/fonts"
    mkdir -p "$FONT_DIR"
    cp -a "$FONTS/MinecraftAE.ttf" "$FONT_DIR/MinecraftAE.ttf"
    cp -a "$FONTS/GNUUnifont.otf" "$FONT_DIR/GNUUnifont.otf"
    rm -f "$FONT_DIR/MinecraftUnifont.otf"
    echo "[plasma] -> $FONT_DIR/MinecraftAE.ttf"
    echo "[plasma] -> $FONT_DIR/GNUUnifont.otf"

    for overlay in FontMinecraftAEOverlay FontUnifontOverlay \
        FontAlphaCloudsOverlay FontAlphaFlowersOverlay FontAlphaWoodOverlay; do
      dst="$SOURCE_DIR/vendor/addons/themes/fonts/$overlay"
      mkdir -p "$(dirname "$dst")"
      rm -rf "$dst"
      cp -a "$FONTS/$overlay" "$dst"
      echo "[plasma] -> $dst"
    done
    rm -rf "$SOURCE_DIR/vendor/addons/themes/fonts/FontMinecraftOverlay"

    FC="$SOURCE_DIR/vendor/addons/prebuilt/product/etc/fonts_customization.xml"
    if [[ -f "$FC" ]]; then
      python3 "$FONTS/patches/patch_fonts_customization.py" "$FC" "$FONTS/fonts_customization_plasma.xml"
    fi
    CM="$SOURCE_DIR/vendor/addons/config.mk"
    if [[ -f "$CM" ]]; then
      if grep -q 'FontMinecraftOverlay' "$CM"; then
        sed -i 's/FontMinecraftOverlay/FontMinecraftAEOverlay \\\n    FontUnifontOverlay/' "$CM"
        echo "[plasma] patched $CM (Minecraft -> AE + Unifont)"
      elif ! grep -q 'FontMinecraftAEOverlay' "$CM"; then
        sed -i 's/^\(    FontExtFontOverlay\)$/\1 \\/' "$CM"
        sed -i '/FontExtFontOverlay \\$/a\    FontMinecraftAEOverlay \\\n    FontUnifontOverlay' "$CM"
        echo "[plasma] patched $CM"
      fi
    fi
  else
    echo "[plasma] 跳过自定义 Font overlay（无 vendor/extras 也无 vendor/addons；Voltage 使用 vendor/voltage/fonts）"
  fi
else
  echo "[patch-toggles] OFF AURORA_FONTS (skip)"
fi

if section_enabled AURORA_NETWORK_STACK_OVERLAY; then
  OVERLAY_DST="$SOURCE_DIR/vendor/auroraos/overlays/AuroraOsNetworkStackOverlay"
  mkdir -p "$SOURCE_DIR/vendor/auroraos/overlays"
  rm -rf "$OVERLAY_DST"
  cp -a "$AURORAOS/overlays/AuroraOsNetworkStackOverlay" "$OVERLAY_DST"
  echo "[plasma] -> $OVERLAY_DST"
else
  echo "[patch-toggles] OFF AURORA_NETWORK_STACK_OVERLAY (skip)"
fi

if section_enabled AURORA_LAUNCHER_MISC; then
  mkdir -p "$L3/res/values-zh-rCN" "$L3/res/values"
cp -a "$AURORAOS/launcher3/res/values-zh-rCN/." "$L3/res/values-zh-rCN/"
cp -a "$AURORAOS/launcher3/res/values/axion_strings.xml" "$L3/res/values/axion_strings.xml"
# AuroraOS Quickspace PSA (must run after zh-rCN copy; survives Lunaris sync)
python3 "$AURORAOS/launcher3/patches/apply_quickspace_psa.py" "$SOURCE_DIR"
if [[ -f "$AURORAOS/launcher3/src/com/android/launcher3/settings/compose/SettingsState.kt" ]]; then
  cp -a "$AURORAOS/launcher3/src/." "$L3/src/"
else
  # SettingsCategories.kt 依赖 SettingsState；缺文件时不覆盖 Launcher3 compose 设置页
  find "$AURORAOS/launcher3/src" -type f ! -path '*/settings/compose/*' -print0 | while IFS= read -r -d '' f; do
    rel="${f#$AURORAOS/launcher3/src/}"
    mkdir -p "$L3/src/$(dirname "$rel")"
    cp -a "$f" "$L3/src/$rel"
  done
  rm -rf "$L3/src/com/android/launcher3/settings/compose"
  echo "[plasma] 跳过 Launcher3 SettingsCategories.kt（缺少 SettingsState.kt）"
fi
cp -a "$AURORAOS/launcher3/res/values/config.xml" "$L3/res/values/config.xml"
mkdir -p "$L3/res/xml"
cp -a "$AURORAOS/launcher3/res/xml/launcher_misc_preferences.xml" "$L3/res/xml/launcher_misc_preferences.xml"
mkdir -p "$L3/quickstep/res/interpolator"
cp -a "$AURORAOS/launcher3/quickstep/res/interpolator/." "$L3/quickstep/res/interpolator/"
python3 "$AURORAOS/launcher3/patches/strip_smartspacer_sdk.py" "$L3/Android.bp"
rm -rf "$L3/src/com/android/launcher3/smartspacer"
python3 - "$L3/quickstep/src/com/android/launcher3/QuickstepTransitionManager.java" \
  "$AURORAOS/launcher3/quickstep/src/com/android/launcher3/QuickstepTransitionManager.infinityx.snippet.java" <<'PY'
import sys
from pathlib import Path

target = Path(sys.argv[1])
snippet = Path(sys.argv[2]).read_text(encoding="utf-8").strip()
text = target.read_text(encoding="utf-8")
old = """        mOpeningXInterpolator = new PathInterpolator(0.2f, 0f, 0f, 1f);
        mOpeningInterpolator = new PathInterpolator(0.2f, 0f, 0f, 1f);"""
if old not in text and "R.interpolator.app_open_x" in text:
    print("[plasma] QuickstepTransitionManager.java already uses InfinityX interpolators")
    sys.exit(0)
if old not in text:
    sys.exit("QuickstepTransitionManager.java: opening interpolator anchor not found")
if "import android.view.animation.AnimationUtils;" not in text:
    text = text.replace(
        "import android.view.animation.Interpolator;\n",
        "import android.view.animation.AnimationUtils;\nimport android.view.animation.Interpolator;\n",
        1,
    )
text = text.replace(old, snippet, 1)
target.write_text(text, encoding="utf-8")
print("[plasma] patched QuickstepTransitionManager.java (InfinityX app open interpolators)")
PY
SHVC="$L3/quickstep/src/com/android/launcher3/taskbar/StashedHandleViewController.java"
if [[ -f "$SHVC" ]]; then
  python3 "$AURORAOS/launcher3/patches/stashed_handle_burn_in_secure.py" "$SHVC"
fi
SMISC="$L3/src/com/android/launcher3/settings/SettingsMisc.java"
if [[ -f "$SMISC" ]]; then
  python3 "$AURORAOS/launcher3/patches/settings_misc_burn_in.py" "$SMISC"
fi
echo "[plasma] Launcher3 补丁已应用"
else
  echo "[patch-toggles] OFF AURORA_LAUNCHER_MISC (skip)"
fi

if section_enabled AURORA_INFINITY_ANIMATIONS; then
  # --- P0: InfinityX 系统动画 ---
  cp -a "$AURORAOS/frameworks/base/core/java/android/view/animation/AnimationUtils.java" \
  "$FB/core/java/android/view/animation/AnimationUtils.java"
cp -a "$AURORAOS/frameworks/base/core/java/android/view/animation/ClipRectAnimationF.java" \
  "$FB/core/java/android/view/animation/ClipRectAnimationF.java"
echo "[plasma] -> AnimationUtils.java + ClipRectAnimationF.java"

python3 - "$FB/core/java/android/app/ActivityThread.java" <<'PY'
import sys
from pathlib import Path

at = Path(sys.argv[1])
text = at.read_text(encoding="utf-8")
old = """            try {
                AnimationUtils.ActivityAnimations.preload();
            } catch (Exception e) {
                Slog.e(TAG, \"Failed to preload animations\", e);
            }"""
new = """            try {
                if (AnimationUtils.sPerfAnimEnabled) {
                    AnimationUtils.ActivityAnimations.preload();
                }
            } catch (Exception e) {
                Slog.e(TAG, \"Failed to preload animations\", e);
            }"""
if old in text:
    text = text.replace(old, new, 1)
    at.write_text(text, encoding="utf-8")
    print("[plasma] ActivityThread.java: preload ActivityAnimations when sPerfAnimEnabled")
elif "if (AnimationUtils.sPerfAnimEnabled)" in text:
    print("[plasma] ActivityThread.java already matches InfinityX preload logic")
else:
    print("[plasma] ActivityThread.java: 跳过 animation preload 补丁（当前树无对应代码块）")
if "import android.view.animation.AnimationUtils;" not in text:
    text = text.replace(
        "import android.view.ViewRootImpl;",
        "import android.view.ViewRootImpl;\nimport android.view.animation.AnimationUtils;",
        1,
    )
    at.write_text(text, encoding="utf-8")
PY
else
  echo "[patch-toggles] OFF AURORA_INFINITY_ANIMATIONS (skip)"
fi

if section_enabled AURORA_INFINITY_QQ_COMPAT; then
  INFINITY_UTIL="$AURORAOS/frameworks/base/core/java/com/android/internal/util/infinity"
  mkdir -p "$FB/core/java/com/android/internal/util/infinity"
cp -a "$INFINITY_UTIL/AppCompatUtils.java" \
  "$FB/core/java/com/android/internal/util/infinity/AppCompatUtils.java"
python3 "$AURORAOS/frameworks/base/patches/strictmode_qq_compat.py" \
  "$FB/core/java/android/os/StrictMode.java"
echo "[plasma] -> AppCompatUtils.java + StrictMode QQ compat"
else
  echo "[patch-toggles] OFF AURORA_INFINITY_QQ_COMPAT (skip)"
fi

if section_enabled AURORA_ROM_HIDE; then
  python3 "$AURORAOS/romhide/integrate_rom_hide.py" "$SOURCE_DIR"
  echo "[plasma] -> ROM hide exclude (Settings.Secure + bionic runtime list)"
else
  # Voltage/Axion ships active custom_rom_hide in bionic — replace with no-op stub.
  stub="$AURORAOS/bionic/custom_rom_hide_stub.cpp"
  if [[ -f "$stub" ]]; then
    install -D "$stub" "$SOURCE_DIR/bionic/libc/bionic/custom_rom_hide.cpp"
    echo "[plasma] -> custom_rom_hide stub (env hide OFF)"
  else
    echo "[plasma] WARN: custom_rom_hide_stub.cpp missing" >&2
  fi
  echo "[patch-toggles] OFF AURORA_ROM_HIDE"
fi

# --- QS：InfinityX 全套（万象熄屏通知修复时配套的正常 QS）---
if patch_enabled QS_INFINITY; then
  bash "$ROOT/scripts/apply-aurora-qs-infinity.sh"
else
  echo "[patch-toggles] OFF QS_INFINITY (skip apply-aurora-qs-infinity.sh)"
fi

# Voltage-native QS panel style (classic/card, shape, columns). Do not overlay the dump.
if patch_enabled AURORA_QS_STYLE; then
  bash "$ROOT/scripts/apply-aurora-qs-style.sh"
else
  echo "[patch-toggles] OFF AURORA_QS_STYLE (skip apply-aurora-qs-style.sh)"
fi

if section_enabled AURORA_SETTINGS_LIB_DATA_USAGE; then
  SL="$AURORAOS/frameworks/base/packages/SettingsLib/src/com/android/settingslib/net/DataUsageController.java"
  DU="$AURORAOS/frameworks/base/packages/SettingsLib/src/com/android/settingslib/net/DataUsageUtils.java"
if [[ -f "$SL" ]]; then
  mkdir -p "$(dirname "$SOURCE_DIR/frameworks/base/packages/SettingsLib/src/com/android/settingslib/net")"
  cp -a "$SL" "$SOURCE_DIR/frameworks/base/packages/SettingsLib/src/com/android/settingslib/net/DataUsageController.java"
  echo "[plasma] -> SettingsLib DataUsageController.java"
fi
if [[ -f "$DU" ]]; then
  cp -a "$DU" "$SOURCE_DIR/frameworks/base/packages/SettingsLib/src/com/android/settingslib/net/DataUsageUtils.java"
  echo "[plasma] -> SettingsLib DataUsageUtils.java"
fi
else
  echo "[patch-toggles] OFF AURORA_SETTINGS_LIB_DATA_USAGE (skip)"
fi

if section_enabled AURORA_PERSONALIZATIONS; then
# --- Personalizations UI (compiled into Settings APK) ---
PERS="$SOURCE_DIR/packages/apps/Settings/Personalizations"
mkdir -p "$PERS/src"
rsync -a --delete "$AURORAOS/personalizations/src/" "$PERS/src/"
mkdir -p "$PERS/res/xml" "$PERS/res/values" "$PERS/res/values-zh-rCN"
cp -a "$AURORAOS/personalizations/res/xml/aurora_udfps.xml" "$PERS/res/xml/"
cp -a "$AURORAOS/personalizations/res/xml/aurora_features_dashboard.xml" "$PERS/res/xml/"
cp -a "$AURORAOS/personalizations/res/xml/aurora_privacy_protection.xml" "$PERS/res/xml/"
cp -a "$AURORAOS/personalizations/res/xml/aurora_boot_animation.xml" "$PERS/res/xml/"
cp -a "$AURORAOS/personalizations/res/xml/aurora_appearance.xml" "$PERS/res/xml/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/xml/aurora_buttons.xml" "$PERS/res/xml/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/xml/aurora_quicksettings.xml" "$PERS/res/xml/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/xml/aurora_qs_layout_settings.xml" "$PERS/res/xml/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/xml/aurora_gradient_settings.xml" "$PERS/res/xml/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/xml/aurora_hide_list.xml" "$PERS/res/xml/" 2>/dev/null || true
mkdir -p "$PERS/res/menu"
cp -a "$AURORAOS/personalizations/res/menu/aurora_hide_list_menu.xml" "$PERS/res/menu/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/xml/aurora_powermenu_settings.xml" "$PERS/res/xml/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/xml/aurora_system_soft_reset.xml" "$PERS/res/xml/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/layout/aurora_rom_hide_exclude_layout.xml" "$PERS/res/layout/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/layout/aurora_rom_hide_exclude_list_item.xml" "$PERS/res/layout/" 2>/dev/null || true
mkdir -p "$PERS/res/layout"
cp -a "$AURORAOS/personalizations/res/layout/aurora_udfps_icon_grid.xml" "$PERS/res/layout/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/layout/aurora_udfps_icon_item.xml" "$PERS/res/layout/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/values/aurora_strings.xml" "$PERS/res/values/"
cp -a "$AURORAOS/personalizations/res/values/aurora_arrays.xml" "$PERS/res/values/"
cp -a "$AURORAOS/personalizations/res/values/infinity_settings_strings.xml" "$PERS/res/values/" 2>/dev/null || true
cp -a "$AURORAOS/personalizations/res/values-zh-rCN/aurora_strings.xml" "$PERS/res/values-zh-rCN/"
cp -a "$AURORAOS/personalizations/res/values-zh-rCN/infinity_settings_strings.xml" "$PERS/res/values-zh-rCN/" 2>/dev/null || true

# 清理已废弃文件（保留 InfinityX QS 相关文件）
rm -f "$PERS/src/com/custom/settings/utils/AuroraOsSystemUiUtils.java.bak"
rm -f "$PERS/res/xml/special_features_dashboard_plasma.xml"
rm -f "$PERS/res/xml/special_features_dashboard_sound_preset.xml"
rm -f "$PERS/src/com/custom/settings/utils/AuroraOsSoundPreset.java"
rm -f "$PERS/src/com/custom/settings/fragments/SoundPreset.java"
rm -f "$PERS/src/com/custom/settings/fragments/IconifyCustomization.java"
rm -f "$PERS/res/xml/aurora_iconify.xml"
rm -f "$PERS/src/com/custom/settings/fragments/RomHideExcludeSettings.kt"
rm -f "$SOURCE_DIR/packages/apps/Settings/src/com/custom/settings/AuroraOsInputMethodReceiver.java"

DASH="$PERS/res/xml/special_features_dashboard.xml"
if [[ -f "$DASH" ]]; then
python3 - "$DASH" "$AURORAOS/personalizations/res/xml/special_features_dashboard_plasma.xml" <<'PY'
import re
import sys
from pathlib import Path

dash = Path(sys.argv[1])
snippet = Path(sys.argv[2]).read_text(encoding="utf-8").strip()
text = dash.read_text(encoding="utf-8")
marker = "</PreferenceScreen>"
if marker not in text:
    sys.exit("special_features_dashboard.xml: missing closing tag")

# 去掉旧版无 QS 的 AuroraOS 块，再写入 vendor 真相源（含快速面板）
block_re = re.compile(
    r"\n\s*<!-- AuroraOS:.*?-->\s*\n(?:\s*<Preference[\s\S]*?/>)+\s*",
    re.MULTILINE,
)
if block_re.search(text):
    text = block_re.sub("\n\n" + snippet + "\n", text, count=1)
    changed = True
elif 'android:key="aurora_appearance"' not in text:
    text = text.replace(marker, "\n\n" + snippet + "\n" + marker, 1)
    changed = True
else:
    changed = False

if changed:
    dash.write_text(text, encoding="utf-8")
    print(f"[plasma] synced AuroraOS entries in {dash}")
else:
    print(f"[plasma] {dash} already matches vendor AuroraOS entries")
PY
else
  echo "[plasma] 跳过 special_features_dashboard.xml（使用 aurora_features_dashboard.xml）"
fi

SETTINGS="$SOURCE_DIR/packages/apps/Settings"

bash "$ROOT/scripts/apply-aurora-settings-wiring.sh"

python3 - "$SETTINGS/src/com/android/settings/Settings.java" <<'PY'
import re
import sys
from pathlib import Path

settings_java = Path(sys.argv[1])
text = settings_java.read_text(encoding="utf-8")
new_text, n = re.subn(
    r"\n\s*public static class PersonalizationsDashboardActivity extends SettingsActivity \{\}\n",
    "\n",
    text,
    count=1,
)
if n:
    settings_java.write_text(new_text, encoding="utf-8")
    print(f"[plasma] removed PersonalizationsDashboardActivity from {settings_java}")
else:
    print("[plasma] Settings.java has no PersonalizationsDashboardActivity")
PY

python3 - "$SETTINGS/AndroidManifest.xml" <<'PY'
import re
import sys
from pathlib import Path

manifest = Path(sys.argv[1])
text = manifest.read_text(encoding="utf-8")
new_text, n = re.subn(
    r"\n\s*<!-- AuroraOS: Special Features.*?</activity>\s*\n",
    "\n",
    text,
    count=1,
    flags=re.DOTALL,
)
if n:
    manifest.write_text(new_text, encoding="utf-8")
    print(f"[plasma] removed duplicate PersonalizationsDashboardActivity from {manifest}")
else:
    print("[plasma] AndroidManifest.xml has no PersonalizationsDashboardActivity")
PY

# Plus/Powerhub: restart SystemUI via binder (VoltageUtils + Powerhub → AuroraOs)
python3 "$AURORAOS/personalizations/patches/patch_systemui_restart_paths.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF AURORA_PERSONALIZATIONS (skip)"
fi

# Landscape notif scrim + status-bar cutout/privacy padding (SystemUI)
python3 "$AURORAOS/systemui/patches/patch_cerro_clear_udc_cutout.py" "$SOURCE_DIR" || true
python3 "$AURORAOS/systemui/patches/patch_udc_camera_protection.py" "$SOURCE_DIR" || true
python3 "$AURORAOS/systemui/patches/patch_land_notif_scrim_toggle.py" "$SOURCE_DIR" || true
python3 "$AURORAOS/systemui/patches/patch_status_bar_insets_settings.py" "$SOURCE_DIR" || true
python3 "$AURORAOS/systemui/patches/patch_display_frames_land_cutout.py" "$SOURCE_DIR" || true
python3 "$AURORAOS/systemui/patches/patch_statusbar_insets_live_refresh.py" "$SOURCE_DIR" || true
KEYGUARD_SB="$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/KeyguardStatusBarView.java"
if [[ -f "$KEYGUARD_SB" ]]; then
  python3 "$AURORAOS/systemui/patches/patch_keyguard_privacy_dot_padding.py" "$KEYGUARD_SB" || true
fi

if section_enabled AURORA_SINGULARITY_REBRAND; then
  LUNARIS_MISC="$SETTINGS/Singularity/res/xml/lunaris_settings_miscellaneous.xml"
  for MISC_XML in \
  "$LUNARIS_MISC" \
  "$SOURCE_DIR/packages/apps/Singularity/res/xml/lunaris_settings_miscellaneous.xml"; do
  if [[ -f "$MISC_XML" ]]; then
    python3 "$AURORAOS/settings/patches/remove_spoofing_from_lunaris_misc.py" "$MISC_XML"
  fi
done

python3 "$AURORAOS/settings/patches/rebrand_lunaris_to_plasma.py" "$SOURCE_DIR"

for THEMES_XML in \
  "$SETTINGS/Singularity/res/xml/lunaris_settings_themes.xml" \
  "$SOURCE_DIR/packages/apps/Singularity/res/xml/lunaris_settings_themes.xml"; do
  if [[ -f "$THEMES_XML" ]]; then
    python3 "$AURORAOS/settings/patches/add_boot_animation_themes.py" "$THEMES_XML"
  fi
done

python3 "$AURORAOS/settings/patches/battery_state_database_export_schema.py" \
  "$SETTINGS/src/com/android/settings/fuelgauge/batteryusage/db/BatteryStateDatabase.java"

python3 "$AURORAOS/settings/patches/patch_homepage_monet_refresh.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF AURORA_SINGULARITY_REBRAND (skip)"
fi

if section_enabled AURORA_TOUCH_ROTATION; then
  TR_APP="$SOURCE_DIR/device/nubia/sm8650-common/TouchscreenRotation"
  TR_BP="$AURORAOS/patches/voltage-a17/sepolicy-touchscreenrotation/Android.bp"
  TR_TE="$AURORAOS/patches/voltage-a17/sepolicy-touchscreenrotation/touchscreenrotation_app.te"
  TR_SEAPP="$AURORAOS/patches/voltage-a17/sepolicy-touchscreenrotation/seapp_contexts.vendor"
  TR_SEPOL="$SOURCE_DIR/device/nubia/sm8650-common/sepolicy/vendor"
  # A17 Treble: APK must be vendor (not system_ext) when seapp_contexts is vendor.
  if [[ -f "$TR_BP" && -d "$TR_APP" ]]; then
    cp -a "$TR_BP" "$TR_APP/Android.bp"
    echo "[plasma] -> TouchscreenRotation Android.bp (vendor: true)"
  fi
  if [[ -d "$TR_SEPOL" ]]; then
    [[ -f "$TR_TE" ]] && cp -a "$TR_TE" "$TR_SEPOL/touchscreenrotation_app.te"
    [[ -f "$TR_SEAPP" ]] && cp -a "$TR_SEAPP" "$TR_SEPOL/seapp_contexts"
    echo "[plasma] -> TouchscreenRotation vendor sepolicy"
  fi
  if [[ -f "$TR_APP/src/org/lineageos/touchscreenrotation/RotationService.kt" ]]; then
    python3 "$AURORAOS/touch/patches/patch_touchscreen_rotation.py" "$SOURCE_DIR"
  fi
else
  echo "[patch-toggles] OFF AURORA_TOUCH_ROTATION (skip)"
fi

if section_enabled AURORA_PRODUCT_PROPS; then
  # --- AuroraOS product (ADB keys + default props) ---
  # Deduplicate ro.voltage.device: gen_build_prop must NOT emit it when
  # PRODUCT_SYSTEM_DEVICE is spoofed (PQ83A01) while version.mk sets cerro.
  GBP_SRC="$AURORAOS/patches/voltage-a17/gen_build_prop.py"
  GBP_DST="$SOURCE_DIR/build/soong/scripts/gen_build_prop.py"
  if [[ -f "$GBP_SRC" && -f "$GBP_DST" ]]; then
    cp -a "$GBP_SRC" "$GBP_DST"
    # Stale python_binary_host zip embeds old script — wipe so next bacon rebuilds it.
    rm -rf "$SOURCE_DIR/out/soong/.intermediates/build/soong/scripts/gen_build_prop" \
           "$SOURCE_DIR/out/host/linux-x86/bin/gen_build_prop" \
           "$SOURCE_DIR/out/soong/.intermediates/build/soong/system-build.prop" 2>/dev/null || true
    echo "[plasma] -> gen_build_prop.py (skip duplicate ro.voltage.device; wiped host tool cache)"
  fi
  mkdir -p "$SOURCE_DIR/vendor/auroraos/product"
  if [[ -f "$HOME/.android/adbkey.pub" ]]; then
    cp -a "$HOME/.android/adbkey.pub" "$AURORAOS/product/adb_keys"
    echo "[plasma] synced host ~/.android/adbkey.pub -> vendor/auroraos/product/adb_keys"
  fi
  install -D "$AURORAOS/product/adb_keys" "$SOURCE_DIR/vendor/auroraos/product/adb_keys"
  install -D "$AURORAOS/product/auroraos.mk" "$SOURCE_DIR/vendor/auroraos/product/auroraos.mk"
  if [[ -f "$AURORAOS/product/aurora_adb.rc" ]]; then
    install -D "$AURORAOS/product/aurora_adb.rc" "$SOURCE_DIR/vendor/auroraos/product/aurora_adb.rc"
  fi
  if [[ -f "$AURORAOS/bionic/rom_hide_exclude.list" ]]; then
    install -D "$AURORAOS/bionic/rom_hide_exclude.list" \
      "$SOURCE_DIR/vendor/auroraos/bionic/rom_hide_exclude.list"
  fi
  echo "[plasma] -> $SOURCE_DIR/vendor/auroraos/product/adb_keys"

  if [[ -f "$SOURCE_DIR/vendor/addons/config.mk" ]]; then
    PRODUCT_CONFIG="$SOURCE_DIR/vendor/addons/config.mk"
  elif [[ -f "$SOURCE_DIR/vendor/extras/config.mk" ]]; then
    PRODUCT_CONFIG="$SOURCE_DIR/vendor/extras/config.mk"
  elif [[ -f "$SOURCE_DIR/device/nubia/cerro/aurora_branding.mk" ]]; then
    PRODUCT_CONFIG="$SOURCE_DIR/device/nubia/cerro/aurora_branding.mk"
  else
    echo "[plasma] 错误: 未找到可合并 product props 的 mk（addons/extras/aurora_branding）" >&2
    exit 1
  fi

  python3 - "$PRODUCT_CONFIG" "$AURORAOS/product/auroraos.mk" <<'PY'
import sys
from pathlib import Path

config = Path(sys.argv[1])
snippet_path = Path(sys.argv[2])
text = config.read_text(encoding="utf-8")
marker = "# AuroraOS generic product tweaks"
inherit = "$(call inherit-product-if-exists, vendor/auroraos/product/auroraos.mk)"
# Prefer a single inherit line (avoids duplicating PRODUCT_* when branding mk is the hook)
block = f"{marker}\n{inherit}\n"
if marker in text:
    # keep anything after next blank section start is hard; replace from marker to EOF if only our block
    prefix = text.split(marker, 1)[0].rstrip()
    text = prefix + "\n\n" + block
elif inherit in text:
    pass
else:
    text = text.rstrip() + "\n\n" + block
config.write_text(text, encoding="utf-8")
print(f"[plasma] hooked product props via inherit in {config}")
PY
else
  echo "[patch-toggles] OFF AURORA_PRODUCT_PROPS (skip)"
fi

if section_enabled AURORA_OXYGEN_SOUNDS; then
  # --- OxygenOS sounds: merge flat into system picker lists (no sound-preset UI) ---
  bash "$ROOT/scripts/extract-oxygen-sounds.sh"
OXYGEN_PRE="$AURORAOS/prebuilt/sounds/oxygen"
AUDIO_ROOT=""
if [[ -d "$SOURCE_DIR/vendor/addons" ]]; then
  AUDIO_ROOT="$SOURCE_DIR/vendor/addons/prebuilt/product/media/audio"
elif [[ -d "$SOURCE_DIR/vendor/voltage" ]]; then
  AUDIO_ROOT="$SOURCE_DIR/vendor/auroraos/prebuilt/product/media/audio"
  echo "[plasma] Oxygen sounds -> vendor/auroraos/prebuilt（Voltage 无 vendor/addons）"
fi
if [[ -n "$AUDIO_ROOT" && -d "$OXYGEN_PRE/ringtones" ]]; then
  for sub in ringtones notifications alarms ui; do
    if [[ -d "$OXYGEN_PRE/$sub" ]]; then
      dst="$AUDIO_ROOT/$sub"
      mkdir -p "$dst"
      added=0
      for f in "$OXYGEN_PRE/$sub/"*.ogg; do
        [[ -f "$f" ]] || continue
        base=$(basename "$f")
        if [[ ! -f "$dst/$base" ]]; then
          cp -a "$f" "$dst/$base"
          added=$((added + 1))
        fi
      done
      echo "[plasma] -> media/audio/$sub (+$added oxygen ogg, flat)"
    fi
  done
else
  echo "[plasma] WARN: oxygen sounds missing or no audio install root; run scripts/extract-oxygen-sounds.sh"
fi
# 清理旧版音效预设残留（子目录会在列表里显示为路径）
if [[ -n "${AUDIO_ROOT:-}" ]]; then
  rm -rf \
    "$AUDIO_ROOT/ui_presets" \
    "$AUDIO_ROOT/sound_presets" \
    "$AUDIO_ROOT/ringtones/hydrogen" \
    "$AUDIO_ROOT/notifications/hydrogen" \
    "$AUDIO_ROOT/alarms/hydrogen" \
    "$AUDIO_ROOT/ringtones/oxygen" \
    "$AUDIO_ROOT/notifications/oxygen" \
    "$AUDIO_ROOT/alarms/oxygen"
fi

python3 "$AURORAOS/frameworks/base/patches/revert_sound_preset.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF AURORA_OXYGEN_SOUNDS (skip)"
fi

if section_enabled AURORA_DEFAULT_APPS_RECEIVER; then
  # --- Boot receiver for default IME / browser ---
  python3 - "$SETTINGS/AndroidManifest.xml" \
  "$AURORAOS/personalizations/patches/AndroidManifest_default_apps.snippet" <<'PY'
import sys
from pathlib import Path

manifest = Path(sys.argv[1])
snippet = Path(sys.argv[2]).read_text(encoding="utf-8")
text = manifest.read_text(encoding="utf-8")
marker = "com.custom.settings.AuroraOsDefaultAppsReceiver"
if marker in text:
    import re
    pattern = r'        <receiver\n            android:name="com\.custom\.settings\.AuroraOsDefaultAppsReceiver"[\s\S]*?        </receiver>\n'
    if re.search(pattern, text):
        text = re.sub(pattern, snippet, text, count=1)
        manifest.write_text(text, encoding="utf-8")
        print(f"[plasma] refreshed {manifest} (AuroraOsDefaultAppsReceiver)")
    else:
        print("[plasma] AndroidManifest: default apps receiver already present")
    sys.exit(0)
anchor = "    </application>"
idx = text.rfind(anchor)
if idx == -1:
    sys.exit("AndroidManifest.xml: </application> not found")
text = text[:idx] + snippet + text[idx:]
manifest.write_text(text, encoding="utf-8")
print(f"[plasma] patched {manifest} (AuroraOsDefaultAppsReceiver)")
PY
else
  echo "[patch-toggles] OFF AURORA_DEFAULT_APPS_RECEIVER (skip)"
fi

# AviumUI patches: see apply-cerro-lunaris-build.sh (after restore-lunaris-systemui-build.sh)

if [[ -x "$ROOT/scripts/aurora-backup.sh" ]]; then
  bash "$ROOT/scripts/aurora-backup.sh" finish "$BACKUP_TASK" "${BACKUP_PATHS[@]}"
fi

echo "[plasma] 完成。请运行 scripts/build-cerro-daemon.sh va 编译完整刷机包。"
