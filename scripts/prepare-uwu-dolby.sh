#!/usr/bin/env bash
# Stage EvolutionX Dolby (hardware/dolby, cnb HIDL stack + XiaomiDolby app)
# from vendor/auroraos/dolby into the uwuAOSP source tree.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source_dir="${SOURCE_DIR:-$root/source}"
src="$root/vendor/auroraos/dolby"
dest="$source_dir/hardware/dolby"

if [[ ! -f "$src/dolby.mk" || ! -f "$src/dolby/Android.bp" ]]; then
    echo "Missing Dolby source at $src" >&2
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
        echo "A managed build is using $source_dir; not staging Dolby into it." >&2
        exit 1
    fi
fi

if [[ -L "$dest" || ( -e "$dest" && ! -d "$dest" ) ]]; then
    echo "Expected a directory at $dest" >&2
    exit 1
fi

stage="$(mktemp -d "$root/.work/dolby-stage.XXXXXXXX")"
trap 'rm -rf -- "$stage"' EXIT
rsync -a "$src/" "$stage/"
python3 "$root/scripts/isolate-uwu-dolby-stagefright.py" \
    "$source_dir/hardware/lineage/compat/vndk/v33/arm64/libstagefright_foundation-v33.so" \
    "$stage"
mkdir -p "$dest"
rsync -a --delete "$stage/" "$dest/"
printf 'EvolutionX Dolby staged at %s\n' "$dest"
