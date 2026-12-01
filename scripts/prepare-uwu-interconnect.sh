#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source_dir="${SOURCE_DIR:-$root/source}"
sdk="$root/reference/upstreams/zerotier-libzt"
dest="$source_dir/vendor/aurora-interconnect/zerotier"
revision=a707ea6ae0910efdc1125d04758c411e2e9ea4f9

refresh=false
if [[ ${1:-} == --refresh ]]; then
    refresh=true
    shift
fi
if [[ $# != 1 || ! -f "$source_dir/build/soong/soong_ui.bash" ]]; then
    echo "Usage: $0 [--refresh] DIRECTORY_WITH_ANDROID_LIBZT_ABIS" >&2
    exit 2
fi
mkdir -p "$root/.work"
exec {build_lock}>>"$root/.work/uwu-build.lock"
if ! flock -n "$build_lock"; then
    echo "A managed build is using the source tree. Prepare Interconnect after it exits." >&2
    exit 1
fi

# Hidden application-backup APIs require matching framework, installd and policy.
# Check without mutating the caller's source tree or silently building a partial port.
python3 "$root/scripts/apply-uwu-app-backup.py" check \
    --require-applied --source-dir "$source_dir"
python3 "$root/scripts/apply-uwu-proxy-network.py" check \
    --require-applied --source-dir "$source_dir"
[[ "$(git -C "$sdk" rev-parse HEAD)" == "$revision" ]]
core="$sdk/ext/ZeroTierOne"
core_revision="$(git -C "$sdk" rev-parse "$revision:ext/ZeroTierOne")"
[[ "$(git -C "$core" rev-parse HEAD)" == "$core_revision" ]]
native="$(realpath "$1")"
mkdir -p "$(dirname "$dest")"
staging="$(mktemp -d "$(dirname "$dest")/.zerotier.XXXXXXXX")"
trap 'rm -rf -- "$staging"' EXIT
cp -r "$root/vendor/auroraos/interconnect/zerotier/." "$staging/"
cp -r "$root/vendor/auroraos/interconnect/proxy/runtime" "$staging/proxy-runtime"
cp -r "$root/vendor/auroraos/interconnect/zerotier-retention" "$staging/retention-hal"
cp -r "$root/vendor/auroraos/interconnect/zerotier-system" "$staging/system-network"
bridge_path=com/android/server/aurorazerotier
# Stage the exact interface from the replay patch, including on generic products
# where the cerro-specific service is not installed.
bridge_patch="$root/patches/uwu/zerotier-retention/frameworks-base.patch"
bridge="services/core/java/$bridge_path/IZeroTierRouteBridge.aidl"
mkdir -p "$staging/system-network/bridge-aidl/$bridge_path"
awk -v target="+++ b/$bridge" '
    $0 == target { extract = 1; next }
    /^diff --git / { extract = 0 }
    extract && /^\+/ { print substr($0, 2) }
' "$bridge_patch" > "$staging/system-network/bridge-aidl/$bridge_path/IZeroTierRouteBridge.aidl"
test -s "$staging/system-network/bridge-aidl/$bridge_path/IZeroTierRouteBridge.aidl"
mkdir -p "$staging/system-network/upstream"
git -C "$core" archive "$core_revision" \
    LICENSE.txt include node osdep version.h ext/prometheus-cpp-lite-1.0 \
    | tar -x -C "$staging/system-network/upstream"
mkdir -p "$staging/sdk-java"
cp -r "$sdk/src/bindings/java/com" "$staging/sdk-java/"
cp "$sdk/LICENSE.txt" "$staging/LIBZT-LICENSE.txt"
for abi in arm64-v8a x86_64; do
    mkdir -p "$staging/sdk-native/$abi"
    file="$native/$abi/libzt.so"
    case "$abi" in
        arm64-v8a) machine=AArch64 ;;
        x86_64) machine='Advanced Micro Devices X86-64' ;;
    esac
    readelf -h "$file" | grep -F "$machine" >/dev/null
    readelf --dyn-syms --wide "$file" \
        | grep -F 'Java_com_zerotier_sockets_ZeroTierNative_zts_1node_1start' >/dev/null
    cp "$file" "$staging/sdk-native/$abi/"
done
if [[ -L "$dest" || ( -e "$dest" && ! -d "$dest" ) ]]; then
    echo "Expected a prepared directory at $dest" >&2
    exit 1
fi
if [[ ! -d "$dest" ]]; then
    mv -T "$staging" "$dest"
elif diff -qr "$staging" "$dest"; then
    :
else
    comparison_status=$?
    if [[ "$comparison_status" != 1 ]]; then
        exit "$comparison_status"
    fi
    if [[ "$refresh" != true ]]; then
        echo "Prepared sources differ. Use --refresh to replace them and keep a backup." >&2
        exit 1
    fi
    backup_root="$root/.work/interconnect-backups"
    mkdir -p "$backup_root"
    backup="$(mktemp -d "$backup_root/zerotier.XXXXXXXX")"
    # Rename the prepared tree in one step. Keep the displaced tree even if moving
    # it outside the build tree fails afterwards.
    mv --exchange --no-copy -T "$staging" "$dest"
    trap - EXIT
    if ! mv -T "$staging" "$backup/zerotier"; then
        echo "The previous prepared tree remains at $staging" >&2
        exit 1
    fi
    printf 'Previous prepared tree saved at %s\n' "$backup/zerotier"
fi
printf 'Aurora Interconnect prepared at %s\n' "$dest"
