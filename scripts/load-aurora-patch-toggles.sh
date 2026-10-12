#!/usr/bin/env bash
# 从 docs/aurora-patch-toggles.md 读取 KEY=0|1 开关。
# 顶层开关缺省 = 1；AURORA_SYSTEM 子项缺省时继承 AURORA_SYSTEM（默认 1）。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOGGLES_FILE="${AURORA_PATCH_TOGGLES:-$ROOT/docs/aurora-patch-toggles.md}"

declare -gA PATCH_VALUES=()

if [[ ! -f "$TOGGLES_FILE" ]]; then
  echo "[patch-toggles] 错误: 未找到 $TOGGLES_FILE" >&2
  exit 1
fi

while IFS= read -r line; do
  line="${line%%#*}"
  line="${line//$'\r'/}"
  [[ "$line" =~ ^[[:space:]]*$ ]] && continue
  if [[ "$line" =~ ^([A-Za-z0-9_]+)[[:space:]]*=[[:space:]]*([01])[[:space:]]*$ ]]; then
    PATCH_VALUES["${BASH_REMATCH[1]}"]="${BASH_REMATCH[2]}"
    export "PATCH_${BASH_REMATCH[1]}=${BASH_REMATCH[2]}"
  fi
done < "$TOGGLES_FILE"

# AURORA_SYSTEM 子项（未单独列出时继承 AURORA_SYSTEM）
AURORA_SYSTEM_SECTIONS=(
  AURORA_BOOTANIMATION
  AURORA_FONTS
  AURORA_NETWORK_STACK_OVERLAY
  AURORA_LAUNCHER_MISC
  AURORA_INFINITY_ANIMATIONS
  AURORA_INFINITY_QQ_COMPAT
  AURORA_ROM_HIDE
  AURORA_SETTINGS_LIB_DATA_USAGE
  AURORA_PERSONALIZATIONS
  AURORA_SINGULARITY_REBRAND
  AURORA_TOUCH_ROTATION
  AURORA_PRODUCT_PROPS
  AURORA_OXYGEN_SOUNDS
  AURORA_DEFAULT_APPS_RECEIVER
)

patch_enabled() {
  local key=$1
  if [[ -v PATCH_VALUES[$key] ]]; then
    [[ "${PATCH_VALUES[$key]}" == "1" ]]
  else
    return 0
  fi
}

section_enabled() {
  local key=$1
  if [[ -v PATCH_VALUES[$key] ]]; then
    [[ "${PATCH_VALUES[$key]}" == "1" ]]
    return
  fi
  if [[ -v PATCH_VALUES[AURORA_SYSTEM] ]]; then
    [[ "${PATCH_VALUES[AURORA_SYSTEM]}" == "1" ]]
  else
    return 0
  fi
}

any_aurora_system_section_enabled() {
  local key
  for key in "${AURORA_SYSTEM_SECTIONS[@]}"; do
    if [[ -v PATCH_VALUES[$key] ]] && [[ "${PATCH_VALUES[$key]}" == "1" ]]; then
      return 0
    fi
  done
  return 1
}

should_run_aurora_system() {
  if section_enabled AURORA_SYSTEM; then
    return 0
  fi
  any_aurora_system_section_enabled
}

patch_run() {
  local key=$1
  shift
  if patch_enabled "$key"; then
    echo "[patch-toggles] ON  $key -> $*"
    "$@"
  else
    echo "[patch-toggles] OFF $key (skip)"
  fi
}

section_run() {
  local key=$1
  shift
  if section_enabled "$key"; then
    echo "[patch-toggles] ON  $key"
    "$@"
  else
    echo "[patch-toggles] OFF $key (skip)"
  fi
}
