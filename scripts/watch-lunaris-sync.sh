#!/usr/bin/env bash
set -u
ROOT=/mnt/data/AuroraAOSP
# 默认监视 Lunaris 参考树；主线 ASCP 用: SRC=$ROOT/source bash scripts/watch-lunaris-sync.sh
SRC=${SRC:-$ROOT/source-lunaris}
LOG=$SRC/lunaris-init-sync.log
WATCH=$SRC/lunaris-watchdog.log
source "$ROOT/scripts/proxy-env.sh"
export PATH="$HOME/bin:$PATH"
export PYTHONUNBUFFERED=1
git config --global http.proxy http://127.0.0.1:7890
git config --global https.proxy http://127.0.0.1:7890
git config --global http.version HTTP/1.1

is_sync_running() {
  pgrep -f "$SRC/.repo/repo/main.py.*sync" >/dev/null
}

start_sync() {
  echo "[$(date -Iseconds)] starting repo sync" | tee -a "$WATCH"
  cd "$SRC" || exit 1
  nohup env PYTHONUNBUFFERED=1 PATH="$PATH" \
    http_proxy=http://127.0.0.1:7890 https_proxy=http://127.0.0.1:7890 \
    HTTP_PROXY=http://127.0.0.1:7890 HTTPS_PROXY=http://127.0.0.1:7890 \
    stdbuf -oL -eL repo sync -c --no-tags -j4 -v >> "$LOG" 2>&1 &
  echo "[$(date -Iseconds)] pid=$!" >> "$WATCH"
}

echo "[$(date -Iseconds)] watchdog start" >> "$WATCH"
while true; do
  SIZE=$(du -sh "$SRC" 2>/dev/null | awk '{print $1}')
  if is_sync_running; then
    echo "[$(date -Iseconds)] OK size=$SIZE fetches=$(pgrep -c -f 'git fetch' || echo 0)" >> "$WATCH"
  else
    echo "[$(date -Iseconds)] DEAD size=$SIZE — restart" | tee -a "$WATCH"
    # avoid restart loop if proxy down
    if curl -sI --connect-timeout 5 -x http://127.0.0.1:7890 https://github.com >/dev/null; then
      start_sync
    else
      echo "[$(date -Iseconds)] proxy down, wait" >> "$WATCH"
    fi
  fi
  sleep 120
done
