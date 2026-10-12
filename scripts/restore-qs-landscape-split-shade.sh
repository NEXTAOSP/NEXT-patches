#!/usr/bin/env bash
# Re-apply or restore the landscape split-shade notification fix on cerro / Avium lockscreen.
#
# Quick restore (patch + verify only):
#   bash scripts/restore-qs-landscape-split-shade.sh
#
# Restore from last good baseline snapshot:
#   bash scripts/restore-qs-landscape-split-shade.sh --from-baseline
#
# Build + hot-push to device:
#   bash scripts/restore-qs-landscape-split-shade.sh --build --push
#   ADB_SERIAL=320243913409 bash scripts/restore-qs-landscape-split-shade.sh --push
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
SYSUI_SRC="$SOURCE_DIR/frameworks/base/packages/SystemUI"
PATCH_PY="$ROOT/vendor/auroraos/systemui/patches/qs_shade_visibility_fixes.py"
VERIFY_PY="$ROOT/vendor/auroraos/systemui/patches/verify_qs_shade_landscape_fix.py"
FROM_BASELINE=0
DO_BUILD=0
DO_PUSH=0
BASELINE=""

usage() {
  cat >&2 <<EOF
Usage: $0 [--from-baseline [dir]] [--build] [--push]

  (default)     run qs_shade_visibility_fixes.py + verify
  --from-baseline [path]
                copy tree from LATEST-QS-LANDSCAPE-SPLIT-SHADE (or given baseline)
  --build       m SystemUI SystemUIResCerro (needs lunch artist_cerro-bp4a-userdebug)
  --push        adb push APKs and killall com.android.systemui (implies --build)
EOF
  exit 1
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --from-baseline)
      FROM_BASELINE=1
      shift
      if [[ $# -gt 0 && "$1" != --* ]]; then
        BASELINE=$1
        shift
      fi
      ;;
    --build) DO_BUILD=1; shift ;;
    --push) DO_BUILD=1; DO_PUSH=1; shift ;;
    -h|--help) usage ;;
    *) echo "unknown arg: $1" >&2; usage ;;
  esac
done

if [[ "$FROM_BASELINE" -eq 1 ]]; then
  if [[ -z "$BASELINE" ]]; then
    BASELINE=$(readlink -f "$ROOT/backups/baselines/LATEST-QS-LANDSCAPE-SPLIT-SHADE" 2>/dev/null || true)
  fi
  if [[ -z "$BASELINE" || ! -d "$BASELINE/tree" ]]; then
    echo "[restore-qs-landscape] baseline not found; run backup-qs-landscape-split-shade.sh first" >&2
    ls -1dt "$ROOT/backups/baselines"/qs-landscape-split-shade-* 2>/dev/null | head -5 >&2 || true
    exit 1
  fi
  echo "[restore-qs-landscape] restore tree <- $BASELINE"
  while IFS= read -r rel; do
    [[ -z "$rel" ]] && continue
    src="$BASELINE/tree/$rel"
    [[ -e "$src" ]] || continue
    if [[ "$rel" == source/* ]]; then
      dst="$SOURCE_DIR/${rel#source/}"
    else
      dst="$ROOT/$rel"
    fi
    mkdir -p "$(dirname "$dst")"
    cp -a "$src" "$dst"
    echo "[restore-qs-landscape]   -> $rel"
  done < "$BASELINE/paths.txt"
else
  echo "[restore-qs-landscape] apply patches"
  python3 "$PATCH_PY" "$SYSUI_SRC"
fi

python3 "$VERIFY_PY" "$SYSUI_SRC" "$ROOT"

if [[ "$DO_BUILD" -eq 1 ]]; then
  echo "[restore-qs-landscape] build SystemUI + SystemUIResCerro"
  (
    cd "$SOURCE_DIR"
    # shellcheck disable=SC1091
    source build/envsetup.sh >/dev/null 2>&1
    export LINEAGE_BUILD=cerro
    lunch artist_cerro-bp4a-userdebug >/dev/null 2>&1
    m SystemUI SystemUIResCerro -j"$(nproc)"
  )
fi

if [[ "$DO_PUSH" -eq 1 ]]; then
  APK="$SOURCE_DIR/out/target/product/cerro/system_ext/priv-app/SystemUI/SystemUI.apk"
  OVERLAY="$SOURCE_DIR/out/target/product/cerro/odm/overlay/SystemUIResCerro.apk"
  [[ -f "$APK" ]] || { echo "[restore-qs-landscape] missing $APK (run --build)" >&2; exit 1; }
  ADB=(adb)
  if [[ -n "${ADB_SERIAL:-}" ]]; then
    ADB+=( -s "$ADB_SERIAL" )
  fi
  echo "[restore-qs-landscape] push -> ${ADB[*]}"
  "${ADB[@]}" root
  "${ADB[@]}" remount
  "${ADB[@]}" push "$APK" /system_ext/priv-app/SystemUI/SystemUI.apk
  if [[ -f "$OVERLAY" ]]; then
    "${ADB[@]}" push "$OVERLAY" /odm/overlay/SystemUIResCerro.apk
  fi
  "${ADB[@]}" shell killall com.android.systemui
  md5sum "$APK"
fi

echo "[restore-qs-landscape] done"
