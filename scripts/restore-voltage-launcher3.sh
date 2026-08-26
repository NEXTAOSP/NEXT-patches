#!/usr/bin/env bash
# Restore upstream Voltage Launcher3 after a Lunaris full-tree replace.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"
export PATH="$HOME/bin:$PATH"
DST="$SOURCE_DIR/packages/apps/Launcher3"
STAMP="$DST/.plasma-lunaris-launcher-applied"
OVERLAY="$SOURCE_DIR/vendor/voltage/overlay/common/packages/apps/Launcher3"
DISABLED="${OVERLAY}.voltage-plasma-disabled"

if [[ ! -f "$SOURCE_DIR/build/envsetup.sh" ]]; then
  echo "[restore-voltage-launcher3] error: missing $SOURCE_DIR" >&2
  exit 1
fi

if [[ -f "$STAMP" ]]; then
  echo "[restore-voltage-launcher3] removing Lunaris stamp"
  rm -f "$STAMP"
fi

echo "[restore-voltage-launcher3] repo sync packages/apps/Launcher3"
if ! command -v repo >/dev/null 2>&1; then
  bash "$ROOT/scripts/install-repo.sh"
  export PATH="$HOME/bin:$PATH"
fi
(
  cd "$SOURCE_DIR"
  repo sync packages/apps/Launcher3 -j"$(nproc)"
)

if [[ -d "$DISABLED" && ! -d "$OVERLAY" ]]; then
  mv "$DISABLED" "$OVERLAY"
  echo "[restore-voltage-launcher3] restored Voltage Launcher3 overlay"
fi

echo "[restore-voltage-launcher3] done"
