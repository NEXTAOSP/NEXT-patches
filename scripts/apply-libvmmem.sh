#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
rsync -a --delete "$ROOT/vendor/auroraos/qcom/libvmmem/" "$SOURCE_DIR/vendor/qcom/opensource/libvmmem/"
# neutralize stubs if present
STUB_BP="$SOURCE_DIR/hardware/qcom-caf/sm8650/libstubs/Android.bp"
if [[ -f "$STUB_BP" ]] && grep -q 'name: "libvmmem"' "$STUB_BP" 2>/dev/null; then
  cat > "$STUB_BP" <<'BP'
package { default_applicable_licenses: ["Android-Apache-2.0"] }
// AuroraOS: empty stubs removed — real libvmmem lives in vendor/qcom/opensource/libvmmem
BP
fi
echo "[libvmmem] applied to $SOURCE_DIR/vendor/qcom/opensource/libvmmem"
