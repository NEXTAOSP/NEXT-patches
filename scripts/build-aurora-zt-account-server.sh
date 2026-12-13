#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Build the single-port Aurora ZeroTier Account server for common hosts.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SERVER="$ROOT/vendor/auroraos/zt-account/server"
GO="${GO:-$ROOT/source/prebuilts/go/linux-x86/bin/go}"
OUT="${OUT:-$ROOT/out/zt-account}"

if [[ ! -x "$GO" ]]; then
    if command -v go >/dev/null 2>&1; then
        GO="$(command -v go)"
    else
        echo "Go toolchain not found (expected $ROOT/source/prebuilts/go/linux-x86/bin/go)" >&2
        exit 1
    fi
fi

# The bundled toolchain reads a shared module/export cache. Keep caches inside
# the workspace when the default cache is not writable.
export GOCACHE="${GOCACHE:-$ROOT/.work/gocache-zt-account}"
export GOTMPDIR="${GOTMPDIR:-$ROOT/.work/tmp}"
mkdir -p "$GOCACHE" "$GOTMPDIR" "$OUT"

cd "$SERVER"
"$GO" test ./...
"$GO" vet ./...
node --check web/envelope.mjs
node --check web/app.mjs
node web_test.mjs

build() {
    local goos="$1" goarch="$2" name="$3"
    echo "building $name"
    CGO_ENABLED=0 GOOS="$goos" GOARCH="$goarch" \
        "$GO" build -trimpath -ldflags='-s -w' -o "$OUT/$name" .
}

build linux amd64 aurora-zt-account-linux-amd64
build linux arm64 aurora-zt-account-linux-arm64
build windows amd64 aurora-zt-account-windows-amd64.exe
build darwin arm64 aurora-zt-account-darwin-arm64

echo "artifacts in $OUT"
ls -lh "$OUT"
