#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source_dir="${1:-${SOURCE_DIR:-$root/source}}"
display="$root/devices/nubia/cerro/display"
device="$source_dir/device/nubia/cerro"
panel=qdcm_calib_data_BF068_RM692H0_Full_Screen_PLUS_DSC_FHD_6P8Inch.json
anchor='# Inherit from nubia sm8650-common
$(call inherit-product, device/nubia/sm8650-common/common.mk)'
include='include device/nubia/cerro/display/qdcm-shadow.mk'

if [[ ! -f "$device/device.mk" ||
      ! -f "$source_dir/vendor/nubia/sm8650-common/proprietary/vendor/etc/display/$panel" ]]; then
    echo "[cerro-qdcm] Missing cerro device.mk or upstream PLUS panel calibration" >&2
    exit 1
fi

python3 - "$device" "$display" "$panel" "$anchor" "$include" <<'PY'
from pathlib import Path
from shutil import copyfile
import sys

device, assets = map(Path, sys.argv[1:3])
panel = sys.argv[3]
device_mk = device / "device.mk"
anchor, include = (line.encode() + b"\n" for line in sys.argv[4:])
content = device_mk.read_bytes()
if content.count(anchor) != 1 or (
    include in content and (
        content.count(include) != 1 or include + b"\n" + anchor not in content
    )
):
    sys.exit(f"[cerro-qdcm] Unexpected inheritance or QDCM include in {device_mk}")
display = device / "display"
display.mkdir(exist_ok=True)
for name in ("qdcm-shadow.mk", panel):
    target = display / name
    source = assets / name
    if not target.is_file() or target.read_bytes() != source.read_bytes():
        copyfile(source, target)

if include not in content:
    device_mk.write_bytes(content.replace(anchor, include + b"\n" + anchor, 1))
PY
