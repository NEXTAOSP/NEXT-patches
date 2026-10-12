#!/usr/bin/env bash
# Fix aconfig flag_value textprotos that omit `package:` (breaks aconfig create-cache).
# Voltage / release trees sometimes ship ENABLED overrides without package; aconfig
# now requires it. Idempotent. Safe for Alphadroid + AuroraNothingLauncher builds.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

python3 - <<PY
from pathlib import Path
roots = [
    Path("$SOURCE_DIR") / "build/release/aconfig",
    Path("$SOURCE_DIR") / "vendor/voltage/release/aconfig",
]
fixed = 0
for root in roots:
    if not root.is_dir():
        continue
    for f in root.rglob("*_flag_values.textproto"):
        text = f.read_text(errors="ignore")
        if "flag_value" not in text or "package:" in text:
            continue
        pkg = f.parent.name
        old = "flag_value {\n  name:"
        new = f'flag_value {{\n  package: "{pkg}"\n  name:'
        if old not in text:
            continue
        f.write_text(text.replace(old, new, 1))
        fixed += 1
        print(f"[aconfig-package] fixed {f.relative_to(Path('$SOURCE_DIR'))}")
print(f"[aconfig-package] done ({fixed} files)")
PY
