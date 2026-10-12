#!/usr/bin/env bash
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
echo "=== AuroraAOSP sync status ==="
echo "Tree size: $(du -sh "$ROOT" 2>/dev/null | cut -f1)"
echo "Repo sync running: $(pgrep -af 'repo sync' | grep -v grep | wc -l) process(es)"
echo
for p in device/nubia/cerro vendor/nubia/cerro kernel/nubia/sm8650; do
    if [[ -d "$ROOT/$p/.git" || -d "$ROOT/$p" ]]; then
        echo "[ok] $p"
    else
        echo "[..] $p (not ready)"
    fi
done
