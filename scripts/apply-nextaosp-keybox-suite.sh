#!/usr/bin/env bash
# Applies the full NEXTAOSP Keybox Suite (Tracks 1, 2, and 3) onto a VoltageOS 6.4 / Android 17 tree.
# Usage: bash scripts/apply-nextaosp-keybox-suite.sh <aosp_root>
set -euo pipefail

if [ "$#" -lt 1 ]; then
  echo "Usage: $0 <aosp_root>" >&2
  exit 1
fi

AOSP_ROOT="$(cd "$1" && pwd)"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PATCH_DIR="$REPO_ROOT/patches/nextaosp/keybox"

EVO_FWB_COMMIT="d3ccb6a8c8d0e60030c4e0b872d4e9b4aae28b47"
EVO_RAW_BASE="https://raw.githubusercontent.com/Evolution-X/frameworks_base/${EVO_FWB_COMMIT}"

fetch_verified() {
  local rel_path="$1"
  local expected_sha="$2"
  local dst="$AOSP_ROOT/frameworks/base/$rel_path"
  mkdir -p "$(dirname "$dst")"
  curl -fsSL "$EVO_RAW_BASE/$rel_path" -o "$dst"
  local actual_sha
  actual_sha="$(sha256sum "$dst" | awk '{print $1}')"
  if [ "$actual_sha" != "$expected_sha" ]; then
    echo "SHA-256 mismatch for $rel_path: expected $expected_sha, got $actual_sha" >&2
    exit 1
  fi
}

echo "[1/6] Applying system/security native keystore2 certificate post-processor patches..."
git -C "$AOSP_ROOT/system/security" apply \
  "$PATCH_DIR/0003a-system-security-keystore2-postprocessor-fallback.patch" \
  "$PATCH_DIR/0003b-system-security-keystore2-keep-keymint-error.patch" \
  "$PATCH_DIR/0003c-system-security-keystore2-rkp-timing-sidechannel.patch" \
  "$PATCH_DIR/0003d-system-security-keystore2-broken-tee-sw-fallback.patch"

echo "[2/6] Allowing keystore2 visibility on external/rust/crates/openssl:libopenssl..."
python3 - "$AOSP_ROOT/external/rust/crates/openssl/Android.bp" << 'PYEOF'
import pathlib, re, sys

bp_path = pathlib.Path(sys.argv[1])
if not bp_path.is_file():
    raise SystemExit(f"Missing {bp_path}")

content = bp_path.read_text(encoding="utf-8")
if (
    '"//system/security/keystore2"' in content
    or '"//system/security/keystore2:__subpackages__"' in content
    or '"//visibility:public"' in content
):
    print("  libopenssl visibility already allows //system/security/keystore2")
    raise SystemExit(0)

def find_libopenssl_block(text: str):
    for m in re.finditer(r'\brust_library\s*\{', text):
        start = m.start()
        depth = 0
        i = m.end() - 1
        while i < len(text):
            ch = text[i]
            if ch == '{':
                depth += 1
            elif ch == '}':
                depth -= 1
                if depth == 0:
                    block = text[start:i + 1]
                    if re.search(r'\bname\s*:\s*"libopenssl"', block):
                        return start, i + 1, block
                    break
            i += 1
    return None

updated = None
blk = find_libopenssl_block(content)
if blk is not None:
    s, e, block = blk
    if re.search(r'\bvisibility\s*:\s*\[', block):
        new_block = re.sub(
            r'(\bvisibility\s*:\s*\[\s*)',
            r'\1"//system/security/keystore2",\n        ',
            block,
            count=1,
        )
        updated = content[:s] + new_block + content[e:]

if updated is None and re.search(r'\bdefault_visibility\s*:\s*\[', content):
    updated = re.sub(
        r'(\bdefault_visibility\s*:\s*\[\s*)',
        r'\1"//system/security/keystore2",\n        ',
        content,
        count=1,
    )

if updated is None and blk is not None:
    s, e, block = blk
    new_block = re.sub(
        r'(\bname\s*:\s*"libopenssl"\s*,)',
        r'\1\n    visibility: ["//system/security/keystore2"],',
        block,
        count=1,
    )
    updated = content[:s] + new_block + content[e:]

if updated is None:
    raise SystemExit(f"Could not locate libopenssl visibility block in {bp_path}")

bp_path.write_text(updated, encoding="utf-8")
print(f"  Updated {bp_path} to grant visibility to //system/security/keystore2")
PYEOF

echo "[3/6] Applying device/voltage/sepolicy TrickyStore CertProcessor rules..."
git -C "$AOSP_ROOT/device/voltage/sepolicy" apply \
  "$PATCH_DIR/0004-sepolicy-trickystore-cert-processor.patch"

echo "[4/6] Syncing pinned Evolution-X/crDroid TrickyStore & Duck RKP Java sources (${EVO_FWB_COMMIT:0:10})..."
fetch_verified "core/java/android/security/trickystore/AttestationUtils.java"     "e50c8505e14590d93848270b6d89106755da0504484e4df5ab61c8cbfc6db6b4"
fetch_verified "core/java/android/security/trickystore/CertProcessorService.java" "acd7d2a553523c235b27dbe538eaf525dfcbebed8c085c8a890a8c3d4ef35141"
fetch_verified "core/java/android/security/trickystore/CertificateGenerator.java" "404d439f1dffd71ed9a042ebaee5ef0bd8fc68e019f3124ed1a2c40480ec50f7"
fetch_verified "core/java/android/security/trickystore/CertificateHacker.java"    "7d3d55a6f6431251c043805601eb94761a21dc3a030c5a438f392b5d2770cc3f"
fetch_verified "core/java/android/security/trickystore/KeyBoxManager.java"        "559d768fa67798e342f9ab0875eeff0cfa4bedf6ee6511aa2aa977b0b92524d9"
fetch_verified "core/java/android/security/trickystore/TrickyStoreService.java"   "5f1eab19e88c0232e468a0f5acb00d5e35701b433c44d670af6c3213ef8c179e"

fetch_verified "services/core/java/com/android/server/security/rkp/DuckRkpCbor.java"         "0f3cf81ac0973ba983eaf679d8044b4c0c20e6410d7b7756a60da279b28a9abc"
fetch_verified "services/core/java/com/android/server/security/rkp/DuckRkpCertificates.java" "a06a4f4e0b47d8639df5057dea3013f15c0fbee149b82b280eaa679b5f9a8164"
fetch_verified "services/core/java/com/android/server/security/rkp/DuckRkpDiagnostics.java"  "49143205942a5e7aa5466f110aa30e825637f218d25d8029331dd540af900904"
fetch_verified "services/core/java/com/android/server/security/rkp/DuckRkpManager.java"      "cf59ab896e5d4c01b1b5e8f5d40bacbb1bfcf469e42dd517af72a0f4ebddd5da"
fetch_verified "services/core/java/com/android/server/security/rkp/DuckRkpRevocation.java"   "11586e59b622060bba64c5ca7221da1941092a131f7ecd74798a514881aefaa5"
fetch_verified "services/core/java/com/android/server/security/rkp/DuckRkpV1.java"           "15b4f5f878fe6063aa062aaa97c313e83325da0cb02e73aa4341f040324e360d"

echo "[5/6] Applying frameworks/base community auto-update + CertProcessor & Duck RKP wiring..."
git -C "$AOSP_ROOT/frameworks/base" apply \
  "$PATCH_DIR/0001-frameworks-base-keybox-auto-update-service.patch" \
  "$PATCH_DIR/0005-frameworks-base-certprocessor-and-duck-rkp-wiring.patch"

echo "[6/6] Applying Powerhub community keybox + Duck RKP UI patches..."
git -C "$AOSP_ROOT/packages/apps/Powerhub" apply \
  "$PATCH_DIR/0002-powerhub-community-keybox-and-auto-update-ui.patch" \
  "$PATCH_DIR/0006-powerhub-duck-rkp-local-keybox-ui.patch"

echo "Done! All NEXTAOSP Keybox Suite patches (Tracks 1, 2, 3) applied cleanly."
