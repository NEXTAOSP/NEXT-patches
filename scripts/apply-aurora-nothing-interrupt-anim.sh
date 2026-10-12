#!/usr/bin/env bash
# Apply Nothing OS–style interruptible animations onto an *independent* Launcher copy.
# Never touches packages/apps/Launcher3 (Alphadroid / stock Plasma launcher stay intact).
#
# Call only when AURORA_NOTHING_INTERRUPT_ANIM=1. When off, apply-cerro removes the
# synced tree and product inherit so Alphadroid builds are unaffected.
#
# SYNC_ONLY=1 — rsync AuroraNothingLauncher for `mka aurora_nothing_Launcher3QuickStep`
# without wiring product inherit / filter-out (safe alongside Alphadroid full builds).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
SYNC_ONLY="${SYNC_ONLY:-0}"
VENDOR="$ROOT/vendor/auroraos/nothing-interrupt"
SRC_TREE="$VENDOR/AuroraNothingLauncher"
DST="$SOURCE_DIR/packages/apps/AuroraNothingLauncher"
MARKER="AuroraOS: Nothing interruptible animations"
PRODUCT_MK_REL="vendor/auroraos/product/nothing_interrupt_anim.mk"

echo "[nothing-interrupt] SOURCE_DIR=$SOURCE_DIR SYNC_ONLY=$SYNC_ONLY"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[nothing-interrupt] 错误: 源码未就绪: $SOURCE_DIR" >&2
  exit 1
fi

if [[ ! -d "$SRC_TREE/src" ]]; then
  echo "[nothing-interrupt] 错误: 缺少真相源 $SRC_TREE" >&2
  exit 1
fi

python3 "$VENDOR/patches/patch_folder_interruptible.py" "$SRC_TREE"
python3 "$VENDOR/patches/patch_launcher3_aconfig_visibility.py" "$SOURCE_DIR"

mkdir -p "$DST"
rsync -a --delete \
  --exclude '.git' \
  --exclude 'tests' \
  --exclude 'tests_*' \
  --exclude 'out' \
  "$SRC_TREE/" "$DST/"

if [[ "$SYNC_ONLY" != "1" ]]; then
  # Product fragment (only when toggle fully on — replaces stock QuickStep in image).
  PRODUCT_MK="$SOURCE_DIR/$PRODUCT_MK_REL"
  mkdir -p "$(dirname "$PRODUCT_MK")"
  cat >"$PRODUCT_MK" <<'EOF'
# AuroraOS: Nothing interruptible animations — alternate launcher module
# Built from packages/apps/AuroraNothingLauncher (does not modify Launcher3 sources).
PRODUCT_PACKAGES += aurora_nothing_Launcher3QuickStep
PRODUCT_PACKAGES := $(filter-out \
    Launcher3QuickStep Launcher3QuickStepGo Launcher3 Launcher3Go \
    ,$(PRODUCT_PACKAGES))
EOF
  install -D "$PRODUCT_MK" "$VENDOR/product/nothing_interrupt_anim.mk"

  wire_inherit() {
    local mk="$1"
    [[ -f "$mk" ]] || return 0
    if grep -q 'nothing_interrupt_anim.mk' "$mk"; then
      echo "[nothing-interrupt] product already inherits in $(basename "$mk")"
      return 0
    fi
    printf '\n# %s\n$(call inherit-product-if-exists, %s)\n' \
      "$MARKER" "$PRODUCT_MK_REL" >>"$mk"
    echo "[nothing-interrupt] wired inherit into $mk"
  }

  for mk in \
    "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk" \
    "$ROOT/devices/nubia/cerro/voltage_cerro.mk"
  do
    wire_inherit "$mk"
  done
else
  echo "[nothing-interrupt] SYNC_ONLY: skipped product inherit / filter-out"
fi

# Sanity: stock Launcher3 untouched.
if [[ ! -d "$SOURCE_DIR/packages/apps/Launcher3" ]]; then
  echo "[nothing-interrupt] 错误: Launcher3 失踪 — 中止以免影响 Alphadroid" >&2
  exit 1
fi
if grep -q 'NothingInterruptibleFolderController' \
  "$SOURCE_DIR/packages/apps/Launcher3/src/com/android/launcher3/folder/"*.java 2>/dev/null; then
  echo "[nothing-interrupt] 错误: 打断动画泄漏进了 Launcher3" >&2
  exit 1
fi

echo "[nothing-interrupt] done ($MARKER)"
echo "[nothing-interrupt] build: mka aurora_nothing_Launcher3QuickStep"

# Soong visibility: modules were cloned from Launcher3 paths; retarget to this package.
find "$DST" -name Android.bp -print0 | xargs -0 sed -i \
  's|//packages/apps/Launcher3:__subpackages__|//packages/apps/AuroraNothingLauncher:__subpackages__|g'

# Protolog genrule cmd strings sometimes keep stock :launcher-quickstep_* labels.
find "$DST" -name Android.bp -print0 | xargs -0 sed -i \
  -e 's|$(location :launcher-quickstep_protolog-groups)|$(location :aurora_nothing_launcher-quickstep_protolog-groups)|g' \
  -e 's|$(locations :launcher-quickstep-unprocessed-protolog-src)|$(locations :aurora_nothing_launcher-quickstep-unprocessed-protolog-src)|g' \
  -e 's|:launcher-quickstep-processed-protolog-src|:aurora_nothing_launcher-quickstep-processed-protolog-src|g' \
  -e 's|:launcher-quickstep-unprocessed-protolog-src|:aurora_nothing_launcher-quickstep-unprocessed-protolog-src|g' \
  -e 's|:launcher-quickstep_protolog-groups|:aurora_nothing_launcher-quickstep_protolog-groups|g' \
  -e 's|:gen-launcher\.quickstep\.protolog\.pb|:aurora_nothing_gen-launcher.quickstep.protolog.pb|g'

