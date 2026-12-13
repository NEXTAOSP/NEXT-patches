#!/system/bin/sh
MODDIR=${0%/*}
sh "$MODDIR/bin/adb-frp.sh" status
