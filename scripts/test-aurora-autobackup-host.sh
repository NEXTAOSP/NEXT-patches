#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# End-to-end smoke test for the standalone Aurora Backup host over TLS.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BIN="$ROOT/out/autobackup/aurora-backup-host-linux-amd64"
WORK="$(mktemp -d /tmp/aurora-backup-test.XXXXXX)"
PORT="${PORT:-$((18000 + RANDOM % 2000))}"
VAULT="$WORK/vault"
RESTORE="$WORK/restore"
SERVER_PID=""

cleanup() {
    if [[ -n "$SERVER_PID" ]]; then
        kill "$SERVER_PID" 2>/dev/null || true
        wait "$SERVER_PID" 2>/dev/null || true
    fi
    rm -rf "$WORK"
}
trap cleanup EXIT

fail() {
    echo "FAIL: $*" >&2
    exit 1
}

[[ -x "$BIN" ]] || fail "missing $BIN; run scripts/build-aurora-autobackup-host.sh first"

"$BIN" init --root "$VAULT" --bind 127.0.0.1 --port "$PORT" --tls >"$WORK/init.log"
grep -q "Aurora Backup host initialized" "$WORK/init.log" || fail "init output"
TOKEN="$(cat "$VAULT/token")"
[[ -n "$TOKEN" ]] || fail "empty token"
[[ "$(stat -c '%a' "$VAULT/token")" == "600" ]] || fail "token mode"

"$BIN" serve --root "$VAULT" >"$WORK/serve.log" 2>&1 &
SERVER_PID=$!
for _ in $(seq 1 50); do
    if curl -fsS --cacert "$VAULT/cert.pem" "https://127.0.0.1:$PORT/healthz" >/dev/null 2>&1; then
        break
    fi
    sleep 0.1
done
curl -fsS --cacert "$VAULT/cert.pem" "https://127.0.0.1:$PORT/healthz" >/dev/null || fail "server did not start"

BASE="https://127.0.0.1:$PORT"
AUTH=(-H "Authorization: Bearer $TOKEN")
RUN="00112233445566778899aabbccddeeff"
KEY="aaaabbbbccccddddeeeeffff00001111"
SOURCE="0011223344556677"

STATUS="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$VAULT/cert.pem" "$BASE/v1/info")"
[[ "$STATUS" == "401" ]] || fail "unauthenticated info returned $STATUS"
curl -fsS --cacert "$VAULT/cert.pem" "${AUTH[@]}" "$BASE/v1/info" | grep -q '"protocol":1' || fail "info"
curl -fsS --cacert "$VAULT/cert.pem" "${AUTH[@]}" -X PUT -H 'Content-Type: application/json' \
    --data "{\"source\":\"$SOURCE\",\"label\":\"DCIM\",\"device\":\"cerro\",\"started\":1700000000}" \
    "$BASE/v1/runs/$RUN" >/dev/null || fail "create run"
printf 'hello ' | curl -fsS --cacert "$VAULT/cert.pem" "${AUTH[@]}" -X PUT --data-binary @- \
    "$BASE/v1/runs/$RUN/files/$KEY?offset=0&total=11" >/dev/null || fail "first chunk"
printf 'world' | curl -fsS --cacert "$VAULT/cert.pem" "${AUTH[@]}" -X PUT --data-binary @- \
    "$BASE/v1/runs/$RUN/files/$KEY?offset=6&total=11" >/dev/null || fail "second chunk"
curl -fsS --cacert "$VAULT/cert.pem" "${AUTH[@]}" -X POST -H 'Content-Type: application/json' \
    --data "{\"files\":[{\"path\":\"DCIM/a.txt\",\"size\":11,\"mtime\":1700000000000,\"key\":\"$KEY\"}]}" \
    "$BASE/v1/runs/$RUN/commit" >/dev/null || fail "commit"

"$BIN" verify --root "$VAULT" >/dev/null || fail "verify"
"$BIN" restore --root "$VAULT" --run "$RUN" --dest "$RESTORE" >/dev/null || fail "restore"
[[ "$(cat "$RESTORE/DCIM/a.txt")" == "hello world" ]] || fail "restored content"

CONFLICT="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$VAULT/cert.pem" "${AUTH[@]}" \
    -X PUT --data-binary 'x' "$BASE/v1/runs/$RUN/files/$KEY?offset=0&total=11")"
[[ "$CONFLICT" == "409" ]] || fail "committed run accepted a chunk ($CONFLICT)"

echo "PASS: host TLS upload, resume, commit, verify and restore"
