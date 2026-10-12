#!/usr/bin/env bash
# Fetch RisingOS Launcher3 (feature-rich "Axion desktop") into vendor truth source.
# AxionAOSP itself ships optional Lawnchair; the compared desktop feature set lives in
# RisingOS-Revived/android_packages_apps_Launcher3.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"

DEST="${AXION_LAUNCHER_DEST:-$ROOT/vendor/auroraos/launcher3/axion-tree}"
URL="${AXION_LAUNCHER_URL:-https://github.com/RisingOS-Revived/android_packages_apps_Launcher3.git}"
BRANCH="${AXION_LAUNCHER_BRANCH:-sixteen}"
REF_TREE="${AXION_LAUNCHER_REF:-$ROOT/reference/risingos/Launcher3}"

mkdir -p "$(dirname "$DEST")"

if [[ -d "$DEST/.git" ]]; then
  echo "[fetch-axion-launcher] pull $BRANCH -> $DEST"
  git -C "$DEST" fetch --depth 1 origin "$BRANCH" || git -C "$DEST" fetch --depth 1 origin
  if git -C "$DEST" rev-parse --verify "origin/$BRANCH" >/dev/null 2>&1; then
    git -C "$DEST" checkout -B "$BRANCH" "origin/$BRANCH"
  else
    echo "[fetch-axion-launcher] WARN: origin/$BRANCH missing; keeping current HEAD" >&2
  fi
elif [[ -d "$REF_TREE" ]]; then
  echo "[fetch-axion-launcher] seed from reference $REF_TREE -> $DEST"
  rsync -a --delete \
    --exclude='.plasma-axion-launcher-applied' \
    "$REF_TREE/" "$DEST/"
  if [[ -d "$DEST/.git" ]]; then
    echo "[fetch-axion-launcher] seeded with git @ $(git -C "$DEST" rev-parse --short HEAD)"
  else
    # Stamp without .git so apply can still detect content hash
    (cd "$DEST" && find . -type f ! -path './.git/*' | sort | head -c 200000 | sha256sum | awk '{print $1}') \
      >"$DEST/.plasma-axion-content-rev"
  fi
else
  echo "[fetch-axion-launcher] clone $URL ($BRANCH) -> $DEST"
  git clone --depth 1 -b "$BRANCH" "$URL" "$DEST" \
    || git clone --depth 1 "$URL" "$DEST"
fi

if [[ -d "$DEST/.git" ]]; then
  echo "[fetch-axion-launcher] $(git -C "$DEST" rev-parse --short HEAD) @ $DEST"
else
  echo "[fetch-axion-launcher] no-git tree @ $DEST"
fi
