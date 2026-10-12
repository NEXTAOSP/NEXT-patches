#!/usr/bin/env bash
# Download ReSukiSU ksud + extract libadbroot.so (ADB-root service only; no Manager preinstall).
# Temporarily downloads the release APK only to extract libadbroot.so, then discards it.
# Pin: vendor/auroraos/sukisu/prebuilt/VERSION
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh" 2>/dev/null || true

PRE="$ROOT/vendor/auroraos/sukisu/prebuilt"
TAG="${RESUKISU_TAG:-}"
if [[ -z "$TAG" && -f "$PRE/VERSION" ]]; then
  TAG="$(tr -d '[:space:]' < "$PRE/VERSION")"
fi
TAG="${TAG:-v4.2.0-rc1}"
REPO="${RESUKISU_REPO:-ReSukiSU/ReSukiSU}"

mkdir -p "$PRE"

need_fetch=0
[[ -f "$PRE/ksud" ]] || need_fetch=1
[[ -f "$PRE/libadbroot.so" ]] || need_fetch=1

if [[ "$need_fetch" -eq 0 && "${FORCE_FETCH:-0}" != "1" ]]; then
  echo "[fetch-resukisu] ksud/libadbroot already present under $PRE (FORCE_FETCH=1 to refresh)"
  exit 0
fi

if ! command -v gh >/dev/null 2>&1; then
  echo "[fetch-resukisu] need gh CLI to resolve release assets" >&2
  exit 1
fi

echo "[fetch-resukisu] tag=$TAG repo=$REPO (ksud + libadbroot only)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

API="$(gh api "repos/$REPO/releases/tags/$TAG")"
APK_URL="$(printf '%s' "$API" | python3 -c 'import json,sys
j=json.load(sys.stdin)
cands=[a for a in j["assets"] if a["name"].endswith("arm64-v8a-release.apk")]
if not cands:
  cands=[a for a in j["assets"] if a["name"].endswith("universal-release.apk")]
if not cands:
  raise SystemExit("no arm64/universal release apk")
print(cands[0]["browser_download_url"])')"
KSUD_URL="$(printf '%s' "$API" | python3 -c 'import json,sys
j=json.load(sys.stdin)
for a in j["assets"]:
  if a["name"]=="ksud-aarch64-linux-android":
    print(a["browser_download_url"]); break
else:
  raise SystemExit("no ksud-aarch64-linux-android")')"

curl -fsSL --retry 3 -o "$TMP/ReSukiSU.apk" "$APK_URL"
curl -fsSL --retry 3 -o "$TMP/ksud" "$KSUD_URL"
chmod +x "$TMP/ksud"
unzip -p "$TMP/ReSukiSU.apk" lib/arm64-v8a/libadbroot.so > "$TMP/libadbroot.so"

install -m 0755 "$TMP/ksud" "$PRE/ksud"
install -m 0644 "$TMP/libadbroot.so" "$PRE/libadbroot.so"
printf '%s\n' "$TAG" > "$PRE/VERSION"

# Align kernel KSU_VERSION with official release Manager (not kept in ROM)
AAPT2_CANDS=(
  "${AAPT2:-}"
  "$ROOT/source/out/host/linux-x86/bin/aapt2"
  "$ROOT/source/prebuilts/cmdline-tools/latest/bin/aapt2"
)
MANAGER_VER=""
for aapt in "$AAPT2_CANDS"; do
  if [[ -n "$aapt" && -x "$aapt" ]]; then
    MANAGER_VER="$("$aapt" dump badging "$TMP/ReSukiSU.apk" 2>/dev/null \
      | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" | head -1)"
    [[ -n "$MANAGER_VER" ]] && break
  fi
done
if [[ -n "$MANAGER_VER" ]]; then
  printf '%s\n' "$MANAGER_VER" > "$PRE/manager_version_code"
  echo "[fetch-resukisu] manager_version_code=$MANAGER_VER (official release APK)"
else
  echo "[fetch-resukisu] WARN: could not read versionCode from release APK" >&2
fi

# Optional reference copy for aapt during apply (not installed into ROM)
install -m 0644 "$TMP/ReSukiSU.apk" "$PRE/ReSukiSU-official.apk"

echo "[fetch-resukisu] -> $PRE/ksud"
echo "[fetch-resukisu] -> $PRE/libadbroot.so"
