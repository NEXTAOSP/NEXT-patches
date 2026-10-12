#!/usr/bin/env bash
# 删除 source/ 前：把 source 里仍有效的定制回写到 vendor/ / devices/（真相源）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
DEVICE="cerro"
DEVICE_SRC="$ROOT/devices/nubia/$DEVICE"
REPORT="$ROOT/backups/migration-20260712/EXTRACT-REPORT.txt"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[extract-drift] 错误: source 未就绪: $SOURCE_DIR" >&2
  exit 1
fi

mkdir -p "$(dirname "$REPORT")"
: > "$REPORT"
log() { echo "$1" | tee -a "$REPORT"; }

log "=== extract-source-drift $(date -Iseconds) ==="

# 1. device/nubia/cerro → devices/nubia/cerro
log ""
log "## devices/nubia/cerro"
for f in device.mk artist_cerro.mk AndroidProducts.mk BoardConfig.mk vendor.prop Android.bp; do
  src="$SOURCE_DIR/device/nubia/$DEVICE/$f"
  dst="$DEVICE_SRC/$f"
  if [[ -f "$src" ]]; then
    cp -a "$src" "$dst"
    log "  -> $dst"
  fi
done
for d in etc configs rootdir prebuilts overlay sepolicy init; do
  src="$SOURCE_DIR/device/nubia/$DEVICE/$d"
  dst="$DEVICE_SRC/$d"
  if [[ -d "$src" ]]; then
    rm -rf "$dst"
    cp -a "$src" "$dst"
    log "  -> $dst/"
  fi
done

# 2. NubiaParts mirror
mirror="$DEVICE_SRC/extras/NubiaParts-mirror"
src_np="$SOURCE_DIR/packages/apps/NubiaParts"
if [[ -d "$src_np" ]]; then
  rsync -a --delete --exclude='.git' "$src_np/" "$mirror/"
  log "  -> $mirror/"
fi

# 3. vendor/auroraos/systemui 镜像（仅 vendor 已有路径）
VENDOR_SYSUI="$ROOT/vendor/auroraos/systemui/frameworks/base/packages/SystemUI"
SYSUI_SRC="$SOURCE_DIR/frameworks/base/packages/SystemUI"
log ""
log "## vendor/auroraos/systemui"
if [[ -d "$VENDOR_SYSUI" && -d "$SYSUI_SRC" ]]; then
  count=0
  while IFS= read -r -d '' ven; do
    rel="${ven#$VENDOR_SYSUI/}"
    src="$SYSUI_SRC/$rel"
    if [[ -f "$src" ]] && ! diff -q "$ven" "$src" >/dev/null 2>&1; then
      cp -a "$src" "$ven"
      log "  drift fixed: $rel"
      count=$((count + 1))
    fi
  done < <(find "$VENDOR_SYSUI" -type f -print0)
  log "  SystemUI vendor 回写: $count 个文件"
fi
for rel in res/layout/qs_header_clock_chip.xml res/layout/combined_qs_header.xml \
  res/xml/combined_qs_header_scene.xml res/xml/qs_header.xml res/xml/qqs_header.xml; do
  src="$SYSUI_SRC/$rel"
  dst="$ROOT/vendor/auroraos/systemui/$rel"
  if [[ -f "$src" ]]; then
    mkdir -p "$(dirname "$dst")"
    cp -a "$src" "$dst"
    log "  -> vendor/auroraos/systemui/$rel"
  fi
done

# 4. Avium 锁屏通知胶囊 snippet
snippet="$ROOT/vendor/auroraos/avium/snippets/systemui/NotificationIconsSection.kt"
src_avium="$SYSUI_SRC/src/org/avium/systemui/lockscreen/sections/NotificationIconsSection.kt"
if [[ -f "$src_avium" ]]; then
  cp -a "$src_avium" "$snippet"
  log "  -> $snippet"
fi

# 5. Personalizations（若 source 有而 vendor 有对应路径）
log ""
log "## vendor/auroraos/personalizations"
PERS_VENDOR="$ROOT/vendor/auroraos/personalizations"
PERS_SRC="$SOURCE_DIR/packages/apps/Settings/Personalizations"
if [[ -d "$PERS_SRC" ]]; then
  rsync -a --exclude='.git' "$PERS_SRC/" "$PERS_VENDOR/"
  log "  -> $PERS_VENDOR/"
fi

log ""
log "完成。报告: $REPORT"
