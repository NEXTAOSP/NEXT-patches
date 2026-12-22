#!/usr/bin/env bash
# Ensure the pinned Keybox Suite / Duck RKP Java sources required by the current
# frameworks/base patches exist. Only missing files are fetched (SHA-256 pinned);
# existing files are never overwritten, because NEXTAOSP keeps local edits.
#
# Usage: bash scripts/ensure-keybox-sources.sh [AOSP_ROOT]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
AOSP_ROOT="${1:-${SOURCE_DIR:-$ROOT/source-voltageos}}"
FWB="$AOSP_ROOT/frameworks/base"

EVO_FWB_COMMIT="d3ccb6a8c8d0e60030c4e0b872d4e9b4aae28b47"
EVO_RAW_BASE="https://raw.githubusercontent.com/Evolution-X/frameworks_base/${EVO_FWB_COMMIT}"

[ -d "$FWB" ] || { echo "缺少 frameworks/base：$FWB" >&2; exit 1; }

ENTRIES=(
    "core/java/android/security/trickystore/AttestationUtils.java|e50c8505e14590d93848270b6d89106755da0504484e4df5ab61c8cbfc6db6b4"
    "core/java/android/security/trickystore/CertProcessorService.java|acd7d2a553523c235b27dbe538eaf525dfcbebed8c085c8a890a8c3d4ef35141"
    "core/java/android/security/trickystore/CertificateGenerator.java|404d439f1dffd71ed9a042ebaee5ef0bd8fc68e019f3124ed1a2c40480ec50f7"
    "core/java/android/security/trickystore/CertificateHacker.java|7d3d55a6f6431251c043805601eb94761a21dc3a030c5a438f392b5d2770cc3f"
    "core/java/android/security/trickystore/KeyBoxManager.java|559d768fa67798e342f9ab0875eeff0cfa4bedf6ee6511aa2aa977b0b92524d9"
    "core/java/android/security/trickystore/TrickyStoreService.java|5f1eab19e88c0232e468a0f5acb00d5e35701b433c44d670af6c3213ef8c179e"
    "services/core/java/com/android/server/security/rkp/DuckRkpCbor.java|0f3cf81ac0973ba983eaf679d8044b4c0c20e6410d7b7756a60da279b28a9abc"
    "services/core/java/com/android/server/security/rkp/DuckRkpCertificates.java|a06a4f4e0b47d8639df5057dea3013f15c0fbee149b82b280eaa679b5f9a8164"
    "services/core/java/com/android/server/security/rkp/DuckRkpDiagnostics.java|49143205942a5e7aa5466f110aa30e825637f218d25d8029331dd540af900904"
    "services/core/java/com/android/server/security/rkp/DuckRkpManager.java|cf59ab896e5d4c01b1b5e8f5d40bacbb1bfcf469e42dd517af72a0f4ebddd5da"
    "services/core/java/com/android/server/security/rkp/DuckRkpRevocation.java|11586e59b622060bba64c5ca7221da1941092a131f7ecd74798a514881aefaa5"
    "services/core/java/com/android/server/security/rkp/DuckRkpV1.java|15b4f5f878fe6063aa062aaa97c313e83325da0cb02e73aa4341f040324e360d"
)

# fetch_verified <rel> <sha>
fetch_verified() {
    local rel="$1"
    local expected="$2"
    local dst="$FWB/$rel"
    local tmp
    tmp="$(mktemp "/tmp/keybox-XXXXXX-$(basename "$rel")")"
    if ! curl -fsSL --max-time 120 "$EVO_RAW_BASE/$rel" -o "$tmp"; then
        rm -f "$tmp"
        echo "[keybox] 下载失败：$rel" >&2
        return 1
    fi
    local actual
    actual="$(sha256sum "$tmp" | cut -d' ' -f1)"
    if [ "$actual" != "$expected" ]; then
        rm -f "$tmp"
        echo "[keybox] SHA-256 不匹配：$rel（期望 $expected，实际 $actual）" >&2
        return 1
    fi
    mkdir -p "$(dirname "$dst")"
    cp -f "$tmp" "$dst"
    rm -f "$tmp"
    echo "[keybox] 已补齐 $rel"
}

# Only touch the network when a required file is missing.
for entry in "${ENTRIES[@]}"; do
    rel="${entry%%|*}"
    [ -f "$FWB/$rel" ] || missing=1
done

if [ "${missing:-0}" = 1 ]; then
    # shellcheck source=proxy-env.sh
    source "$ROOT/scripts/proxy-env.sh" 2>/dev/null || true
    for entry in "${ENTRIES[@]}"; do
        rel="${entry%%|*}"
        sha="${entry#*|}"
        [ -f "$FWB/$rel" ] && continue
        fetch_verified "$rel" "$sha"
    done
fi

for entry in "${ENTRIES[@]}"; do
    rel="${entry%%|*}"
    [ -f "$FWB/$rel" ] || { echo "[keybox] 仍缺少 $rel" >&2; exit 1; }
done
echo "[keybox] 依赖源文件完整"
