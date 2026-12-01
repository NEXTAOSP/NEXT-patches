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
upstream="$root/reference/upstreams/nectarlink"
revision="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["nectarlink"]["revision"])' \
    "$root/config/reference-sources.lock.json")"
if [[ ! "$revision" =~ ^[0-9a-f]{40}$ ]] ||
        [[ "$(git -C "$upstream" rev-parse HEAD)" != "$revision" ]]; then
    echo "The NectarLink checkout does not match the locked revision." >&2
    echo "Fetch it with: python3 scripts/fetch-reference-sources.py --only nectarlink" >&2
    exit 1
fi
stage="$(mktemp -d "$(dirname "$output")/.aurora-nectarlink.XXXXXXXX")"
trap 'rm -rf -- "$stage"' EXIT
git -C "$upstream" archive "$revision" | tar -x -C "$stage"
python3 "$root/vendor/auroraos/interconnect/nectarlink/apply.py" "$stage"
printf '%s\n' "$revision" > "$stage/AURORA-UPSTREAM-REVISION"
mv --no-clobber --no-target-directory "$stage" "$output"
if [[ -d "$stage" ]]; then
    echo "The output directory appeared during preparation." >&2
    exit 1
fi
printf 'Prepared Aurora NectarLink sources at %s\n' "$output"
