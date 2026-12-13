#!/system/bin/sh
MODDIR=${0%/*}
sleep 45
sh "$MODDIR/bin/adb-frp.sh" start
