#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [[ $# != 1 ]]; then
    echo "Usage: $0 NEW_OUTPUT_DIRECTORY" >&2
    exit 2
fi
output="$(realpath -m -s "$1")"
if [[ -e "$output" || -L "$output" || ! -d "$(dirname "$output")" ]]; then
    echo "Choose a new directory under an existing parent." >&2
    exit 2
fi
upstream="$root/reference/upstreams/oink"
revision="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["oink"]["revision"])' \
    "$root/config/reference-sources.lock.json")"
if [[ ! "$revision" =~ ^[0-9a-f]{40}$ ]] ||
        [[ "$(git -C "$upstream" rev-parse HEAD)" != "$revision" ]]; then
    echo "The Oink checkout does not match the locked revision." >&2
    exit 1
fi
stage="$(mktemp -d "$(dirname "$output")/.aurora-oink.XXXXXXXX")"
trap 'rm -rf -- "$stage"' EXIT
git -C "$upstream" archive "$revision" | tar -x -C "$stage"
cp -r "$root/vendor/auroraos/interconnect/oink-android" "$stage/crates/aurora-oink-android"
python3 - "$stage/Cargo.toml" <<'PY'
from pathlib import Path
import sys

manifest = Path(sys.argv[1])
text = manifest.read_text()
marker = 'members = [\n'
if text.count(marker) != 1:
    raise SystemExit('Unexpected Oink workspace layout')
manifest.write_text(text.replace(marker, marker + '    "crates/aurora-oink-android",\n'))
PY
printf '%s\n' "$revision" > "$stage/AURORA-UPSTREAM-REVISION"
mv --no-clobber --no-target-directory "$stage" "$output"
if [[ -d "$stage" ]]; then
    echo "The output directory appeared during preparation." >&2
    exit 1
fi
printf 'Prepared Aurora Android Oink sources at %s\n' "$output"
