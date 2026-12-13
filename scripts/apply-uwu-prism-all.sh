#!/usr/bin/env bash
# Replay the complete PrismEngine stack on the pinned uwuAOSP baseline.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

python3 "$ROOT/scripts/prepare-uwu-prism-engine.py" --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-engine.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-font.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-interface.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-launcher.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-launcher-fix.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-system-apps.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-spa-compat.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-bridge-2a.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-staging.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-extra.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-consumers.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-liquid-glass-launcher.py" apply --source-dir "$SOURCE_DIR"
python3 "$ROOT/scripts/apply-uwu-prism-r8-keep.py" apply --source-dir "$SOURCE_DIR"

for script in \
  apply-uwu-prism-engine \
  apply-uwu-prism-font \
  apply-uwu-prism-interface \
  apply-uwu-prism-launcher \
  apply-uwu-prism-launcher-fix \
  apply-uwu-prism-system-apps \
  apply-uwu-prism-spa-compat \
  apply-uwu-prism-bridge-2a \
  apply-uwu-prism-staging \
  apply-uwu-prism-extra \
  apply-uwu-prism-consumers \
  apply-uwu-liquid-glass-launcher \
  apply-uwu-prism-r8-keep; do
  python3 "$ROOT/scripts/$script.py" check --require-applied --source-dir "$SOURCE_DIR"
done

echo "[prism] complete stack applied and verified"
