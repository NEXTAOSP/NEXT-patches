#!/usr/bin/env bash
# Publish an AuroraAOSP OTA package + changelog to the multi-device, multi-channel OTA server.
#
# Usage:
#   publish-aurora-ota.sh [--device cerro] [--channel stable|dev] [--ota <zip>] \
#                         [--changelog <md>] [--version <ver>] [--buildtype <user|userdebug>] \
#                         [--maintainer <name>]
#
# Server layout:
#   /var/www/AuroraAOSP/ota/{device}/{channel}/ota.json
#   /var/www/AuroraAOSP/ota/{device}/{channel}/changelog.md
#   /var/www/AuroraAOSP/ota/{device}/{channel}/{filename}
#   /var/www/AuroraAOSP/ota/devices.json
#
# Backward compatibility:
#   Publishing to channel=stable also refreshes legacy /ota/{device}.json and /ota/changelogs/{device}.md.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEVICE="${DEVICE:-cerro}"
CHANNEL="${CHANNEL:-stable}"
OTA="${OTA:-}"
CHANGELOG="${CHANGELOG:-}"
VERSION="${VERSION:-}"
BUILDTYPE="${BUILDTYPE:-}"
MAINTAINER="${MAINTAINER:-Artist Rong}"
SERVER="${SERVER:-root@103.11.76.29}"
BASE_URL="${BASE_URL:-http://103.11.76.29/AuroraAOSP/ota}"
REMOTE_DIR="${REMOTE_DIR:-/var/www/AuroraAOSP/ota}"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --device) DEVICE="$2"; shift 2 ;;
    --channel) CHANNEL="$2"; shift 2 ;;
    --ota) OTA="$2"; shift 2 ;;
    --changelog) CHANGELOG="$2"; shift 2 ;;
    --version) VERSION="$2"; shift 2 ;;
    --buildtype) BUILDTYPE="$2"; shift 2 ;;
    --maintainer) MAINTAINER="$2"; shift 2 ;;
    -h|--help)
      sed -n '2,18p' "$0"
      exit 0
      ;;
    *) echo "[publish] unknown argument: $1" >&2; exit 2 ;;
  esac
done

case "$CHANNEL" in
  stable|dev) ;;
  *) echo "[publish] invalid --channel '$CHANNEL' (must be 'stable' or 'dev')" >&2; exit 2 ;;
esac

if [[ -z "$OTA" ]]; then
  OTA="$ROOT/source/out/target/product/$DEVICE/aurora_${DEVICE}-ota.zip"
fi
[[ -f "$OTA" ]] || { echo "[publish] missing $OTA" >&2; exit 1; }

if [[ -z "$CHANGELOG" ]]; then
  for cand in \
    "$ROOT/devices/"*"/$DEVICE/changelog-${CHANNEL}.md" \
    "$ROOT/devices/"*"/$DEVICE/changelog.md"; do
    if [[ -f "$cand" ]]; then
      CHANGELOG="$cand"
      break
    fi
  done
fi

if [[ -z "$VERSION" ]]; then
  BRANDING="$(find "$ROOT/devices" -maxdepth 3 -path "*/$DEVICE/aurora_branding.mk" 2>/dev/null | head -n 1 || true)"
  VERSION="$(grep -oP 'AURORA_AOSP_VERSION \?= \K[0-9.]+' "${BRANDING:-/dev/null}" 2>/dev/null || echo 1.0)"
fi

if [[ -z "$BUILDTYPE" ]]; then
  BUILDTYPE="$([[ "$CHANNEL" == "dev" ]] && echo "dev" || echo "user")"
fi

NAME="$(basename "$OTA")"
SHA="$(sha256sum "$OTA" | awk '{print $1}')"
SIZE="$(stat -c %s "$OTA")"
FILE_TS="$(stat -c %Y "$OTA")"

TMP_JSON="$(mktemp)"
TMP_LEGACY="$(mktemp)"
trap 'rm -f "$TMP_JSON" "$TMP_LEGACY"' EXIT

python3 - "$OTA" "$TMP_JSON" "$TMP_LEGACY" "$DEVICE" "$CHANNEL" "$NAME" "$SHA" "$SIZE" "$FILE_TS" "$VERSION" "$BUILDTYPE" "$MAINTAINER" "$BASE_URL" <<'PY'
import json, sys, zipfile

ota, out_json, out_legacy, device, channel, name, sha, size, file_ts, version, buildtype, maintainer, base_url = sys.argv[1:]

meta = {}
try:
    with zipfile.ZipFile(ota, "r") as zf:
        raw = zf.read("META-INF/com/android/metadata").decode("utf-8", errors="ignore")
        for line in raw.splitlines():
            if "=" in line:
                k, v = line.split("=", 1)
                meta[k.strip()] = v.strip()
except Exception:
    pass

ts = max(int(file_ts), int(meta.get("post-timestamp", "0") or 0))
entry = {
    "buildtype": buildtype,
    "channel": channel,
    "device": device,
    "changelog": f"{base_url}/{device}/{channel}/changelog.md",
    "download": f"{base_url}/{device}/{channel}/{name}",
    "filename": name,
    "maintainer": maintainer,
    "sha256": sha,
    "size": int(size),
    "timestamp": ts,
    "version": version,
}
if meta.get("post-security-patch-level"):
    entry["os_patch_level"] = meta["post-security-patch-level"]
if meta.get("post-sdk-level", "").isdigit():
    entry["os_sdk_level"] = int(meta["post-sdk-level"])
if meta.get("ota-property-files"):
    entry["ota_property_files"] = meta["ota-property-files"]

with open(out_json, "w", encoding="utf-8") as f:
    json.dump({"response": [entry]}, f, ensure_ascii=False, indent=2)

legacy = dict(entry)
legacy["download"] = f"{base_url}/{device}/{channel}/{name}"
with open(out_legacy, "w", encoding="utf-8") as f:
    json.dump({"response": [legacy]}, f, ensure_ascii=False, indent=2)
PY

PASS="${SERVER_PASSWORD:-qj8byj81TM}"
SSH_OPTS="-o StrictHostKeyChecking=no"

sshpass -p "$PASS" ssh $SSH_OPTS "$SERVER" \
  "mkdir -p '$REMOTE_DIR/$DEVICE/$CHANNEL' '$REMOTE_DIR/changelogs'"
sshpass -p "$PASS" scp $SSH_OPTS "$OTA" "$SERVER:$REMOTE_DIR/$DEVICE/$CHANNEL/$NAME"
sshpass -p "$PASS" scp $SSH_OPTS "$TMP_JSON" "$SERVER:$REMOTE_DIR/$DEVICE/$CHANNEL/ota.json"

if [[ -n "$CHANGELOG" && -f "$CHANGELOG" ]]; then
  sshpass -p "$PASS" scp $SSH_OPTS "$CHANGELOG" "$SERVER:$REMOTE_DIR/$DEVICE/$CHANNEL/changelog.md"
fi

if [[ "$CHANNEL" == "stable" ]]; then
  sshpass -p "$PASS" scp $SSH_OPTS "$TMP_LEGACY" "$SERVER:$REMOTE_DIR/${DEVICE}.json"
  if [[ -n "$CHANGELOG" && -f "$CHANGELOG" ]]; then
    sshpass -p "$PASS" scp $SSH_OPTS "$CHANGELOG" "$SERVER:$REMOTE_DIR/changelogs/${DEVICE}.md"
  fi
fi

# Refresh global devices.json index on the server
sshpass -p "$PASS" ssh $SSH_OPTS "$SERVER" "python3 - '$REMOTE_DIR' '$BASE_URL'" <<'PY'
import json, os, sys
from pathlib import Path

root = Path(sys.argv[1])
base_url = sys.argv[2].rstrip("/")
devices = {}

for dev_dir in sorted(root.iterdir()):
    if not dev_dir.is_dir() or dev_dir.name == "changelogs":
        continue
    channels = {}
    for ch in ("stable", "dev"):
        ota_json = dev_dir / ch / "ota.json"
        if not ota_json.is_file():
            continue
        try:
            data = json.loads(ota_json.read_text(encoding="utf-8"))
            resp = data.get("response") or []
            latest = resp[0] if resp else None
        except Exception:
            latest = None
        channels[ch] = {
            "ota_url": f"{base_url}/{dev_dir.name}/{ch}/ota.json",
            "changelog_url": f"{base_url}/{dev_dir.name}/{ch}/changelog.md",
            "version": latest.get("version") if latest else None,
            "timestamp": latest.get("timestamp") if latest else None,
            "filename": latest.get("filename") if latest else None,
        }
    if channels:
        devices[dev_dir.name] = channels

(root / "devices.json").write_text(
    json.dumps({"devices": devices}, ensure_ascii=False, indent=2) + "\n",
    encoding="utf-8",
)
PY

echo "[publish] device=$DEVICE channel=$CHANNEL file=$NAME sha256=$SHA size=$SIZE"
