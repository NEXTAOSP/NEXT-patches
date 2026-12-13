#!/usr/bin/env bash
# Publish the current cerro OTA and its Updater JSON to the AuroraAOSP server.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OTA="${OTA:-$ROOT/source/out/target/product/cerro/aurora_cerro-ota.zip}"
CHANGELOG="${CHANGELOG:-$ROOT/devices/nubia/cerro/changelog.md}"
SERVER="${SERVER:-root@103.11.76.29}"
REMOTE_DIR="${REMOTE_DIR:-/var/www/AuroraAOSP/ota}"
[[ -f "$OTA" ]] || { echo "[publish] missing $OTA" >&2; exit 1; }
NAME="$(basename "$OTA")"
SHA="$(sha256sum "$OTA" | awk '{print $1}')"
SIZE="$(stat -c %s "$OTA")"
TS="$(stat -c %Y "$OTA")"
VERSION="$(grep -oP 'AURORA_AOSP_VERSION \?= \K[0-9.]+' "$ROOT/devices/nubia/cerro/aurora_branding.mk" 2>/dev/null || echo 1.0)"
TMP="$(mktemp)"; trap 'rm -f "$TMP"' EXIT
python3 - "$TMP" "$NAME" "$SHA" "$SIZE" "$TS" "$VERSION" <<'PY'
import json,sys
out,name,sha,size,ts,version=sys.argv[1:]
json.dump({"response":[{
  "buildtype":"user",
  "changelog":"http://103.11.76.29/AuroraAOSP/ota/changelogs/cerro.md",
  "download":f"http://103.11.76.29/AuroraAOSP/ota/{name}",
  "filename":name,
  "maintainer":"Artist Rong",
  "sha256":sha,
  "size":int(size),
  "timestamp":int(ts),
  "version":version,
}]},open(out,"w"),ensure_ascii=False,indent=2)
PY
sshpass -p "${SERVER_PASSWORD:-qj8byj81TM}" ssh -o StrictHostKeyChecking=no "$SERVER" "mkdir -p '$REMOTE_DIR/changelogs'"
sshpass -p "${SERVER_PASSWORD:-qj8byj81TM}" scp -o StrictHostKeyChecking=no "$OTA" "$SERVER:$REMOTE_DIR/$NAME"
if [[ -f "$CHANGELOG" ]]; then
  sshpass -p "${SERVER_PASSWORD:-qj8byj81TM}" scp -o StrictHostKeyChecking=no "$CHANGELOG" "$SERVER:$REMOTE_DIR/changelogs/cerro.md"
  sshpass -p "${SERVER_PASSWORD:-qj8byj81TM}" scp -o StrictHostKeyChecking=no "$CHANGELOG" "$SERVER:$REMOTE_DIR/changelogs/cerro.txt"
fi
sshpass -p "${SERVER_PASSWORD:-qj8byj81TM}" scp -o StrictHostKeyChecking=no "$TMP" "$SERVER:$REMOTE_DIR/cerro.json"
echo "[publish] $NAME sha256=$SHA size=$SIZE"
