#!/system/bin/sh
MODDIR=${0%/*}
sleep 10
sh "$MODDIR/bin/adb-frp.sh" start
