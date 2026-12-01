#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source_dir="${SOURCE_DIR:-$root/source}"
module="$source_dir/vendor/aurora-interconnect/kdeconnect"
apk_sha=277b31e8e4ffa50e1f7d157bcefe5f41d7050675a2d554b81a6a47e97d2d3aab
url=https://f-droid.org/repo/org.kde.kdeconnect_tp_13702.apk

if [[ ! -f "$source_dir/build/soong/soong_ui.bash" ]]; then
    echo "Android source tree missing: $source_dir" >&2
    exit 1
fi

mkdir -p "$(dirname "$module")"
staging="$(mktemp -d "$(dirname "$module")/.kdeconnect.XXXXXXXX")"
trap 'rm -rf -- "$staging"' EXIT
if [[ $# == 1 ]]; then
    cp -- "$1" "$staging/KDEConnect.apk"
elif [[ $# == 0 ]]; then
    curl --proto '=https' --fail --location --silent --show-error --retry 2 \
        --connect-timeout 15 --max-time 180 "$url" -o "$staging/KDEConnect.apk"
else
    echo "Usage: $0 [KDEConnect.apk]" >&2
    exit 2
fi
printf '%s  %s\n' "$apk_sha" "$staging/KDEConnect.apk" | sha256sum --check
cp -- "$root/vendor/auroraos/interconnect/kdeconnect/"{Android.bp,COPYING} "$staging/"
if [[ -e "$module" || -L "$module" ]]; then
    diff -qr -- "$staging" "$module"
else
    mv -T -- "$staging" "$module"
fi
printf 'KDE Connect 1.37.2 prepared at %s\n' "$module"
