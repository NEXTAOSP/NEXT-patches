#!/usr/bin/env bash
# Incremental SystemUI (+ optional PowerLayers) for hot-push verify before full ROM build.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh" 2>/dev/null || true
# shellcheck source=unlimit-build-env.sh
source "$ROOT/scripts/unlimit-build-env.sh" 2>/dev/null || true

SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
JOBS="${JOBS:-6}"
LUNCH_TARGET="${LUNCH_TARGET:-voltage_cerro-cp2a-user}"
WITH_POWER_LAYERS="${WITH_POWER_LAYERS:-1}"

if [[ "${SKIP_APPLY:-0}" != "1" ]]; then
  bash "$ROOT/scripts/apply-aurora-rising-powermenu.sh"
  # Rising copies Java sources; force SystemUI relink after apply.
  rm -rf "$SOURCE_DIR/out/target/product/cerro/system_ext/priv-app/SystemUI" \
    "$SOURCE_DIR/out/soong/.intermediates/frameworks/base/packages/SystemUI" 2>/dev/null || true
fi

cd "$SOURCE_DIR"
set +e
# shellcheck disable=SC1091
source build/envsetup.sh
set -e
export LINEAGE_BUILD=cerro
lunch "$LUNCH_TARGET"

TARGETS=(SystemUI)
if [[ "$WITH_POWER_LAYERS" == "1" ]]; then
  TARGETS+=(PowerLayers)
fi

echo "[build-systemui-only] mka ${TARGETS[*]} -j${JOBS}"
aurora_build mka "${TARGETS[@]}" -j"$JOBS"

APK="$SOURCE_DIR/out/target/product/cerro/system_ext/priv-app/SystemUI/SystemUI.apk"
[[ -f "$APK" ]] || { echo "[build-systemui-only] missing $APK" >&2; exit 1; }
echo "[build-systemui-only] OK $APK ($(wc -c <"$APK") bytes)"
echo "[build-systemui-only] next: bash scripts/hotpush-systemui-verify.sh"
