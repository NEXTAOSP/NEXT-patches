#!/usr/bin/env bash
# Remove Nothing-interrupt apply artifacts so Alphadroid / stock Launcher3 builds stay clean.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

rm -rf "$SOURCE_DIR/packages/apps/AuroraNothingLauncher"
rm -f "$SOURCE_DIR/vendor/auroraos/product/nothing_interrupt_anim.mk"

unwire() {
  local mk="$1"
  [[ -f "$mk" ]] || return 0
  python3 - "$mk" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1])
lines = p.read_text().splitlines(True)
out = []
i = 0
while i < len(lines):
    if "nothing_interrupt_anim.mk" in lines[i]:
        if out and "Nothing interruptible" in out[-1]:
            out.pop()
        i += 1
        continue
    out.append(lines[i])
    i += 1
p.write_text("".join(out))
PY
}

unwire "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk"
unwire "$ROOT/devices/nubia/cerro/voltage_cerro.mk"
echo "[nothing-interrupt] unapplied (AuroraNothingLauncher + product inherit removed)"
