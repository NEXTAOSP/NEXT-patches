#!/system/bin/sh
# Sakura FRP -> wireless ADB for cerro (Android host)
MODDIR="${0%/*}/.."
CONF="/data/adb/cerro-adb-frp.conf"
LOG="/data/local/tmp/cerro-adb-frp.log"
FRPC="$MODDIR/bin/frpc"
PIDFILE="/data/local/tmp/cerro-adb-frp.pid"

log() { echo "[cerro-adb-frp] $(date '+%F %T') $*" >> "$LOG"; }

load_conf() {
    [ -f "$CONF" ] || { log "missing $CONF"; return 1; }
    . "$CONF"
    ADB_PORT="${ADB_PORT:-1027}"
    [ -n "$SAKURA_TOKEN" ] && [ -n "$TUNNEL_ID" ] || {
        log "SAKURA_TOKEN/TUNNEL_ID empty"; return 1
    }
    return 0
}

is_running() {
    if [ -f "$PIDFILE" ]; then
        pid=$(cat "$PIDFILE" 2>/dev/null)
        if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then
            tr '\0' ' ' < /proc/"$pid"/cmdline 2>/dev/null | grep -q "$FRPC" && return 0
        fi
    fi
    pgrep -f "$FRPC" >/dev/null 2>&1
}

start_frp() {
    load_conf || return 1
    [ -x "$FRPC" ] || chmod 755 "$FRPC" 2>/dev/null
    [ -x "$FRPC" ] || { log "missing frpc"; return 1; }
    is_running && { log "already running"; return 0; }

    settings put global development_settings_enabled 1 2>/dev/null
    settings put global adb_enabled 1 2>/dev/null
    settings put global adb_wifi_enabled 0 2>/dev/null
    setprop service.adb.tcp.port "$ADB_PORT"
    setprop persist.adb.tcp.port "$ADB_PORT"
    setprop ctl.restart adbd
    sleep 2

    i=0
    while [ $i -lt 30 ]; do
        ss -tln 2>/dev/null | grep -q ":$ADB_PORT " && break
        # 1027 = 0x403 in /proc/net/tcp
        grep -q ':0403 ' /proc/net/tcp 2>/dev/null && break
        i=$((i+1)); sleep 1
    done

    log "starting frpc tunnel $TUNNEL_ID adb:$ADB_PORT"
    env -u http_proxy -u https_proxy -u HTTP_PROXY -u HTTPS_PROXY -u ALL_PROXY -u all_proxy \
        "$FRPC" --disable_log_color -n -f "${SAKURA_TOKEN}:${TUNNEL_ID}" >>"$LOG" 2>&1 &
    echo $! > "$PIDFILE"
    sleep 3
    if is_running; then
        log "started pid=$(cat "$PIDFILE") endpoint=${PUBLIC_HOST:-?}:${PUBLIC_PORT:-?}"
        return 0
    fi
    log "start failed; see log"; return 1
}

stop_frp() {
    if [ -f "$PIDFILE" ]; then
        pid=$(cat "$PIDFILE" 2>/dev/null); [ -n "$pid" ] && kill "$pid" 2>/dev/null
        rm -f "$PIDFILE"
    fi
    pkill -f "$FRPC" 2>/dev/null
    log "stopped"
}

case "${1:-start}" in
    start) start_frp ;;
    stop) stop_frp ;;
    restart) stop_frp; sleep 1; start_frp ;;
    status) . "$CONF" 2>/dev/null; UP=0; is_running && UP=1; ADB=0; ss -tln 2>/dev/null | grep -q ":$ADB_PORT " && ADB=1; printf '{"adb_up":%s,"frp_up":%s,"host":"%s","port":"%s","tunnel_id":"%s","adb_port":"%s"}\n' "$ADB" "$UP" "${PUBLIC_HOST:-}" "${PUBLIC_PORT:-}" "${TUNNEL_ID:-}" "${ADB_PORT:-}" ;;
    *) echo "usage: $0 {start|stop|restart|status}"; exit 1 ;;
esac
