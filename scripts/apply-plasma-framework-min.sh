#!/usr/bin/env bash
# PlasmaOS 编译 Settings 所需的最小 framework 补丁
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
PLASMAOS="$ROOT/vendor/plasmaos"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[artistos-framework-min] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

python3 "$PLASMAOS/frameworks/base/patches/revert_sound_preset.py" "$SOURCE_DIR"

BATTERY_DB="$SOURCE_DIR/packages/apps/Settings/src/com/android/settings/fuelgauge/batteryusage/db/BatteryStateDatabase.java"
python3 "$PLASMAOS/settings/patches/battery_state_database_export_schema.py" "$BATTERY_DB"

echo "[artistos-framework-min] 完成。编译 Settings 前请先: mka framework -j2"
