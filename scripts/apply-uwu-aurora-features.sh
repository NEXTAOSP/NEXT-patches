#!/usr/bin/env bash
# Replay the Aurora Prism stack plus the adapted Axion lock-screen widget host.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

bash "$ROOT/scripts/apply-uwu-prism-all.sh"
python3 "$ROOT/scripts/apply-uwu-axion-lockscreen.py"
python3 "$ROOT/scripts/apply-uwu-penguin-clock.py"

echo "[aurora] Prism + Axion lock-screen widget stack applied"
