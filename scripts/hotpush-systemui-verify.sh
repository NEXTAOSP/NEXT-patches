#!/usr/bin/env bash
# Hot-push SystemUI only — gate before full bacon build. Settings is NEVER pushed here.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
exec bash "$ROOT/scripts/hotpush-systemui.sh" --verify "${1:-}"
