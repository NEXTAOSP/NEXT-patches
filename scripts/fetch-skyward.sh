#!/usr/bin/env bash
# Materialize the pinned upstream and Aurora patches in an isolated cache.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source "$ROOT/scripts/proxy-env.sh"
CONFIG="$ROOT/vendor/auroraos/skyward-devices"
CACHE="$ROOT/.work/skyward/sources"
REV="$(<"$CONFIG/UPSTREAM_REVISION")"
[[ "$REV" =~ ^[0-9a-f]{40}$ ]]

shopt -s nullglob
patches=("$CONFIG"/patches/*.patch)
fingerprint="$( { echo "$REV"; for patch in "${patches[@]}"; do sha256sum <"$patch"; done; } | sha256sum)"
DEST="$CACHE/${fingerprint%% *}"

mkdir -p "$CACHE"
exec 9>"$CACHE/fetch.lock"
flock 9
if [[ ! -f "$DEST/Cargo.toml" ]]; then
  tmp="$(mktemp -d "$CACHE/.fetch.XXXXXXXX")"
  trap 'rm -rf "$tmp"' EXIT
  git -C "$tmp" init -q
  upstream=https://github.com/kirklin/skyward.git
  for cached in "$CACHE"/*/.git; do
    if git --git-dir="$cached" cat-file -e "$REV^{commit}" 2>/dev/null; then
      upstream="${cached%/.git}"
      break
    fi
  done
  git -C "$tmp" fetch --depth=1 "$upstream" "$REV" >&2
  git -C "$tmp" checkout --detach "$REV" >&2
  for patch in "${patches[@]}"; do
    git -C "$tmp" apply "$patch"
  done
  mv -T "$tmp" "$DEST"
fi
echo "$DEST"
