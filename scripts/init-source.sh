#!/usr/bin/env bash
# Current baseline entry point. Historical ASCP initialization is archived in backups.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
exec bash "$ROOT/scripts/init-uwu-source.sh" "$@"
