#!/system/bin/sh
# PlasmaOS: start privexec server as the calling uid (init sets user shell).
if [ "$(getprop persist.sys.privexec.pause)" = "1" ]; then
  exit 0
fi

APK=""
for p in \
  /system/app/PlasmaPrivexec/PlasmaPrivexec.apk \
  /system_ext/app/PlasmaPrivexec/PlasmaPrivexec.apk \
  /product/app/PlasmaPrivexec/PlasmaPrivexec.apk; do
  if [ -f "$p" ]; then
    APK="$p"
    break
  fi
done
if [ -z "$APK" ]; then
  log -t PlasmaPrivexec "apk missing, retry"
  sleep 5
  exit 1
fi

export CLASSPATH="$APK"
exec /system/bin/app_process /system/bin --nice-name=plasma_privexec \
  org.plasmaos.privexec.server.PrivexecService
