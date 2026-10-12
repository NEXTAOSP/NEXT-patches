#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DST="$ROOT/device/nubia/cerro"

if [[ ! -d "$DST" ]]; then
    echo "error: $DST not found — run repo sync first"
    exit 1
fi

cp "$ROOT/artist/device/cerro/custom_cerro.mk" "$DST/"
cp "$ROOT/artist/device/cerro/AndroidProducts.mk" "$DST/"
echo "Installed AuroraAOSP product makefiles into $DST"
