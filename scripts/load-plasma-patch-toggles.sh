#!/usr/bin/env bash
# 从 docs/plasma-patch-toggles.md 读取 KEY=0|1 开关。
# 顶层开关缺省 = 1；PLASMA_SYSTEM 子项缺省时继承 PLASMA_SYSTEM（默认 1）。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOGGLES_FILE="${PLASMA_PATCH_TOGGLES:-$ROOT/docs/plasma-patch-toggles.md}"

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

# PLASMA_SYSTEM 子项（未单独列出时继承 PLASMA_SYSTEM）
PLASMA_SYSTEM_SECTIONS=(
  PLASMA_BOOTANIMATION
  PLASMA_FONTS
  PLASMA_NETWORK_STACK_OVERLAY
  PLASMA_LAUNCHER_MISC
  PLASMA_INFINITY_ANIMATIONS
  PLASMA_INFINITY_QQ_COMPAT
  PLASMA_ROM_HIDE
  PLASMA_SETTINGS_LIB_DATA_USAGE
  PLASMA_PERSONALIZATIONS
  PLASMA_SINGULARITY_REBRAND
  PLASMA_TOUCH_ROTATION
  PLASMA_PRODUCT_PROPS
  PLASMA_OXYGEN_SOUNDS
  PLASMA_DEFAULT_APPS_RECEIVER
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
  if [[ -v PATCH_VALUES[PLASMA_SYSTEM] ]]; then
    [[ "${PATCH_VALUES[PLASMA_SYSTEM]}" == "1" ]]
  else
    return 0
  fi
}

any_plasma_system_section_enabled() {
  local key
  for key in "${PLASMA_SYSTEM_SECTIONS[@]}"; do
    if [[ -v PATCH_VALUES[$key] ]] && [[ "${PATCH_VALUES[$key]}" == "1" ]]; then
      return 0
    fi
  done
  return 1
}

should_run_plasma_system() {
  if section_enabled PLASMA_SYSTEM; then
    return 0
  fi
  any_plasma_system_section_enabled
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
