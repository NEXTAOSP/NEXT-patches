#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Build the standalone host receiver for common desktop targets.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
HOST="$ROOT/vendor/auroraos/autobackup/host"
GO="${GO:-$ROOT/source/prebuilts/go/linux-x86/bin/go}"
OUT="${OUT:-$ROOT/out/autobackup}"

if [[ ! -x "$GO" ]]; then
    if command -v go >/dev/null 2>&1; then
        GO="$(command -v go)"
    else
        echo "Go toolchain not found (expected $ROOT/source/prebuilts/go/linux-x86/bin/go)" >&2
        exit 1
    fi
fi

mkdir -p "$OUT"
cd "$HOST"
"$GO" test ./...
"$GO" vet ./...

build() {
    local goos="$1" goarch="$2" name="$3"
    echo "building $name"
    CGO_ENABLED=0 GOOS="$goos" GOARCH="$goarch" "$GO" build -trimpath -ldflags='-s -w' \
        -o "$OUT/$name" .
}

build linux amd64 aurora-backup-host-linux-amd64
build linux arm64 aurora-backup-host-linux-arm64
build windows amd64 aurora-backup-host-windows-amd64.exe
build darwin arm64 aurora-backup-host-darwin-arm64

echo "artifacts in $OUT"
ls -lh "$OUT"
