#!/usr/bin/env bash
# DEPRECATED (2026-08-23): AuroraAOSP no longer preinstalls a renamed Manager.
# Use official com.resukisu.resukisu from GitHub; see docs/features/20260822-sukisu-builtin-root.md
#
# Build a system-looking, no-launcher ReSukiSU Manager APK for AuroraAOSP.
# Package: com.android.settings.manager (opened only from Settings via explicit activity).
# Signs with vendor/auroraos/sukisu/prebuilt/keys/aurora_manager.* and writes
# kernel EXPECTED_SIZE/HASH patch snippet for apply-aurora-sukisu.sh.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh" 2>/dev/null || true

PRE="$ROOT/vendor/auroraos/sukisu/prebuilt"
KEYS="$PRE/keys"
TOOLS="$ROOT/vendor/auroraos/sukisu/tools"
APKTOOL_JAR="${APKTOOL_JAR:-$TOOLS/apktool.jar}"
PKG_OLD="com.resukisu.resukisu"
PKG_NEW="com.android.settings.manager"
JAVA_PKG="com.resukisu.resukisu"
ACTIVITY="${JAVA_PKG}.ui.MainActivity"
TAG="${RESUKISU_TAG:-}"
[[ -z "$TAG" && -f "$PRE/VERSION" ]] && TAG="$(tr -d '[:space:]' < "$PRE/VERSION")"
TAG="${TAG:-v4.2.0-rc1}"
REPO="${RESUKISU_REPO:-ReSukiSU/ReSukiSU}"

SIGNAPK_JAR="${SIGNAPK_JAR:-$ROOT/source/out/host/linux-x86/framework/signapk.jar}"
ZIPALIGN="${ZIPALIGN:-$ROOT/source/prebuilts/sdk/tools/linux/bin/zipalign}"
AAPT2="${AAPT2:-$ROOT/source/out/host/linux-x86/bin/aapt2}"

mkdir -p "$PRE" "$KEYS" "$TOOLS"

if [[ ! -f "$KEYS/aurora_manager.pk8" || ! -f "$KEYS/aurora_manager.x509.pem" ]]; then
  echo "[plasma-manager] missing signing keys under $KEYS" >&2
  exit 1
fi

if [[ ! -f "$APKTOOL_JAR" ]]; then
  echo "[plasma-manager] downloading apktool..."
  curl -fsSL -o "$APKTOOL_JAR" \
    'https://github.com/iBotPeaches/Apktool/releases/download/v2.11.1/apktool_2.11.1.jar'
fi

# Ensure release APK available (temp) + ksud/libadbroot
bash "$ROOT/scripts/fetch-resukisu-prebuilt.sh"

# Need upstream Manager APK as transform input — fetch if not cached
SRC_APK="$PRE/.cache/ReSukiSU-upstream.apk"
mkdir -p "$PRE/.cache"
if [[ ! -f "$SRC_APK" || "${FORCE_FETCH:-0}" == "1" ]]; then
  API="$(gh api "repos/$REPO/releases/tags/$TAG")"
  APK_URL="$(printf '%s' "$API" | python3 -c 'import json,sys
j=json.load(sys.stdin)
cands=[a for a in j["assets"] if a["name"].endswith("arm64-v8a-release.apk")]
if not cands:
  cands=[a for a in j["assets"] if a["name"].endswith("universal-release.apk")]
print(cands[0]["browser_download_url"])')"
  curl -fsSL --retry 3 -o "$SRC_APK" "$APK_URL"
fi

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

echo "[plasma-manager] apktool decode..."
java -jar "$APKTOOL_JAR" d -f -o "$WORK/src" "$SRC_APK" >/dev/null

echo "[plasma-manager] strip launcher + patch manifest (keep Java/JNI package ${JAVA_PKG})..."
# Do NOT rename smali/dex — libkernelsu.so JNI is registered for com.resukisu.resukisu.Natives.

if [[ -f "$WORK/src/apktool.yml" ]]; then
  sed -i -e "s/renameManifestPackage:.*/renameManifestPackage: ${PKG_NEW}/" \
         -e "s/^  renameManifestPackage:.*/  renameManifestPackage: ${PKG_NEW}/" \
         "$WORK/src/apktool.yml" || true
fi

MANIFEST="$WORK/src/AndroidManifest.xml"
python3 - "$MANIFEST" "$PKG_NEW" "$JAVA_PKG" <<'PY'
from pathlib import Path
import re, sys
p = Path(sys.argv[1])
install_pkg = sys.argv[2]
java_pkg = sys.argv[3]
text = p.read_text(encoding="utf-8")
text = re.sub(r'(<manifest\b[^>]*\spackage=")([^"]*)(")', rf'\1{install_pkg}\3', text, count=1)
text = re.sub(
    r'\s*<category android:name="android\.intent\.category\.LAUNCHER"\s*/>\s*',
    '\n',
    text,
)
text = re.sub(r'\s*android:zygotePreloadName="[^"]*"\s*', ' ', text)
text = text.replace(
    'android:name=".ui.MainActivityAlias"',
    'android:name=".ui.MainActivityAlias" android:enabled="false"', 1)
text = text.replace(
    'android:enabled="false" android:enabled="false"', 'android:enabled="false"')
# Install as settings.manager but classes stay in com.resukisu.resukisu (JNI).
text = re.sub(
    r'android:name="\.([^"]+)"',
    lambda m: f'android:name="{java_pkg}.{m.group(1)}"',
    text,
)
p.write_text(text, encoding="utf-8")
print(f"[plasma-manager] manifest install_pkg={install_pkg} java_pkg={java_pkg}")
PY

# Bland system-like label (EN + ZH if present)
for vals in "$WORK/src/res/values/strings.xml" "$WORK/src/res/values-zh-rCN/strings.xml" "$WORK/src/res/values-zh/strings.xml"; do
  [[ -f "$vals" ]] || continue
  sed -i -E 's/(<string name="app_name">)[^<]+(<\/string>)/\1Root Manager\2/' "$vals" || true
done
# zh more natural
[[ -f "$WORK/src/res/values-zh-rCN/strings.xml" ]] && \
  sed -i -E 's/(<string name="app_name">)[^<]+(<\/string>)/\1Root 管理器\2/' "$WORK/src/res/values-zh-rCN/strings.xml" || true

echo "[plasma-manager] apktool build..."
java -jar "$APKTOOL_JAR" b "$WORK/src" -o "$WORK/unsigned.apk" >/dev/null

python3 "$ROOT/vendor/auroraos/sukisu/patches/patch_resukisu_dex_minimal_kernel.py" \
  "$WORK/unsigned.apk"

echo "[plasma-manager] store JNI libs uncompressed (presigned APK requirement)..."
python3 - "$WORK/unsigned.apk" "$WORK/packed.apk" <<'PY'
import sys
import zipfile
from pathlib import Path

src, dst = Path(sys.argv[1]), Path(sys.argv[2])
with zipfile.ZipFile(src, "r") as zin, zipfile.ZipFile(dst, "w") as zout:
    for info in zin.infolist():
        data = zin.read(info.filename)
        if info.filename.startswith("lib/") and info.filename.endswith(".so"):
            out = zipfile.ZipInfo(filename=info.filename, date_time=info.date_time)
            out.compress_type = zipfile.ZIP_STORED
            out.external_attr = info.external_attr
            out.create_system = info.create_system
            out.flag_bits = info.flag_bits
            zout.writestr(out, data, compress_type=zipfile.ZIP_STORED)
        else:
            zout.writestr(info, data)
PY

APKSIGNER_BIN="${APKSIGNER_BIN:-$ROOT/source/out/host/linux-x86/bin/apksigner}"
HOST_LIB64="$ROOT/source/out/host/linux-x86/lib64"

echo "[plasma-manager] sign + align..."
# zipalign BEFORE signing (aligning after strips v2/v3 block); -p page-aligns STORED .so
if [[ -x "$ZIPALIGN" ]]; then
  "$ZIPALIGN" -f -p 4 "$WORK/packed.apk" "$WORK/aligned.apk"
else
  cp -a "$WORK/packed.apk" "$WORK/aligned.apk"
fi

APKSIGNER_BIN="${APKSIGNER_BIN:-$ROOT/source/out/host/linux-x86/bin/apksigner}"
HOST_LIB64="$ROOT/source/out/host/linux-x86/lib64"

if [[ -x "$APKSIGNER_BIN" ]]; then
  openssl pkcs8 -inform DER -nocrypt -in "$KEYS/aurora_manager.pk8" -out "$WORK/key.pem"
  openssl pkcs12 -export \
    -in "$KEYS/aurora_manager.x509.pem" -inkey "$WORK/key.pem" \
    -out "$WORK/plasma.p12" -name plasma -password pass:plasma
  # KernelSU apk_sign rejects APKs with v1/v3 blocks when v2 is present.
  "$APKSIGNER_BIN" sign \
    --ks "$WORK/plasma.p12" --ks-pass pass:plasma --ks-key-alias plasma \
    --v1-signing-enabled false \
    --v2-signing-enabled true \
    --v3-signing-enabled false \
    --in "$WORK/aligned.apk" --out "$PRE/ReSukiSU.apk"
else
  if [[ ! -f "$SIGNAPK_JAR" ]]; then
    echo "[plasma-manager] missing apksigner and signapk.jar" >&2
    exit 1
  fi
  export LD_LIBRARY_PATH="${HOST_LIB64}:${LD_LIBRARY_PATH:-}"
  java -jar "$SIGNAPK_JAR" \
    "$KEYS/aurora_manager.x509.pem" "$KEYS/aurora_manager.pk8" \
    "$WORK/aligned.apk" "$PRE/ReSukiSU.apk"
fi

# Record meta for Settings / docs
cat > "$PRE/MANAGER.meta" <<EOF
package=${PKG_NEW}
activity=${ACTIVITY}
upstream_tag=${TAG}
EOF

# versionCode for kernel KSU_VERSION alignment (see patch_resukisu_manager_version.py)
if [[ -x "$AAPT2" ]]; then
  "$AAPT2" dump badging "$PRE/ReSukiSU.apk" 2>/dev/null \
    | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" | head -1 > "$PRE/manager_version_code" || true
fi

# Compute KernelSU EXPECTED_SIZE / EXPECTED_HASH from signed APK
python3 - "$PRE/ReSukiSU.apk" "$PRE/manager_sign.inc" <<'PY'
import hashlib, struct, sys
from pathlib import Path

def get_sign(apk: Path):
    data = apk.read_bytes()
    # EOCD
    eocd = data.rfind(b"PK\x05\x06")
    if eocd < 0:
        raise SystemExit("EOCD not found")
    cd_size = struct.unpack_from("<I", data, eocd + 12)[0]
    cd_off = struct.unpack_from("<I", data, eocd + 16)[0]
    # APK Sig Block is immediately before CD
    # footer: size(8) + magic(16) ; size matches leading size
    magic = b"APK Sig Block 42"
    footer = cd_off - 24
    if data[footer + 8 : footer + 24] != magic:
        raise SystemExit("APK Signing Block magic not found")
    block_size = struct.unpack_from("<Q", data, footer)[0]
    block_start = cd_off - block_size - 8
    # pairs start after first size field
    pos = block_start + 8
    end = footer
    while pos < end:
        seq_len = struct.unpack_from("<Q", data, pos)[0]
        pos += 8
        if pos + seq_len > end + 8:
            break
        pair_id = struct.unpack_from("<I", data, pos)[0]
        if pair_id == 0x7109871A:  # APK Signature Scheme v2
            p = pos + 4
            # signer-sequence length, signer length, signed-data length
            struct.unpack_from("<I", data, p)[0]; p += 4
            struct.unpack_from("<I", data, p)[0]; p += 4
            struct.unpack_from("<I", data, p)[0]; p += 4
            digests_len = struct.unpack_from("<I", data, p)[0]; p += 4 + digests_len
            struct.unpack_from("<I", data, p)[0]; p += 4  # certs length
            cert_len = struct.unpack_from("<I", data, p)[0]; p += 4
            cert = data[p : p + cert_len]
            return cert_len, hashlib.sha256(cert).hexdigest()
        pos += seq_len
    raise SystemExit("v2 signer not found (v3-only APK?)")

apk = Path(sys.argv[1])
out = Path(sys.argv[2])
size, hh = get_sign(apk)
out.write_text(
    f"// Auto-generated by prepare-aurora-resukisu-manager.sh\n"
    f"#define EXPECTED_SIZE_PLASMA 0x{size:x}\n"
    f'#define EXPECTED_HASH_PLASMA "{hh}"\n',
    encoding="utf-8",
)
print(f"[plasma-manager] EXPECTED_SIZE=0x{size:x}")
print(f"[plasma-manager] EXPECTED_HASH={hh}")
PY

if [[ -x "$AAPT2" ]]; then
  "$AAPT2" dump badging "$PRE/ReSukiSU.apk" | head -5
fi

echo "[plasma-manager] -> $PRE/ReSukiSU.apk"
echo "[plasma-manager] package=$PKG_NEW activity=$ACTIVITY"
echo "[plasma-manager] sign stub -> $PRE/manager_sign.inc"
