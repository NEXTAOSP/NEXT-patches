#!/usr/bin/env bash
# Copy Digital Health sources into the uwu tree. Does not add PRODUCT_PACKAGES.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source_dir="${SOURCE_DIR:-$root/source}"
src="$root/vendor/auroraos/digitalhealth"
dest="$source_dir/vendor/aurora-digitalhealth"

if [[ ! -f "$src/Android.bp" ]]; then
    echo "Missing $src/Android.bp" >&2
    exit 1
fi
if [[ ! -f "$source_dir/build/soong/soong_ui.bash" ]]; then
    echo "Usage: SOURCE_DIR=/path/to/uwu $0" >&2
    echo "Expected an Android source tree at $source_dir" >&2
    exit 2
fi

mkdir -p "$root/.work"
if [[ "$(realpath "$source_dir")" == "$(realpath "$root/source")" ]]; then
    exec {lock}>>"$root/.work/uwu-build.lock"
    if ! flock -n "$lock"; then
        echo "A managed build is using $source_dir; not copying Digital Health into it." >&2
        exit 1
    fi
fi

stage="$(mktemp -d "$(dirname "$dest")/.digitalhealth.XXXXXXXX")"
trap 'rm -rf -- "$stage"' EXIT
cp -a "$src/." "$stage/"

if [[ -L "$dest" || ( -e "$dest" && ! -d "$dest" ) ]]; then
    echo "Expected a directory at $dest" >&2
    exit 1
fi
if [[ ! -d "$dest" ]]; then
    mv -T "$stage" "$dest"
    trap - EXIT
elif ! diff -qr "$stage" "$dest"; then
    echo "Prepared sources differ at $dest. Keep a copy outside the source tree before preparing again." >&2
    exit 1
fi
printf 'Aurora Digital Health sources prepared at %s (not in PRODUCT_PACKAGES)\n' "$dest"
