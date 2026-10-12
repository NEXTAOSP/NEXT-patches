#!/usr/bin/env bash
# Exclusive bacon guard for Alphadroid packaging.
# Keeps Alpha features enabled; only blocks parallel soong jobs on the same tree.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LOCK=/tmp/plasma-build-owner.lock
EXITFILE=/tmp/alpha-build.exit
LOG="$ROOT/logs/build-alphadroid-live.log"
GUARD_LOG="$ROOT/logs/alphadroid-guard.log"
mkdir -p "$ROOT/logs"
: >"$LOG"
: >"$GUARD_LOG"
rm -f "$EXITFILE"
echo "alphadroid-bacon $(date -Iseconds) guardian=$$" >"$LOCK"
echo $$ >/tmp/alpha-build.pid

kill_competitors() {
  local p cmd
  while read -r p cmd; do
    [[ -z "${p:-}" ]] && continue
    # Never kill this guard / our bacon wrapper by pid match below
    [[ "$p" == "$$" ]] && continue
    case "$cmd" in
      *guard-alphadroid-bacon.sh*|*alphadroid-bacon*)
        continue
        ;;
      # Only kill active Nothing-interrupt *builds*, not idle waiters whose
      # script path happens to contain "aurora_nothing".
      *mka\ aurora_nothing*|*soong_ui*aurora_nothing*|*AuroraNothingLauncher/Android.bp*)
        echo "$(date -Iseconds) kill pid=$p cmd=${cmd:0:160}" >>"$GUARD_LOG"
        kill -9 "$p" 2>/dev/null || true
        ;;
      *build-nos-interrupt-launcher.sh*|*build-aurora-nothing-interrupt-launcher.sh*)
        # Allow waiters; kill only if they already hold soong_ui (caught above)
        ;;
      *pnl-env*)
        echo "$(date -Iseconds) kill pid=$p cmd=${cmd:0:160}" >>"$GUARD_LOG"
        kill -9 "$p" 2>/dev/null || true
        ;;
      *soong_ui\ --build-mode*)
        case "$cmd" in
          *\ bacon\ *|*\ bacon)
            ;;
          *)
            echo "$(date -Iseconds) kill foreign soong_ui pid=$p cmd=${cmd:0:160}" >>"$GUARD_LOG"
            kill -9 "$p" 2>/dev/null || true
            ;;
        esac
        ;;
    esac
  done < <(ps -eo pid=,args=)

  # Do not wipe packages mid-soong_build — that changes globs and forces full reanalyze.
  if [[ -d "$ROOT/source/packages/apps/AuroraNothingLauncher" ]] \
    && ! pgrep -x soong_build >/dev/null 2>&1; then
    echo "$(date -Iseconds) wipe AuroraNothingLauncher between soong phases" >>"$GUARD_LOG"
    rm -rf "$ROOT/source/packages/apps/AuroraNothingLauncher"
  fi
}

rm -rf "$ROOT/source/packages/apps/AuroraNothingLauncher"
rm -f "$ROOT/source/out/.lock"

(
  while [[ -f "$LOCK" ]] && grep -q alphadroid-bacon "$LOCK" 2>/dev/null; do
    kill_competitors
    # keep lock fresh so other agents can see owner
    echo "alphadroid-bacon $(date -Iseconds) guardian=$$ alive" >"$LOCK"
    sleep 5
  done
) &
GUARD_BG=$!
echo "$GUARD_BG" >/tmp/alpha-guard.pid

cd "$ROOT"
export SKIP_APPLY=1
export JOBS="${JOBS:-6}"
export USE_CCACHE="${USE_CCACHE:-0}"
# Lower Go GC target so soong_build peaks fit in ~30G host RAM with vendor/addons.
export GOGC="${GOGC:-40}"
export GOMEMLIMIT="${GOMEMLIMIT:-12GiB}"
echo "START $(date -Iseconds) JOBS=$JOBS GOGC=$GOGC GOMEMLIMIT=$GOMEMLIMIT" | tee -a "$LOG"
set +e
bash scripts/build-cerro.sh va >>"$LOG" 2>&1
ec=$?
set -e
echo "END $(date -Iseconds) exit=$ec" | tee -a "$LOG"
echo "$ec" >"$EXITFILE"
rm -f "$LOCK"
kill "$GUARD_BG" 2>/dev/null || true
wait "$GUARD_BG" 2>/dev/null || true
exit "$ec"
