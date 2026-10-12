#!/usr/bin/env bash
# 启用 cerro UDFPS 自定义指纹图标（Evolution X / crDroid / Lunaris 方案）并缩小锁屏图标
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AURORAOS="$ROOT/vendor/auroraos"
DEVICE_SRC="$ROOT/devices/nubia/cerro"
DEVICE_DST="$SOURCE_DIR/device/nubia/cerro"
SYSUI="$SOURCE_DIR/frameworks/base/packages/SystemUI"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[plasma-udfps] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

# --- 设备树：TARGET_CUSTOM_UDFPS + SystemUI overlay 缩放 ---
mkdir -p "$(dirname "$DEVICE_DST")"
for f in BoardConfig.mk device.mk; do
  if [[ -f "$DEVICE_SRC/$f" ]]; then
    cp -a "$DEVICE_SRC/$f" "$DEVICE_DST/$f"
    echo "[plasma-udfps] -> $DEVICE_DST/$f"
  fi
done
if [[ -d "$DEVICE_SRC/overlay/SystemUIResCerro" ]]; then
  mkdir -p "$DEVICE_DST/overlay"
  rm -rf "$DEVICE_DST/overlay/SystemUIResCerro"
  cp -a "$DEVICE_SRC/overlay/SystemUIResCerro" "$DEVICE_DST/overlay/"
  echo "[plasma-udfps] -> $DEVICE_DST/overlay/SystemUIResCerro/"
fi

# --- SystemUI：锁屏图标缩放 + 自定义图标绘制 ---
VENDOR_FP="$AURORAOS/systemui/frameworks/base/packages/SystemUI/src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt"
DST_FP="$SYSUI/src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt"
cp -a "$VENDOR_FP" "$DST_FP"
echo "[plasma-udfps] -> $DST_FP"

python3 "$AURORAOS/systemui/patches/device_entry_icon_scale.py" \
  "$SYSUI/src/com/android/systemui/keyguard/ui/view/DeviceEntryIconView.kt"

# 默认缩放（overlay 可覆盖 config_udfps_prebuilt_icon_scale）
FALLBACK_DIMENS="$SYSUI/res/values/aurora_udfps_config.xml"
cat > "$FALLBACK_DIMENS" <<'EOF'
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <item name="config_udfps_prebuilt_icon_scale" format="float" type="dimen">1.0</item>
</resources>
EOF
echo "[plasma-udfps] -> $FALLBACK_DIMENS (overlay 优先)"

python3 "$AURORAOS/systemui/patches/udfps_icon_drawable_scale.py" \
  "$SYSUI/src/com/android/systemui/biometrics/UdfpsIconDrawable.java"

# --- Personalizations（Settings 特色功能入口）---
PERS="$SOURCE_DIR/packages/apps/Settings/Personalizations"
mkdir -p "$PERS/src" "$PERS/res/layout" "$PERS/res/xml" "$PERS/res/values" "$PERS/res/values-zh-rCN"
rsync -a "$AURORAOS/personalizations/src/" "$PERS/src/"
cp -a "$AURORAOS/personalizations/res/xml/aurora_udfps.xml" "$PERS/res/xml/"
cp -a "$AURORAOS/personalizations/res/xml/aurora_features_dashboard.xml" "$PERS/res/xml/"
cp -a "$AURORAOS/personalizations/res/layout/aurora_udfps_icon_grid.xml" "$PERS/res/layout/"
cp -a "$AURORAOS/personalizations/res/layout/aurora_udfps_icon_item.xml" "$PERS/res/layout/"
cp -a "$AURORAOS/personalizations/res/values/aurora_strings.xml" "$PERS/res/values/"
cp -a "$AURORAOS/personalizations/res/values/aurora_arrays.xml" "$PERS/res/values/"
cp -a "$AURORAOS/personalizations/res/values-zh-rCN/aurora_strings.xml" "$PERS/res/values-zh-rCN/"
rm -f "$PERS/res/xml/special_features_dashboard_plasma.xml"
rm -f "$SOURCE_DIR/packages/apps/Settings/src/com/custom/settings/AuroraOsInputMethodReceiver.java"
echo "[plasma-udfps] -> Personalizations（含 aurora_features_dashboard 指纹入口）"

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

block_re = re.compile(
    r"\n\s*<!-- AuroraOS:.*?-->\s*\n(?:\s*<Preference[\s\S]*?/>)+\s*",
    re.MULTILINE,
)
if block_re.search(text):
    text = block_re.sub("\n\n" + snippet + "\n", text, count=1)
elif 'android:key="aurora_udfps"' not in text:
    text = text.replace(marker, "\n\n" + snippet + "\n" + marker, 1)

dash.write_text(text, encoding="utf-8")
print(f"[plasma-udfps] synced AuroraOS entries in {dash}")
PY
else
  echo "[plasma-udfps] WARN: $DASH 不存在，请先运行 apply-aurora-system.sh"
fi

# --- Settings：编入 Personalizations + 系统仪表盘入口 ---
bash "$ROOT/scripts/apply-aurora-settings-wiring.sh"

echo "[plasma-udfps] 完成。"
echo "[plasma-udfps] 设置路径：设置主页 → AuroraAOSP Plus! → 指纹图标"
echo "[plasma-udfps] 备选：设置 → Lunaris → 锁屏 → UDFPS 自定义"
