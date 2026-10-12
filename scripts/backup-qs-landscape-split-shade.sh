#!/usr/bin/env bash
# Snapshot the known-good landscape split-shade notification fix (small, fast restore set).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
TS=$(date +%Y%m%d-%H%M%S)
BASELINE_NAME="qs-landscape-split-shade-${TS}"
DEST="$ROOT/backups/baselines/$BASELINE_NAME"
TREE="$DEST/tree"
SYSUI="source/frameworks/base/packages/SystemUI"

mkdir -p "$TREE"
PATHS_FILE="$DEST/paths.txt"
: > "$PATHS_FILE"

append_path() {
  local rel=$1
  if [[ -e "$ROOT/$rel" ]]; then
    echo "$rel" >> "$PATHS_FILE"
    mkdir -p "$(dirname "$TREE/$rel")"
    cp -a "$ROOT/$rel" "$TREE/$rel"
  elif [[ -e "$SOURCE_DIR/${rel#source/}" ]]; then
    echo "$rel" >> "$PATHS_FILE"
    mkdir -p "$(dirname "$TREE/$rel")"
    cp -a "$SOURCE_DIR/${rel#source/}" "$TREE/$rel"
  else
    echo "[backup-qs-landscape] skip missing $rel" >&2
  fi
}

for rel in \
  vendor/auroraos/systemui/patches/qs_shade_visibility_fixes.py \
  vendor/auroraos/systemui/patches/verify_qs_shade_landscape_fix.py \
  scripts/restore-qs-landscape-split-shade.sh \
  scripts/backup-qs-landscape-split-shade.sh \
  "$SYSUI/src/com/android/systemui/shade/NotificationsQSContainerController.kt" \
  "$SYSUI/src/com/android/systemui/shade/QuickSettingsControllerImpl.java" \
  "$SYSUI/src/com/android/systemui/shade/NotificationPanelViewController.java" \
  "$SYSUI/src/com/android/systemui/qs/composefragment/viewmodel/QSFragmentComposeViewModel.kt" \
  "$SYSUI/src/com/android/systemui/statusbar/notification/stack/ui/viewmodel/SharedNotificationContainerViewModel.kt" \
  "$SYSUI/res/values/bools.xml" \
  devices/nubia/cerro/overlay/SystemUIResCerro/res/values/bools.xml \
  docs/qs-panel-expansion-squish-animation.md \
  ; do
  append_path "$rel"
done

python3 "$ROOT/vendor/auroraos/systemui/patches/verify_qs_shade_landscape_fix.py" \
  "$SOURCE_DIR/frameworks/base/packages/SystemUI" "$ROOT" || {
  echo "[backup-qs-landscape] refuse to snapshot: invariants failed" >&2
  rm -rf "$DEST"
  exit 1
}

APK="$SOURCE_DIR/out/target/product/cerro/system_ext/priv-app/SystemUI/SystemUI.apk"
OVERLAY="$SOURCE_DIR/out/target/product/cerro/odm/overlay/SystemUIResCerro.apk"
if [[ -f "$APK" ]]; then
  mkdir -p "$DEST/apk"
  cp -a "$APK" "$DEST/apk/SystemUI.apk"
  md5sum "$APK" > "$DEST/apk/SystemUI.apk.md5"
fi
if [[ -f "$OVERLAY" ]]; then
  cp -a "$OVERLAY" "$DEST/apk/SystemUIResCerro.apk"
  md5sum "$OVERLAY" > "$DEST/apk/SystemUIResCerro.apk.md5"
fi

cat > "$DEST/MANIFEST.json" <<EOF
{
  "task": "$BASELINE_NAME",
  "timestamp": "$TS",
  "phase": "baseline",
  "description": "Landscape split-shade notification fix (Avium lockscreen + cerro)",
  "root": "$ROOT"
}
EOF

ln -sfn "$DEST" "$ROOT/backups/baselines/LATEST-QS-LANDSCAPE-SPLIT-SHADE"
echo "[backup-qs-landscape] saved -> $DEST"
echo "[backup-qs-landscape] restore: bash scripts/restore-qs-landscape-split-shade.sh"
