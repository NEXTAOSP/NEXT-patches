#!/usr/bin/env bash
# Install the voltage_waffle product definition into the VoltageOS source tree.
#
# The crDroid device tree is repo-managed, so the Voltage product makefile is
# kept in devices/oneplus/waffle/ (source of truth) and copied after every sync.
#
# Usage: bash scripts/apply-voltage-waffle.sh [--check]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="${SOURCE_DIR:-$ROOT/source-voltageos}"
DEV="$SRC/device/oneplus/waffle"
TRUTH="$ROOT/devices/oneplus/waffle"
CHECK=0
[ "${1:-}" = "--check" ] && CHECK=1

[ -d "$DEV" ] || { echo "缺少设备树目录：$DEV（先 repo sync device/oneplus/waffle）" >&2; exit 1; }
[ -f "$TRUTH/voltage_waffle.mk" ] || { echo "缺少产品定义：$TRUTH/voltage_waffle.mk" >&2; exit 1; }

ACCESSORIES_SRC="$ROOT/patches/nextaosp/waffle/accessories"
ACCESSORIES_DST="$SRC/hardware/voltage/interfaces/accessories"
SEPOLICY_DIR="$SRC/device/voltage/sepolicy"
SEPOLICY_PATCH="$ROOT/patches/nextaosp/waffle/0001-device-voltage-sepolicy-idle-timer.patch"
FWB_DIR="$SRC/frameworks/base"
FWB_REFRESH_PATCH="$ROOT/patches/nextaosp/waffle/0002-frameworks-base-request-max-refresh-rate.patch"

if [ "$CHECK" = 1 ]; then
  cmp -s "$TRUTH/voltage_waffle.mk" "$DEV/voltage_waffle.mk" || { echo "voltage_waffle.mk 未同步"; exit 1; }
  grep -q 'voltage_waffle.mk' "$DEV/AndroidProducts.mk" || { echo "AndroidProducts.mk 未登记 voltage_waffle.mk"; exit 1; }
  [ -f "$ACCESSORIES_DST/aidl/Android.bp" ] || { echo "accessories AIDL 未安装"; exit 1; }
  grep -q 'surfaceflinger_idle_timer_prop' "$SEPOLICY_DIR/common/private/property.te" \
    || { echo "sepolicy surfaceflinger_idle_timer_prop 未定义"; exit 1; }
  grep -q 'hal_attribute_lineage(lineage_accessories)' "$SEPOLICY_DIR/common/public/attributes" \
    || { echo "sepolicy lineage_accessories 属性未定义"; exit 1; }
  [ -f "$SEPOLICY_DIR/common/dynamic/hal_lineage_accessories.te" ] \
    || { echo "缺少 dynamic/hal_lineage_accessories.te"; exit 1; }
  [ -f "$SEPOLICY_DIR/common/vendor/hal_lineage_accessories_default.te" ] \
    || { echo "缺少 vendor/hal_lineage_accessories_default.te"; exit 1; }
  grep -q 'requestMaxRefreshRate(int displayId, float maxRefreshRate)' \
    "$FWB_DIR/core/java/android/hardware/display/DisplayManager.java" \
    || { echo "frameworks/base 缺少 requestMaxRefreshRate API"; exit 1; }
  echo "voltage_waffle 产品定义、accessories AIDL、sepolicy 与显示 API 已就绪"
  exit 0
fi

# hardware/oplus 的 LTPO app 需要 sys.surface_flinger.idle_timer_disabled；
# crDroid 在 device/crdroid/sepolicy 定义，VoltageOS 的 device/voltage/sepolicy 没有。
if [ -d "$SEPOLICY_DIR" ] \
   && ! grep -q 'surfaceflinger_idle_timer_prop' "$SEPOLICY_DIR/common/private/property.te"; then
  git -C "$SEPOLICY_DIR" apply "$SEPOLICY_PATCH" \
    || { echo "无法应用 sepolicy idle-timer 补丁：$SEPOLICY_PATCH" >&2; exit 1; }
  echo "已添加 surfaceflinger_idle_timer_prop sepolicy 定义"
fi

# hardware/oplus/packages/Memc（OplusMemc）需要 crDroid/Lineage 的
# DisplayManager.requestMaxRefreshRate；VoltageOS 17 只有 requestDisplayModes。
if [ -d "$FWB_DIR" ] \
   && ! grep -q 'requestMaxRefreshRate(int displayId, float maxRefreshRate)' \
        "$FWB_DIR/core/java/android/hardware/display/DisplayManager.java"; then
  git -C "$FWB_DIR" apply "$FWB_REFRESH_PATCH" \
    || { echo "无法应用 frameworks/base requestMaxRefreshRate 补丁：$FWB_REFRESH_PATCH" >&2; exit 1; }
  echo "已添加 DisplayManager.requestMaxRefreshRate 及其 DisplayManagerService 管线"
fi

# crDroid 的 hardware/oplus 引用了 vendor.lineage.accessories HAL 类型，
# 但 VoltageOS 的 device/voltage/sepolicy 尚未定义；按 LineageOS 24.0 /
# crDroid 17.0 的同一套规则幂等补齐（类型、service contexts、HAL 域）。
ensure-line() {
  local file="$1"
  local pattern="$2"
  local line="$3"
  if ! grep -qF -- "$pattern" "$file"; then
    printf '\n%s\n' "$line" >> "$file"
    echo "已追加 sepolicy: $(basename "$file"): $line"
  fi
}

if [ -d "$SEPOLICY_DIR" ]; then
  ensure-line "$SEPOLICY_DIR/common/public/attributes" \
    "hal_attribute_lineage(lineage_accessories)" \
    "hal_attribute_lineage(lineage_accessories)"
  ensure-line "$SEPOLICY_DIR/common/dynamic/service.te" \
    "type hal_lineage_accessories_service" \
    "type hal_lineage_accessories_service, hal_service_type, service_manager_type;"
  ensure-line "$SEPOLICY_DIR/common/dynamic/service_contexts" \
    "vendor.lineage.accessories.IAccessories/default" \
    "vendor.lineage.accessories.IAccessories/default                u:object_r:hal_lineage_accessories_service:s0"
  ensure-line "$SEPOLICY_DIR/common/private/service.te" \
    "type lineage_accessories_service" \
    "type lineage_accessories_service, system_api_service, system_server_service, service_manager_type;"
  ensure-line "$SEPOLICY_DIR/common/private/service_contexts" \
    "lineageaccessories" \
    "lineageaccessories                        u:object_r:lineage_accessories_service:s0"
  ensure-line "$SEPOLICY_DIR/common/private/system_server.te" \
    "hal_client_domain(system_server, hal_lineage_accessories)" \
    "hal_client_domain(system_server, hal_lineage_accessories)"

  if [ ! -f "$SEPOLICY_DIR/common/dynamic/hal_lineage_accessories.te" ]; then
    cat > "$SEPOLICY_DIR/common/dynamic/hal_lineage_accessories.te" <<'EOF'
# HwBinder IPC from client to server
binder_call(hal_lineage_accessories_client, hal_lineage_accessories_server)
binder_call(hal_lineage_accessories_server, hal_lineage_accessories_client)

hal_attribute_service(hal_lineage_accessories, hal_lineage_accessories_service)
EOF
    echo "已创建 sepolicy: common/dynamic/hal_lineage_accessories.te"
  fi

  if [ ! -f "$SEPOLICY_DIR/common/vendor/hal_lineage_accessories_default.te" ]; then
    cat > "$SEPOLICY_DIR/common/vendor/hal_lineage_accessories_default.te" <<'EOF'
type hal_lineage_accessories_default, domain;
hal_server_domain(hal_lineage_accessories_default, hal_lineage_accessories)

type hal_lineage_accessories_default_exec, exec_type, vendor_file_type, file_type;
init_daemon_domain(hal_lineage_accessories_default)

binder_call(hal_lineage_accessories_default, servicemanager)
EOF
    echo "已创建 sepolicy: common/vendor/hal_lineage_accessories_default.te"
  fi
fi

# crDroid 17.0 hardware/oplus 的 accessories 服务依赖
# vendor.lineage.accessories；VoltageOS 17 的 interfaces 仓尚未包含它，
# 这里补入同 baseline（LineageOS 24.0）的上游 AIDL 快照。
if [ ! -f "$ACCESSORIES_DST/aidl/Android.bp" ]; then
  [ -d "$SRC/hardware/voltage/interfaces" ] || { echo "缺少 hardware/voltage/interfaces" >&2; exit 1; }
  cp -a "$ACCESSORIES_SRC" "$ACCESSORIES_DST"
  echo "已补入 accessories AIDL -> $ACCESSORIES_DST"
fi

cp -a "$TRUTH/voltage_waffle.mk" "$DEV/voltage_waffle.mk"

AP="$DEV/AndroidProducts.mk"
if ! grep -q 'voltage_waffle.mk' "$AP"; then
  python3 - "$AP" <<'PY'
import sys
from pathlib import Path

p = Path(sys.argv[1])
text = p.read_text()
if "PRODUCT_MAKEFILES" in text:
    if "$(LOCAL_DIR)/voltage_waffle.mk" not in text:
        lines = text.splitlines()
        # Deterministic: rebuild the PRODUCT_MAKEFILES block.
        start = next(i for i, l in enumerate(lines) if "PRODUCT_MAKEFILES" in l)
        end = start + 1
        while end < len(lines) and lines[end - 1].rstrip().endswith("\\"):
            end += 1
        entries = []
        for l in lines[start:end]:
            s = l.strip()
            if "$(LOCAL_DIR)/" in s:
                entries.append(s.rstrip("\\").strip())
        if "$(LOCAL_DIR)/voltage_waffle.mk" not in entries:
            entries.append("$(LOCAL_DIR)/voltage_waffle.mk")
        block = ["PRODUCT_MAKEFILES := \\"]
        for i, e in enumerate(entries):
            block.append("    " + e + (" \\" if i < len(entries) - 1 else ""))
        lines[start:end] = block
        p.write_text("\n".join(lines).rstrip() + "\n")
else:
    p.write_text(
        "#\n# SPDX-FileCopyrightText: The LineageOS Project\n"
        "# SPDX-License-Identifier: Apache-2.0\n#\n\n"
        "PRODUCT_MAKEFILES := \\\n"
        "    $(LOCAL_DIR)/lineage_waffle.mk \\\n"
        "    $(LOCAL_DIR)/voltage_waffle.mk\n"
    )
PY
  echo "已登记 voltage_waffle.mk 到 $AP"
fi

grep -q 'voltage_waffle.mk' "$AP" || { echo "AndroidProducts.mk 登记失败" >&2; exit 1; }

# Kernel env-hide: suppress -g<hash> / -dirty / + in uname -r (Chunqiu NativeCheck)
# and hide getpriority(PRIO_USER, uid) cross-app probing.
KERNEL_DIR="$SRC/kernel/oneplus/sm8650"
KERNEL_DEFCONFIG="$KERNEL_DIR/arch/arm64/configs/vendor/oplus/pineapple_GKI.config"
KERNEL_GETPRIO_PATCH="$ROOT/patches/nextaosp/kernel/0001-kernel-hide-getpriority-prio-user-uid-probe.patch"
if [ -f "$KERNEL_DEFCONFIG" ] && ! grep -q '# CONFIG_LOCALVERSION_AUTO is not set' "$KERNEL_DEFCONFIG"; then
  printf '\n# NEXTAOSP env-hide: suppress -g<hash> / -dirty in uname -r (Chunqiu NativeCheck)\n# CONFIG_LOCALVERSION_AUTO is not set\nCONFIG_LOCALVERSION=""\n' >> "$KERNEL_DEFCONFIG"
  echo "已更新内核配置：禁用 CONFIG_LOCALVERSION_AUTO"
fi
if [ -f "$DEV/BoardConfig.mk" ] && ! grep -q 'TARGET_KERNEL_ADDITIONAL_FLAGS += LOCALVERSION=' "$DEV/BoardConfig.mk"; then
  sed -i '/TARGET_KERNEL_ADDITIONAL_FLAGS += CONFIG_WAFFLE_DTB=y/a TARGET_KERNEL_ADDITIONAL_FLAGS += LOCALVERSION=' "$DEV/BoardConfig.mk"
  echo "已添加 TARGET_KERNEL_ADDITIONAL_FLAGS += LOCALVERSION= 到 BoardConfig.mk"
fi
if [ -d "$KERNEL_DIR" ] && [ -f "$KERNEL_GETPRIO_PATCH" ] \
   && ! grep -q 'NEXTAOSP: block cross-app UID probing' "$KERNEL_DIR/kernel/sys.c" \
   && git -C "$KERNEL_DIR" apply --check "$KERNEL_GETPRIO_PATCH" 2>/dev/null; then
  git -C "$KERNEL_DIR" apply "$KERNEL_GETPRIO_PATCH"
  echo "已应用内核 getpriority UID 探测隐藏补丁"
fi

# Settings AppDataUsage: prefer AuroraProxy firewall when present, fallback to Datura.
SETTINGS_DIR="$SRC/packages/apps/Settings"
SETTINGS_FW_PATCH="$ROOT/patches/nextaosp/proxy-firewall/0001-settings-app-data-usage-open-aurora-proxy-firewall.patch"
if [ -d "$SETTINGS_DIR" ] && [ -f "$SETTINGS_FW_PATCH" ] \
   && ! grep -q 'AURORA_PROXY_ACTION_FIREWALL' "$SETTINGS_DIR/src/com/android/settings/datausage/AppDataUsage.java" \
   && git -C "$SETTINGS_DIR" apply --check "$SETTINGS_FW_PATCH" 2>/dev/null; then
  git -C "$SETTINGS_DIR" apply "$SETTINGS_FW_PATCH"
  echo "已应用 Settings AppDataUsage 防火墙融合补丁"
fi

# Auto-sync Lineage/ROM trace hide extra header into bionic.
LEAK_SCANNER="$ROOT/scripts/scan-lineage-trace-leaks.py"
if [ -f "$LEAK_SCANNER" ] && [ -d "$SRC/bionic" ]; then
  if [ -d "$SRC/out/target/product/waffle" ]; then
    python3 "$LEAK_SCANNER" --product-out "$SRC/out/target/product/waffle" --bionic-dir "$SRC/bionic" --apply
  elif [ -f "$ROOT/patches/nextaosp/env-hide/custom_rom_hide_extra.h" ]; then
    cp -a "$ROOT/patches/nextaosp/env-hide/custom_rom_hide_extra.h" "$SRC/bionic/libc/bionic/custom_rom_hide_extra.h"
  fi
fi

echo "voltage_waffle 产品定义已安装，可 lunch voltage_waffle-user"
