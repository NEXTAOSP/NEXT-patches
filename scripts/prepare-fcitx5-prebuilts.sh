#!/usr/bin/env bash
# Extract JNI libs from fcitx5 APKs into lib/arm64/ for system/app loading.
# Presigned APK stays untouched; Android loads .so from sibling lib/arm64/.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FCITX5="$ROOT/devices/nubia/cerro/prebuilts/apps/Fcitx5"

extract_apk_jni() {
  local apk=$1
  local out_dir=$2
  [[ -f "$apk" ]] || return 0
  rm -rf "$out_dir"
  mkdir -p "$out_dir"
  python3 - "$apk" "$out_dir" <<'PY'
import sys, zipfile
from pathlib import Path
apk, out = Path(sys.argv[1]), Path(sys.argv[2])
count = 0
with zipfile.ZipFile(apk) as z:
    for info in z.infolist():
        if not info.filename.startswith("lib/arm64-v8a/") or not info.filename.endswith(".so"):
            continue
        name = info.filename.rsplit("/", 1)[-1]
        (out / name).write_bytes(z.read(info.filename))
        count += 1
print(f"[prepare-fcitx5] {apk.name}: {count} libs -> {out}")
if count == 0:
    raise SystemExit(f"no arm64 JNI in {apk}")
PY
}

[[ -f "$FCITX5/fcitx5.apk" ]] || {
  echo "[prepare-fcitx5] missing $FCITX5/fcitx5.apk; run fetch-prebuilt-apks-fcitx5.sh" >&2
  exit 1
}

extract_apk_jni "$FCITX5/fcitx5.apk" "$FCITX5/lib/arm64"
extract_apk_jni "$FCITX5/plugin-rime.apk" "$FCITX5/plugin-rime-lib/arm64"
# clipboard filter has no JNI

bash "$ROOT/scripts/generate-fcitx5-jni-android.mk.sh"
