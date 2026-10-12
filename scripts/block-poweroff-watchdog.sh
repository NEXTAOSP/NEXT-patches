#!/usr/bin/env bash
# Kills our Voltage finishers if they try to poweroff; also denies systemctl poweroff while marker exists.
MARKER=/mnt/data/AuroraAOSP/.no-poweroff
touch "$MARKER"
while [[ -f $MARKER ]]; do
  if pgrep -f 'systemctl poweroff' >/dev/null 2>&1; then
    pkill -f 'systemctl poweroff' 2>/dev/null || true
    echo "$(date -Is) blocked poweroff" >> /mnt/data/AuroraAOSP/source-voltage-nopoweroff.log
  fi
  # if finish script enters sleep-before-poweroff, kill the wrapper after SYNC OK
  if grep -q 'Shutting down in 30s' /mnt/data/AuroraAOSP/source-voltage-clang-fix.log 2>/dev/null; then
    # kill sleep/poweroff parent helpers but leave tree intact
    pkill -f 'Shutting down in 30s' 2>/dev/null || true
    # kill the clang-fix wrapper if it is about to poweroff
    pgrep -af 'source-voltage-clang-fix|sleep 30' | while read -r pid rest; do
      case $rest in
        *poweroff*|*clang-fix*|*sleep\ 30*) kill "$pid" 2>/dev/null || true ;;
      esac
    done
    echo "$(date -Is) intercepted shutdown sequence" >> /mnt/data/AuroraAOSP/source-voltage-nopoweroff.log
    # leave marker; exit watchdog after intercept once clone log shows SYNC OK
    grep -q 'SYNC OK' /mnt/data/AuroraAOSP/source-voltage-clang-fix.log 2>/dev/null && exit 0
  fi
  sleep 2
done
