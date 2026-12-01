#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source_dir="${SOURCE_DIR:-$root/source}"
upstream="${1:-$root/.work/nativecomplements-upstream}"
revision=f15c0b1007d25706c1a0cab2af4ef2a20530ee1b
url=https://github.com/AIXINJUELUOAI/NativeComplements.git
dest="$source_dir/vendor/aurora-nativecomplements"

if [[ $# -gt 1 || ! -f "$source_dir/build/soong/soong_ui.bash" ]]; then
    echo "Usage: $0 [NATIVECOMPLEMENTS_GIT_CHECKOUT]" >&2
    exit 2
fi

if [[ $# == 0 && ! -e "$upstream" ]]; then
    mkdir -p "$root/.work"
    download="$(mktemp -d "$root/.work/.nativecomplements-upstream.XXXXXXXX")"
    trap 'rm -rf -- "$download"' EXIT
    git -C "$download" init --quiet
    git -C "$download" remote add origin "$url"
    git -C "$download" fetch --quiet --depth=1 origin "$revision"
    mv -T --no-clobber "$download" "$upstream"
fi
if ! git -C "$upstream" cat-file -e "$revision^{commit}"; then
    echo "NativeComplements revision $revision is missing in $upstream" >&2
    exit 1
fi

mkdir -p "$root/.work" "$(dirname "$dest")"
if [[ "$(realpath "$source_dir")" == "$(realpath "$root/source")" ]]; then
    exec {lock}>>"$root/.work/uwu-build.lock"
    if ! flock -n "$lock"; then
        echo "A managed build is using $source_dir" >&2
        exit 1
    fi
fi
stage="$(mktemp -d "$(dirname "$dest")/.nativecomplements.XXXXXXXX")"
trap 'rm -rf -- "$stage" "${download:-}"' EXIT
cp -a "$root/vendor/auroraos/nativecomplements/." "$stage/"

copy_upstream() {
    local from="$1" to="$2"
    mkdir -p "$(dirname "$stage/$to")"
    git -C "$upstream" show "$revision:$from" > "$stage/$to"
}

copy_upstream LICENSE upstream/LICENSE
copy_upstream NOTICE.md upstream/NOTICE.md
ui=app/src/main/java/dev/local/sunwindowdemo/core/ui
for file in SettingsPage.kt SettingsComponents.kt Theme.kt SystemPalette.java; do
    copy_upstream "$ui/$file" "upstream/ui/$file"
done
# Soong generates R in the ROM app's manifest package.
sed -i 's/^import dev\.local\.sunwindowdemo\.R$/import org.auroraaosp.nativecomplements.R/' \
    "$stage/upstream/ui/SettingsComponents.kt"

for resource in values/styles.xml values-night/styles.xml values-night/launcher_colors.xml \
        mipmap-anydpi-v26/ic_launcher.xml drawable/ic_launcher_foreground.xml \
        drawable/ic_alive.xml drawable/ic_navbar.xml drawable/ic_barrage_notes.xml \
        drawable/gm_gamepad.xml drawable/ic_call_blocking.xml drawable/ic_motion.xml \
        drawable/ic_edge_touch.xml; do
    copy_upstream "app/src/main/res/$resource" "upstream/res/$resource"
done

if [[ -L "$dest" || ( -e "$dest" && ! -d "$dest" ) ]]; then
    echo "Expected a prepared directory at $dest" >&2
    exit 1
fi
if [[ ! -d "$dest" ]]; then
    mv -T "$stage" "$dest"
elif ! diff -qr "$stage" "$dest"; then
    echo "Prepared sources differ at $dest. Keep a copy outside the source tree before preparing again." >&2
    exit 1
fi
printf 'Aurora Native Complements sources prepared at %s\n' "$dest"
