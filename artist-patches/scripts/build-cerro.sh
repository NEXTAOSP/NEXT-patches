#!/usr/bin/env bash
set -eo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/proxy-env.sh"

cd "$ROOT"
"$ROOT/scripts/install-cerro-product.sh"

source build/envsetup.sh
breakfast cerro userdebug

export USE_CCACHE=1
export CCACHE_EXEC=/usr/bin/ccache
ccache -M 50G 2>/dev/null || true

m uwu -j"$(nproc)"
