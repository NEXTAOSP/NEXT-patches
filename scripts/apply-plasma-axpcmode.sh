#!/usr/bin/env bash
# PlasmaAOSP: sync Axion PC Mode app + Launcher/SystemUI hooks
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
python3 "$ROOT/vendor/plasmaos/patches/apply_axpcmode.py" "$SOURCE_DIR"
