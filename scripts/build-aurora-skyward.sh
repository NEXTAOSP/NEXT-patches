#!/usr/bin/env bash
# Build Skyward using an existing Android product and its normal image rules.
set -eo pipefail

if [[ $# -lt 3 ]]; then
  echo "Usage: $0 AOSP_SOURCE LUNCH_PRODUCT IMAGE_TARGET..." >&2
  exit 2
fi

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
tree="$(realpath "$1")"
product="$2"
shift 2
jobs="${AURORA_SKYWARD_JOBS:-4}"
[[ "$jobs" =~ ^[1-9][0-9]*$ ]] || exit 2

bash "$root/scripts/apply-aurora-skyward.sh" "$tree"
cd "$tree"
# envsetup returns non-zero when ccache is absent; that is only a warning.
set +e
source build/envsetup.sh
set -e
lunch "$product"
device="$(get_build_var TARGET_DEVICE)"
arch="$(get_build_var TARGET_ARCH)"
product_out="$(get_build_var PRODUCT_OUT)"
export AURORA_SKYWARD_OVERLAY="$product_out/obj/PACKAGING/aurora-skyward"
python3 "$root/scripts/build-skyward.py" --device "$device" --arch "$arch" \
  --out "$AURORA_SKYWARD_OVERLAY" --jobs "$jobs"
m -j"$jobs" "$@"
