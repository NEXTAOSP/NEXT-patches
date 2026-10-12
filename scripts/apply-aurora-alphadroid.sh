#!/usr/bin/env bash
# Apply AlphaDroid personalization stack into Voltage source tree.
# Truth source: vendor/auroraos/alphadroid/
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
ALPHA="$ROOT/vendor/auroraos/alphadroid"
PATCHES="$ALPHA/patches"
MARKER="AuroraOS: AlphaDroid personalizations"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[alphadroid] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

if [[ ! -d "$ALPHA/AlphaSettings" ]]; then
  echo "[alphadroid] 错误: 缺少真相源 $ALPHA/AlphaSettings"
  exit 1
fi

echo "[alphadroid] SOURCE_DIR=$SOURCE_DIR"

# --- lineage-sdk (org.lineageos.platform + LineagePreferenceLib) ---
mkdir -p "$SOURCE_DIR/lineage-sdk"
rsync -a --delete \
  --exclude '.git' \
  "$ALPHA/lineage-sdk/" "$SOURCE_DIR/lineage-sdk/"
echo "[alphadroid] -> lineage-sdk/"

# --- axion-sdk (ax_compose / ax_kt / platform hooks) ---
mkdir -p "$SOURCE_DIR/axion-sdk"
rsync -a --delete \
  --exclude '.git' \
  "$ALPHA/axion-sdk/" "$SOURCE_DIR/axion-sdk/"
echo "[alphadroid] -> axion-sdk/"

# --- vendor addons (themes / icon packs / fonts) ---
# Single Soong path only: vendor/addons (do NOT also mirror under vendor/auroraos/…)
mkdir -p "$SOURCE_DIR/vendor/addons"
rsync -a --delete \
  --exclude '.git' \
  "$ALPHA/vendor_addons/" "$SOURCE_DIR/vendor/addons/"
# Remove stale dual copy if a previous apply left it in the tree
rm -rf "$SOURCE_DIR/vendor/auroraos/alphadroid/vendor_addons"
echo "[alphadroid] -> vendor/addons/"

# Drop addons prebuilt fonts that collide with Voltage soong installs (same product/fonts path)
python3 "$PATCHES/patch_prune_voltage_font_overlaps.py" \
  "$SOURCE_DIR" "$PATCHES/voltage_font_overlap.txt"

python3 "$PATCHES/patch_soong_dedupe_alphadroid.py" "$SOURCE_DIR"

# --- Apps ---
rsync -a --delete --exclude '.git' "$ALPHA/AlphaVisuals/" \
  "$SOURCE_DIR/packages/apps/AlphaVisuals/"
rsync -a --delete --exclude '.git' "$ALPHA/AlphaThemePicker/" \
  "$SOURCE_DIR/packages/apps/AlphaThemePicker/"
if [[ -d "$ALPHA/WallpaperEffects" ]]; then
  rsync -a --delete --exclude '.git' "$ALPHA/WallpaperEffects/" \
    "$SOURCE_DIR/packages/apps/WallpaperEffects/"
fi
if [[ -d "$ALPHA/QuickLook" ]]; then
  rsync -a --delete --exclude '.git' "$ALPHA/QuickLook/" \
    "$SOURCE_DIR/packages/services/QuickLook/"
fi
echo "[alphadroid] -> AlphaVisuals / AlphaThemePicker / WallpaperEffects / QuickLook"
python3 "$PATCHES/patch_alphadroid_gson_dep.py" "$SOURCE_DIR"
python3 "$ROOT/vendor/auroraos/alphadroid/patches/patch_theme_picker_grid_cursor.py" "$SOURCE_DIR"

# --- AlphaSettings into Settings ---
SETTINGS="$SOURCE_DIR/packages/apps/Settings"
rsync -a --delete --exclude '.git' "$ALPHA/AlphaSettings/" "$SETTINGS/AlphaSettings/"
if [[ -d "$ALPHA/settings-wiring/res-alpha" ]]; then
  rsync -a --delete "$ALPHA/settings-wiring/res-alpha/" "$SETTINGS/res-alpha/"
fi
python3 "$PATCHES/patch_settings_alphadroid_wiring.py" \
  "$SETTINGS" \
  "$ALPHA/settings-wiring/AndroidManifest.alpha.snippet.xml"
python3 "$PATCHES/patch_settings_homepage_alpha_tile.py" "$SETTINGS/res/xml"
python3 "$PATCHES/patch_settings_proguard_alpha_keep.py" "$SETTINGS/proguard.flags"

# --- Framework ThemeEngine + util.alpha ---
FB="$SOURCE_DIR/frameworks/base"

# AlphaSettings Sound.java needs Settings.Secure.VOLUME_DIALOG_HAPTIC_FEEDBACK
# (snippet shared with Infinity QS; AlphaSettings must not depend on QS_INFINITY=1).
python3 - "$FB/core/java/android/provider/Settings.java" \
  "$ROOT/vendor/auroraos/frameworks/base/patches/settings_secure_constants.snippet" <<'PY'
from pathlib import Path
import sys
settings, snip_path = Path(sys.argv[1]), Path(sys.argv[2])
text = settings.read_text(encoding="utf-8")
if "VOLUME_DIALOG_HAPTIC_FEEDBACK" in text:
    print("[alphadroid] VOLUME_DIALOG_HAPTIC_FEEDBACK already in Settings.java")
    raise SystemExit(0)
snippet = snip_path.read_text(encoding="utf-8")
anchor = '        public static final String VOLUME_DIALOG_DISMISS_TIMEOUT = "volume_dialog_dismiss_timeout";\n'
if anchor not in text:
    raise SystemExit("Settings.java: VOLUME_DIALOG_DISMISS_TIMEOUT anchor missing")
settings.write_text(text.replace(anchor, anchor + "\n" + snippet + "\n", 1), encoding="utf-8")
print("[alphadroid] +VOLUME_DIALOG_HAPTIC_FEEDBACK -> Settings.java")
PY

mkdir -p "$FB/core/java/android/content/res"
mkdir -p "$FB/core/java/com/android/internal/util/alpha"
mkdir -p "$FB/services/core/java/com/android/server/theme"
cp -a "$ALPHA/frameworks/base/core/java/android/content/res/"*.java \
  "$FB/core/java/android/content/res/" 2>/dev/null || true
cp -a "$ALPHA/frameworks/base/core/java/android/content/res/"*.aidl \
  "$FB/core/java/android/content/res/" 2>/dev/null || true
rsync -a "$ALPHA/frameworks/base/core/java/com/android/internal/util/alpha/" \
  "$FB/core/java/com/android/internal/util/alpha/"
# UserStyleSettings shared between SystemUI ui-style tiles and Settings
if [[ -d "$ALPHA/frameworks/base/core/java/com/android/internal/alpha/style" ]]; then
  mkdir -p "$FB/core/java/com/android/internal/alpha/style"
  rsync -a "$ALPHA/frameworks/base/core/java/com/android/internal/alpha/style/" \
    "$FB/core/java/com/android/internal/alpha/style/"
  echo "[alphadroid] -> com.android.internal.alpha.style"
fi
rsync -a "$ALPHA/frameworks/base/services/core/java/com/android/server/theme/" \
  "$FB/services/core/java/com/android/server/theme/"
echo "[alphadroid] -> ThemeEngine + util.alpha + ThemeEngineManagerService"

# Ensure frameworks_base picks up ThemeEngine AIDL (frameworks usually globs core/java)
# Soft-check presence
[[ -f "$FB/core/java/android/content/res/ThemeEngine.java" ]] || {
  echo "[alphadroid] 错误: ThemeEngine.java 未写入" >&2
  exit 1
}

# SystemServer registration
SS="$FB/services/java/com/android/server/SystemServer.java"
if [[ ! -f "$SS" ]]; then
  SS="$FB/services/core/java/com/android/server/SystemServer.java"
fi
python3 "$PATCHES/patch_systemserver_themeengine.py" "$SS"

# ThemeEngine Context constant + util.alpha resources + restartSystemUI binder path
python3 "$PATCHES/patch_framework_alphadroid_hooks.py" "$FB"

# MetricsEvent.ALPHA (AlphaSettings getMetricsCategory)
python3 "$PATCHES/patch_metrics_alphadroid.py" \
  "$FB/proto/src/metrics_constants/metrics_constants.proto"

# Settings provider keys
python3 "$PATCHES/patch_settings_provider_keys.py" \
  "$FB/core/java/android/provider/Settings.java" \
  "$ALPHA/frameworks/settings_keys_by_class.java.txt"

# Settings.Secure int enums used by Alpha Buttons (RING_HOME_BUTTON_BEHAVIOR_*)
python3 "$PATCHES/patch_settings_alphadroid_int_constants.py" \
  "$FB/core/java/android/provider/Settings.java"

# LineagePreferenceLib needs Settings.getString(cr,name,def) + remote-pref permission
python3 "$PATCHES/patch_settings_getstring_default.py" \
  "$FB/core/java/android/provider/Settings.java"
python3 "$PATCHES/patch_lineage_preferencelib_voltage.py" \
  "$SOURCE_DIR/lineage-sdk" "$FB"

# --- SystemUI feature modules ---
SYSUI="$FB/packages/SystemUI"
for mod in alpha axdynamicbar edgelight quicklook; do
  src="$ALPHA/frameworks/base/packages/SystemUI/src/com/android/systemui/$mod"
  dst="$SYSUI/src/com/android/systemui/$mod"
  if [[ -d "$src" ]]; then
    rsync -a --delete "$src/" "$dst/"
    echo "[alphadroid] -> SystemUI/$mod"
  fi
done
# Alpha SystemUI resources (strings/layouts/drawables for axdynamicbar, ui style, weather tiles)
if [[ -d "$ALPHA/frameworks/base/packages/SystemUI/res" ]]; then
  rsync -a "$ALPHA/frameworks/base/packages/SystemUI/res/" "$SYSUI/res/"
  echo "[alphadroid] -> SystemUI/res (alpha overlays)"
fi
# Alpha-only clock data models for QuickLook / AxClock (do NOT overwrite Voltage
# ClockEvents/ClockFaceEvents — Voltage uses VRect; full Alpha rsync breaks FlexClock).
CLK_SRC="$ALPHA/frameworks/base/packages/SystemUI/plugin/src/com/android/systemui/plugins/keyguard/ui/clocks"
CLK_DST="$SYSUI/plugin/src/com/android/systemui/plugins/keyguard/ui/clocks"
mkdir -p "$CLK_DST"
for f in CalendarSimpleData.kt ClockData.kt ClockWeatherData.kt SmartspaceData.kt; do
  if [[ -f "$CLK_SRC/$f" ]]; then
    install -D "$CLK_SRC/$f" "$CLK_DST/$f"
  fi
done
python3 "$PATCHES/patch_plugin_clock_ax_events.py" "$CLK_DST"
python3 "$PATCHES/patch_customization_clockevents_reactive.py" "$SYSUI/customization"
echo "[alphadroid] -> SystemUI plugin clock data models + Ax event hooks"

# AxClock shared clocks for AlphaThemePicker + lockscreen (SystemUICustomizationLib)
# Do NOT overlay Alpha Default/Flex/AnimatableClockView — Voltage TextAnimator dropped
# GlyphCallback; Voltage FlexClock lives under shared/clocks/controller/.
AXCLK_SRC="$ALPHA/frameworks/base/packages/SystemUI/customization"
AXCLK_DST="$SYSUI/customization"
if [[ -d "$AXCLK_SRC/src" ]]; then
  rsync -a \
    --exclude '**/AnimatableClockView.kt' \
    --exclude '**/DefaultClockController.kt' \
    --exclude '**/shared/clocks/FlexClockController.kt' \
    --exclude '**/shared/clocks/FlexClockFaceController.kt' \
    --exclude '**/shared/clocks/FlexClockTextViewController.kt' \
    --exclude '**/shared/clocks/FlexClockViewGroupController.kt' \
    --exclude '**/shared/clocks/ClockRegistry.kt' \
    --exclude '**/shared/clocks/DefaultClockProvider.kt' \
    --exclude '**/shared/clocks/controller/' \
    --exclude '**/shared/clocks/view/BitmapClockView.kt' \
    --exclude '**/shared/clocks/view/BitmapClockViewGroup.kt' \
    --exclude '**/shared/clocks/view/FlexClockTextView.kt' \
    --exclude '**/shared/clocks/view/FlexClockViewGroup.kt' \
    --exclude '**/shared/clocks/FlexClockContext.kt' \
    "$AXCLK_SRC/src/" "$AXCLK_DST/src/"
  echo "[alphadroid] -> SystemUI/customization AxClock sources (Voltage-safe)"
fi
if [[ -d "$AXCLK_SRC/res" ]]; then
  rsync -a \
    --exclude 'layout/clock_default_large.xml' \
    --exclude 'layout/clock_default_small.xml' \
    "$AXCLK_SRC/res/" "$AXCLK_DST/res/"
  echo "[alphadroid] -> SystemUI/customization AxClock resources (Voltage-safe)"
fi
python3 "$PATCHES/patch_systemui_customization_axclock.py" \
  "$AXCLK_DST/Android.bp"

# MediaSessionManager / ScrimUtils Alpha listener APIs
for rel in \
  src/com/android/systemui/media/MediaSessionManager.kt \
  src/com/android/systemui/util/ScrimUtils.kt \
  src/com/android/systemui/statusbar/data/repository/StatusBarModeRepositoryStore.kt; do
  if [[ -f "$ALPHA/frameworks/base/packages/SystemUI/$rel" ]]; then
    install -D "$ALPHA/frameworks/base/packages/SystemUI/$rel" "$SYSUI/$rel"
    echo "[alphadroid] -> SystemUI/$rel"
  fi
done

# AlphaVisuals Theme Store: charging animation views + Voltage-adapted controller
CHG_SRC="$ALPHA/frameworks/base/packages/SystemUI/src/com/android/systemui/charging"
CHG_DST="$SYSUI/src/com/android/systemui/charging"
mkdir -p "$CHG_DST"
for f in AXRippleView.kt AXChargingCircleView.kt WiredChargingRippleController.kt; do
  if [[ -f "$CHG_SRC/$f" ]]; then
    install -D "$CHG_SRC/$f" "$CHG_DST/$f"
  fi
done
# Charging circle drawables (config arrays/bools already in vendor SystemUI res rsync)
DRAW_SRC="$ALPHA/frameworks/base/packages/SystemUI/res/drawable"
DRAW_DST="$SYSUI/res/drawable"
mkdir -p "$DRAW_DST"
for f in charging_circle_bolt.xml charging_circle_bg.xml charging_circle_bg_low.xml \
         charging_circle_progress.xml charging_circle_progress_low.xml \
         charging_circle_endpoint.xml charging_circle_endpoint_low.xml; do
  if [[ -f "$DRAW_SRC/$f" ]]; then
    install -D "$DRAW_SRC/$f" "$DRAW_DST/$f"
  fi
done
echo "[alphadroid] -> SystemUI charging animation (AXRipple / AXCircle / controller)"

python3 "$PATCHES/patch_systemui_alphadroid_deps.py" "$SYSUI/Android.bp"
python3 "$PATCHES/patch_systemui_alphadroid_dagger.py" "$SYSUI/src"
python3 "$PATCHES/patch_systemui_voltage_api_bridges.py" "$SYSUI"
python3 "$PATCHES/patch_keyguard_indication_ax.py"   "$SYSUI/src/com/android/systemui/statusbar/KeyguardIndicationController.java"
# ThemeIcon / ThemedBattery / battery_bar / QSTileStyleWrapper call-sites
python3 "$PATCHES/patch_systemui_alpha_visuals.py" "$SYSUI" \
  "$ALPHA/frameworks/base/packages/SystemUI"
# Brightness + volume dialog surfaces for Alpha UI Styles (not just QS tiles)
python3 "$PATCHES/patch_systemui_alpha_uistyles_surfaces.py" "$SYSUI/src/com/android/systemui"
# Clock background chip + status-bar extra padding (Settings writers already present)
python3 "$PATCHES/patch_systemui_clock_chip_padding.py" "$SYSUI"
# Compose AxDynamicBarChip into StatusBarRoot (manager already CoreStartable)
python3 "$PATCHES/patch_systemui_statusbar_axdynamicbar.py" "$SYSUI"
# Lockscreen Dynamic Bar section + indication notify/suppress
python3 "$PATCHES/patch_systemui_keyguard_axdynamicbar.py" "$SYSUI" \
  "$ALPHA/frameworks/base/packages/SystemUI"
# Back gesture arrow modes (STOCK/FILL/CUSTOM_PATH) — keep Voltage drawDoubleArrow
python3 "$PATCHES/patch_systemui_back_panel.py" "$SYSUI"
# ThemeOverlayApplier categories for AlphaVisuals Theme Store styles
python3 "$PATCHES/patch_systemui_theme_overlay_applier.py" "$SYSUI"
# Live ThemeEngine refresh for QS / ThemeIcon tiles
python3 "$PATCHES/patch_systemui_qshost_themeengine.py" "$SYSUI"
# Volume dialog / stream slider UI Styles (VolumeSliderStyleManager on AudioStreamSliderViewModel)
python3 "$PATCHES/patch_systemui_volume_slider_style.py" "$SYSUI"

# --- Ax / Rising QS (gated by aurora_qs_framework == 2) ---
# Truth: vendor/.../qs/ax + compose helpers; surgical Voltage QSFragmentCompose wiring.
python3 "$PATCHES/patch_systemui_ax_qs.py" \
  "$SYSUI" \
  "$ALPHA/frameworks/base/packages/SystemUI"
echo "[alphadroid] -> Ax QS (Rising / aurora_qs_framework=2)"


# --- Product makefile + ThemeEngine sepolicy ---
install -D "$ALPHA/product.mk" "$SOURCE_DIR/vendor/auroraos/product/alphadroid.mk"
# Also sync truth product.mk under vendor plasma mirror for inherit-product-if-exists
install -D "$ALPHA/product.mk" "$SOURCE_DIR/vendor/auroraos/alphadroid/product.mk"
mkdir -p "$SOURCE_DIR/vendor/auroraos/alphadroid/sepolicy"
rsync -a --delete "$ALPHA/sepolicy/" "$SOURCE_DIR/vendor/auroraos/alphadroid/sepolicy/"
echo "[alphadroid] -> vendor/auroraos/alphadroid/sepolicy/ (theme_engine)"

# Wire into cerro / voltage product if not already
wire_mk() {
  local mk="$1"
  [[ -f "$mk" ]] || return 0
  if grep -q 'vendor/auroraos/product/alphadroid.mk' "$mk"; then
    echo "[alphadroid] product already inherits alphadroid.mk in $(basename "$mk")"
    return 0
  fi
  printf '\n# %s\n$(call inherit-product-if-exists, vendor/auroraos/product/alphadroid.mk)\n' \
    "$MARKER" >>"$mk"
  echo "[alphadroid] wired inherit into $mk"
}

# Device truth + source device tree
# voltage_cerro inherits plasma_branding.mk (not aurora_branding.mk)
wire_mk "$ROOT/devices/nubia/cerro/plasma_branding.mk"
wire_mk "$ROOT/devices/nubia/cerro/aurora_branding.mk"
wire_mk "$ROOT/devices/nubia/cerro/voltage_cerro.mk"
wire_mk "$SOURCE_DIR/device/nubia/cerro/plasma_branding.mk"
wire_mk "$SOURCE_DIR/device/nubia/cerro/aurora_branding.mk"
wire_mk "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk"
# Fallback: vendor plasma product common
if [[ -f "$SOURCE_DIR/vendor/auroraos/product/plasma.mk" ]]; then
  wire_mk "$SOURCE_DIR/vendor/auroraos/product/plasma.mk"
fi
if [[ -f "$ROOT/vendor/auroraos/product/plasma.mk" ]]; then
  wire_mk "$ROOT/vendor/auroraos/product/plasma.mk"
fi

echo "[alphadroid] done ($MARKER)"
