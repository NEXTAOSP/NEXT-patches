#!/usr/bin/env bash
# Settings APK：编入 Personalizations、注册 Fragment、Settings 主页 AuroraAOSP Plus! 入口
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AURORAOS="$ROOT/vendor/auroraos"
SETTINGS="$SOURCE_DIR/packages/apps/Settings"

if [[ ! -d "$SETTINGS" ]]; then
  echo "[plasma-settings] 错误: Settings 源码不存在: $SETTINGS"
  exit 1
fi

python3 "$AURORAOS/settings/patches/android_bp_personalizations.py" "$SETTINGS/Android.bp"
python3 "$AURORAOS/settings/patches/settings_gateway_plasma.py" \
  "$SETTINGS/src/com/android/settings/core/gateway/SettingsGateway.java"

mkdir -p "$SETTINGS/res/layout" \
         "$SETTINGS/res/values" \
         "$SETTINGS/res/values-zh-rCN" \
         "$SETTINGS/src/com/android/settings/deviceinfo/aboutphone"
cp -a "$AURORAOS/settings/res/layout/aurora_about_device_sw.xml" "$SETTINGS/res/layout/"
cp -a "$AURORAOS/settings/res/layout/aurora_about_device_hw.xml" "$SETTINGS/res/layout/"
cp -a "$AURORAOS/settings/res/values/aurora_about_strings.xml" "$SETTINGS/res/values/"
cp -a "$AURORAOS/settings/res/values-zh-rCN/aurora_about_strings.xml" "$SETTINGS/res/values-zh-rCN/"
cp -a "$AURORAOS/settings/src/com/android/settings/deviceinfo/aboutphone/PlasmaAboutDevicePreferenceController.kt" \
  "$SETTINGS/src/com/android/settings/deviceinfo/aboutphone/"
python3 "$AURORAOS/settings/patches/patch_about_phone.py" "$SETTINGS"

python3 "$AURORAOS/settings/patches/battery_state_database_export_schema.py" \
  "$SETTINGS/src/com/android/settings/fuelgauge/batteryusage/db/BatteryStateDatabase.java"

python3 - "$SETTINGS/res/xml" "$AURORAOS/settings/res/xml/top_level_aurora_plus.xml" \
  "$AURORAOS/settings/res/xml/system_dashboard_special_features.xml" <<'PY'
import re
import sys
from pathlib import Path

res_xml = Path(sys.argv[1])
homepage_snippet = Path(sys.argv[2]).read_text(encoding="utf-8").strip() + "\n"
# system_snippet unused; keep argv for call-site compatibility
_ = Path(sys.argv[3]).read_text(encoding="utf-8").strip()

HOMEPAGE_ANCHORS = (
    '        <com.android.settings.widget.HomepagePreference\n            android:fragment="org.lunaris.settings.LunarisSettings"',
    '        <com.android.settings.widget.HomepagePreference\n            android:fragment="com.android.settings.network.NetworkDashboardFragment"',
)

for name in (
    "top_level_settings.xml",
    "top_level_settings_expressive.xml",
    "top_level_settings_expressive_desktop.xml",
):
    path = res_xml / name
    if not path.is_file():
        print(f"[plasma-settings] 跳过缺失 {path}")
        continue
    text = path.read_text(encoding="utf-8")
    if 'android:key="top_level_aurora_plus"' not in text:
        anchor = next((a for a in HOMEPAGE_ANCHORS if a in text), None)
        if anchor is None:
            print(f"[plasma-settings] 跳过: {path}: homepage anchor not found")
            continue
        text = text.replace(anchor, homepage_snippet + anchor, 1)
        print(f"[plasma-settings] inserted AuroraAOSP Plus! on homepage in {path}")
    else:
        print(f"[plasma-settings] homepage entry already in {path}")
    path.write_text(text, encoding="utf-8")

system_dash = res_xml / "system_dashboard_fragment.xml"
if system_dash.is_file():
    text = system_dash.read_text(encoding="utf-8")
    text = re.sub(
        r"\n\s*<!-- AuroraOS: Special Features \(Settings > System\) -->.*?"
        r'android:fragment="com\.custom\.settings\.fragments\.AuroraOsFeaturesFragment"\s*/>\s*',
        "\n",
        text,
        count=1,
        flags=re.DOTALL,
    )
    if 'android:key="aurora_special_features"' in text:
        print(f"[plasma-settings] WARN: aurora_special_features still in {system_dash}")
    else:
        print(f"[plasma-settings] removed System > Special features entry from {system_dash}")
    system_dash.write_text(text, encoding="utf-8")
else:
    print(f"[plasma-settings] 跳过: 无 {system_dash}")
PY

echo "[plasma-settings] 完成（Android.bp + SettingsGateway + homepage AuroraAOSP Plus!）"
