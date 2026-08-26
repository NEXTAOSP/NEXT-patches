#!/usr/bin/env bash
# Enable file swap on /mnt/data for heavy AOSP builds (zram alone often OOMs on R8).
set -euo pipefail
SWAP="${ARTISTAOSP_DATA_SWAP:-/mnt/data/plasmaaosp-build.swap}"
SIZE="${ARTISTAOSP_DATA_SWAP_SIZE:-64G}"
if [[ ! -f "$SWAP" ]]; then
  echo "[data-swap] creating $SWAP ($SIZE)"
  fallocate -l "$SIZE" "$SWAP" || truncate -s "$SIZE" "$SWAP"
  chmod 600 "$SWAP"
  sudo mkswap "$SWAP"
fi
if ! swapon --show | grep -qF "$SWAP"; then
  sudo swapon "$SWAP"
fi
swapon --show
free -h
