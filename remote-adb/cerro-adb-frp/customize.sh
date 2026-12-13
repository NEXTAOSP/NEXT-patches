#!/system/bin/sh
SKIPMOUNT=true
ui_print "- Cerro ADB FRP (Sakura) — tunnel 29890307, adb 1027"
set_perm_recursive "$MODPATH/bin" 0 0 0755 0755
set_perm "$MODPATH/bin/frpc" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/boot-completed.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
if [ ! -f /data/adb/cerro-adb-frp.conf ]; then
  cat > /data/adb/cerro-adb-frp.conf <<'CONF'
SAKURA_TOKEN=b5hmob61u66aifd9xekrcaaxo0ja0f10
TUNNEL_ID=29890307
ADB_PORT=1027
PUBLIC_HOST=frp-fit.com
PUBLIC_PORT=17090
CONF
  chmod 600 /data/adb/cerro-adb-frp.conf
  ui_print "- Wrote /data/adb/cerro-adb-frp.conf"
fi
