#!/usr/bin/env bash
# Fetch Lunaris-AOSP Launcher3 (branch 17) into vendor/auroraos/launcher3/lunaris-tree
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh"

DEST="${LUNARIS_LAUNCHER_DEST:-$ROOT/vendor/auroraos/launcher3/lunaris-tree}"
URL="${LUNARIS_LAUNCHER_URL:-https://github.com/Lunaris-AOSP/packages_apps_Launcher3.git}"
BRANCH="${LUNARIS_LAUNCHER_BRANCH:-17}"

if [[ -d "$DEST/.git" ]]; then
  echo "[fetch-lunaris-launcher] pull $BRANCH -> $DEST"
  git -C "$DEST" fetch --depth 1 origin "$BRANCH"
  git -C "$DEST" checkout -B "$BRANCH" "origin/$BRANCH"
else
  echo "[fetch-lunaris-launcher] clone $URL ($BRANCH) -> $DEST"
  git clone --depth 1 -b "$BRANCH" "$URL" "$DEST"
fi

echo "[fetch-lunaris-launcher] $(git -C "$DEST" rev-parse --short HEAD) @ $DEST"
