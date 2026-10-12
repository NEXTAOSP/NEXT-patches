#!/usr/bin/env bash
# RisingOS-style power menu: Compose UI, QS tiles, baked skins, PowerLayers RRO.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
PLASMA="$ROOT/vendor/auroraos"
VENDOR_PM="$PLASMA/systemui/rising-powermenu"
SYSUI="$SOURCE_DIR/frameworks/base/packages/SystemUI"
DEVICE_SRC="$ROOT/devices/nubia/cerro"
DEVICE_DST="$SOURCE_DIR/device/nubia/cerro"
OVERLAY_SRC="$PLASMA/overlays/rising-powermenu/PowerLayers"
MARKER="// AuroraOS: rising powermenu"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[rising-powermenu] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

GLOBAL_SRC="$VENDOR_PM/globalactions"
GLOBAL_DST="$SYSUI/src/com/android/systemui/globalactions"
if [[ ! -d "$GLOBAL_SRC" ]]; then
  echo "[rising-powermenu] 错误: 缺少 vendor globalactions: $GLOBAL_SRC"
  exit 1
fi

for f in GlobalActionsLayoutLite.java GlobalActionsPowerDialog.java \
         PlasmaPowerMenuQsBridge.java QsTilePowerAction.java; do
  if [[ -f "$GLOBAL_SRC/$f" ]]; then
    cp -a "$GLOBAL_SRC/$f" "$GLOBAL_DST/$f"
    echo "[rising-powermenu] -> $GLOBAL_DST/$f"
  fi
done

COMPOSE_DST="$SYSUI/src/com/android/systemui/globalactions/compose"
mkdir -p "$COMPOSE_DST"
for kt in GlobalActionsComposeDialog.kt PlasmaPowerMenuComposeExtensions.kt PlasmaPowerMenuStyles.kt; do
  if [[ -f "$VENDOR_PM/compose/$kt" ]]; then
    cp -a "$VENDOR_PM/compose/$kt" "$COMPOSE_DST/$kt"
    echo "[rising-powermenu] -> $COMPOSE_DST/$kt"
  fi
done

DIALOG_LITE="$GLOBAL_DST/GlobalActionsDialogLite.java"
for patch in patch_global_actions_compose_dialoglite.py patch_aurora_powermenu_qs_bridge.py; do
  PATCH_PY="$VENDOR_PM/patches/$patch"
  if [[ -f "$PATCH_PY" && -f "$DIALOG_LITE" ]]; then
    python3 "$PATCH_PY" "$DIALOG_LITE"
  fi
done

RES_SRC="$VENDOR_PM/res"
RES_DST="$SYSUI/res"
if [[ -d "$RES_SRC" ]]; then
  if [[ -d "$RES_SRC/values" ]]; then
    mkdir -p "$RES_DST/values"
    for xml in "$RES_SRC/values"/*.xml; do
      [[ -f "$xml" ]] || continue
      cp -a "$xml" "$RES_DST/values/"
      echo "[rising-powermenu] -> $RES_DST/values/$(basename "$xml")"
    done
  fi
  for sub in drawable drawable-night; do
    if [[ -d "$RES_SRC/$sub" ]]; then
      mkdir -p "$RES_DST/$sub"
      for xml in "$RES_SRC/$sub"/*.xml; do
        [[ -f "$xml" ]] || continue
        cp -a "$xml" "$RES_DST/$sub/"
        echo "[rising-powermenu] -> $RES_DST/$sub/$(basename "$xml")"
      done
    fi
  done
fi

if [[ -d "$OVERLAY_SRC" ]]; then
  mkdir -p "$DEVICE_DST/overlay"
  rm -rf "$DEVICE_DST/overlay/PowerLayers"
  cp -a "$OVERLAY_SRC" "$DEVICE_DST/overlay/PowerLayers"
  echo "[rising-powermenu] -> $DEVICE_DST/overlay/PowerLayers/"
  if [[ -d "$DEVICE_SRC" ]]; then
    mkdir -p "$DEVICE_SRC/overlay"
    rm -rf "$DEVICE_SRC/overlay/PowerLayers"
    cp -a "$OVERLAY_SRC" "$DEVICE_SRC/overlay/PowerLayers"
    echo "[rising-powermenu] truth -> $DEVICE_SRC/overlay/PowerLayers/"
  fi
fi

if [[ -f "$DEVICE_SRC/voltage_cerro.mk" ]]; then
  mkdir -p "$DEVICE_DST"
  cp -a "$DEVICE_SRC/voltage_cerro.mk" "$DEVICE_DST/voltage_cerro.mk"
  echo "[rising-powermenu] synced voltage_cerro.mk"
fi

echo "[rising-powermenu] done ($MARKER)"
