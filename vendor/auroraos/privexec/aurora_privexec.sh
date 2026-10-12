#!/system/bin/sh
# AuroraOS: start privexec as the calling uid (shell or root, still u:r:shell:s0).
if [ "$(getprop persist.sys.privexec.pause)" = "1" ]; then
  exit 0
fi

# Seed Shizuku grant for InstallerX on first boot only.
# `settings get` prints "null" when the secure setting was never written.
# Explicit [] means the user revoked every package — do not re-seed.
GRANTED="$(settings get --user 0 secure aurora_privexec_granted 2>/dev/null || true)"
if [ -z "$GRANTED" ] || [ "$GRANTED" = "null" ]; then
  settings put --user 0 secure aurora_privexec_granted '["com.rosan.installer.x.revived"]'
fi

# AuroraOS: KernelSU grant pending — kick init-domain grant (not shell).
PENDING="$(settings get --user 0 system aurora_ksu_grant_pending 2>/dev/null || true)"
PENDING="$(printf '%s' "$PENDING" | tr -d '\r')"
if [ "$PENDING" = "1" ]; then
  settings put --user 0 system aurora_ksu_grant_pending 0 >/dev/null 2>&1 || true
  TOKEN="$(date +%s 2>/dev/null || echo 1)"
  setprop debug.aurora.ksu.grant.run "privexec_${TOKEN}" 2>/dev/null || true
fi

APK=""
# Hidden package (SystemUI setApplicationHiddenSettingAsUser) makes `pm path` empty.
# Prefer the system APK so boot does not depend on PackageManager seeing the package.
for p in \
  /system/app/AuroraPrivexec/AuroraPrivexec.apk \
  /system_ext/app/AuroraPrivexec/AuroraPrivexec.apk \
  /product/app/AuroraPrivexec/AuroraPrivexec.apk; do
  if [ -f "$p" ]; then
    APK="$p"
    break
  fi
done
# Optional updated /data copy if the package is visible (adb install -r).
PM_PATH="$(pm path org.auroraos.privexec 2>/dev/null || true)"
if [ -n "$PM_PATH" ]; then
  DATA_APK="$(echo "$PM_PATH" | sed -n 's/^package://p' | grep '^/data/' | head -1)"
  if [ -n "$DATA_APK" ] && [ -f "$DATA_APK" ]; then
    APK="$DATA_APK"
  fi
fi
if [ -z "$APK" ]; then
  log -t AuroraPrivexec "apk missing, retry"
  sleep 5
  exit 1
fi

export CLASSPATH="$APK"
exec /system/bin/app_process /system/bin --nice-name=aurora_privexec \
  org.auroraos.privexec.server.PrivexecService
