#!/usr/bin/env bash
# DEPRECATED: Settings hot-push bricks cerro (system_ext too small).
# Use: bash scripts/build-systemui-only.sh && bash scripts/hotpush-systemui-verify.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
echo "[hotpush-plasma] Settings/ReSukiSU bulk hot-push is disabled on cerro." >&2
echo "[hotpush-plasma] Workflow:" >&2
echo "  1. bash scripts/build-systemui-only.sh" >&2
echo "  2. bash scripts/hotpush-systemui-verify.sh   # gate before bacon" >&2
echo "  3. bash scripts/build-cerro.sh                # only after step 2 passes" >&2
echo "[hotpush-plasma] ReSukiSU-only: adb push vendor/.../ReSukiSU.apk manually if needed." >&2
exit 1
