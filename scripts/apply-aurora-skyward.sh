#!/usr/bin/env bash
# Replay the Android build rule for the separately staged Skyward ramdisk.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
tree="${1:-$root/source}"
patch_dir="$root/patches/uwu/skyward"
projects=(build/make system/core)
patches=(build-make.patch init-permissive.patch)
pending=()

for i in "${!projects[@]}"; do
  project="$tree/${projects[i]}"
  patch="$patch_dir/${patches[i]}"
  if ! git -C "$project" apply --reverse --check "$patch" 2>/dev/null; then
    git -C "$project" apply --check "$patch"
    pending+=("$i")
  fi
done

for i in "${pending[@]}"; do
  git -C "$tree/${projects[i]}" apply "$patch_dir/${patches[i]}"
done
