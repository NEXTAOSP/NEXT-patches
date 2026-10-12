#!/usr/bin/env bash
# Wait for VoltageOS 17 tree to finish syncing, wipe old out, then bacon cerro in-process.
# Intended to run in a long-lived background terminal (bash, not zsh).
# Does NOT power off the machine.
set -e

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"
# shellcheck source=unlimit-build-env.sh
source "$ROOT/scripts/unlimit-build-env.sh" 2>/dev/null || true
export PATH="$HOME/bin:/usr/bin:/bin:$PATH"

SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
OUT_DIR="${OUT_DIR:-/home/rong/AuroraAOSP-out}"
LOG="${LOG:-$ROOT/source-voltage-build.log}"
MARKER="$ROOT/source-voltage-SYNC-OK"
JOBS="${JOBS:-8}"
LUNCH_TARGET="${LUNCH_TARGET:-voltage_cerro-cp2a-userdebug}"

# repo sync may call `git var GIT_COMMITTER_IDENT` — do not require global git config
export GIT_AUTHOR_NAME="${GIT_AUTHOR_NAME:-AuroraAOSP}"
export GIT_AUTHOR_EMAIL="${GIT_AUTHOR_EMAIL:-dev@plasmaaosp.local}"
export GIT_COMMITTER_NAME="${GIT_COMMITTER_NAME:-AuroraAOSP}"
export GIT_COMMITTER_EMAIL="${GIT_COMMITTER_EMAIL:-dev@plasmaaosp.local}"
if [[ -d $SOURCE_DIR/.repo/manifests ]]; then
  git -C "$SOURCE_DIR/.repo/manifests" config user.name "$GIT_COMMITTER_NAME" 2>/dev/null || true
  git -C "$SOURCE_DIR/.repo/manifests" config user.email "$GIT_COMMITTER_EMAIL" 2>/dev/null || true
fi

touch "$ROOT/.no-poweroff"
echo "[voltage-build] $(date -Is) waiting for sync under $SOURCE_DIR" | tee -a "$LOG"

wait_for_tree() {
  local i=0
  while true; do
    i=$((i + 1))
    if [[ -f $MARKER ]]; then
      echo "[voltage-build] marker present" | tee -a "$LOG"
      break
    fi
    # clang clone / repo still running?
    if pgrep -f 'git .*prebuilts/clang/host/linux-x86' >/dev/null 2>&1 \
      || pgrep -f 'repo sync' >/dev/null 2>&1; then
      if (( i % 30 == 0 )); then
        du -sh "$SOURCE_DIR/prebuilts/clang/host/linux-x86" 2>/dev/null | tee -a "$LOG" || true
        df -h /mnt/data | tail -1 | tee -a "$LOG"
      fi
      sleep 20
      continue
    fi
    # No syncers — try to finish ourselves
    if [[ -f $SOURCE_DIR/build/envsetup.sh ]] \
      && grep -q 'android-17.0.0_r1' "$SOURCE_DIR/.repo/manifests/default.xml" 2>/dev/null; then
      echo "[voltage-build] no active syncer; running final repo sync -j4" | tee -a "$LOG"
      set +e
      (
        cd "$SOURCE_DIR"
        repo sync -c --no-tags --optimized-fetch -j4
      ) >>"$LOG" 2>&1
      sync_rc=$?
      if [[ $sync_rc -ne 0 ]]; then
        echo "[voltage-build] final sync failed (rc=$sync_rc); retry -j1" | tee -a "$LOG"
        (
          cd "$SOURCE_DIR"
          repo sync -c --no-tags --optimized-fetch -j1
        ) >>"$LOG" 2>&1
        sync_rc=$?
      fi
      set -e
      # clang must be a real checkout (partial clone often leaves ~MB empty trees)
      clang_mb=$(du -sm "$SOURCE_DIR/prebuilts/clang/host/linux-x86" 2>/dev/null | awk '{print $1}')
      if [[ ! -f $ROOT/source-voltage-CLANG-OK ]] && [[ ${clang_mb:-0} -lt 2000 ]]; then
        echo "[voltage-build] clang tree too small (${clang_mb:-0}MB); waiting for dedicated clone" | tee -a "$LOG"
        sleep 30
        continue
      fi
      if [[ $sync_rc -ne 0 ]]; then
        echo "[voltage-build] sync still failing after clang ready; retry loop" | tee -a "$LOG"
        sleep 30
        continue
      fi
      touch "$MARKER"
      break
    fi
    sleep 20
  done
}

wait_for_tree

echo "[voltage-build] $(date -Is) sync OK — preparing cerro + wipe out" | tee -a "$LOG"

# Local manifests for nubia cerro (same as ASCP Artist tree)
mkdir -p "$SOURCE_DIR/.repo/local_manifests"
# Keep clang out of repo management (manual clone; remove-project deletes path on full sync)
if [[ ! -f $SOURCE_DIR/.repo/local_manifests/zzz-remove-clang.xml ]]; then
  cat >"$SOURCE_DIR/.repo/local_manifests/zzz-remove-clang.xml" <<'EOF'
<?xml version="1.0" encoding="UTF-8"?>
<manifest>
  <remove-project name="platform/prebuilts/clang/host/linux-x86" />
</manifest>
EOF
fi
for mf in cerro.xml slim.xml; do
  for src in \
    "$ROOT/artist-patches/.repo/local_manifests/$mf" \
    "$ROOT/.repo/local_manifests/$mf"
  do
    if [[ -f $src ]]; then
      cp -a "$src" "$SOURCE_DIR/.repo/local_manifests/$mf"
      echo "[voltage-build] local manifest $mf <- $src" | tee -a "$LOG"
      break
    fi
  done
done

(
  cd "$SOURCE_DIR"
  source "$ROOT/scripts/proxy-env.sh"
  repo sync -c --no-tags --optimized-fetch -j4 \
    device/nubia/cerro device/nubia/sm8650-common \
    kernel/nubia/sm8650 kernel/nubia/sm8650-devicetrees kernel/nubia/sm8650-modules \
    vendor/nubia/cerro vendor/nubia/sm8650-common
) >>"$LOG" 2>&1

# remove-project deletes clang on sync — restore if missing/small
clang_mb=$(du -sm "$SOURCE_DIR/prebuilts/clang/host/linux-x86" 2>/dev/null | awk '{print $1}')
if [[ ${clang_mb:-0} -lt 2000 ]]; then
  echo "[voltage-build] restoring clang after device sync (${clang_mb:-0}MB)" | tee -a "$LOG"
  rm -rf "$SOURCE_DIR/prebuilts/clang/host/linux-x86"
  mkdir -p "$SOURCE_DIR/prebuilts/clang/host"
  git -c http.postBuffer=524288000 -c http.version=HTTP/1.1 \
    clone --depth 1 --branch android-17.0.0_r1 \
    https://android.googlesource.com/platform/prebuilts/clang/host/linux-x86 \
    "$SOURCE_DIR/prebuilts/clang/host/linux-x86"
fi

# Product makefile for Voltage
if [[ -d $SOURCE_DIR/device/nubia/cerro ]]; then
  cp -a "$ROOT/devices/nubia/cerro/voltage_cerro.mk" "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk"
  AP="$SOURCE_DIR/device/nubia/cerro/AndroidProducts.mk"
  if [[ -f $AP ]] && ! grep -q 'voltage_cerro.mk' "$AP"; then
    # Append Voltage product without rewriting ASCP entries if present
    if ! grep -q 'voltage_cerro' "$AP"; then
      cat >>"$AP" <<'EOF'

# AuroraAOSP VoltageOS 17
PRODUCT_MAKEFILES += $(LOCAL_DIR)/voltage_cerro.mk
COMMON_LUNCH_CHOICES += voltage_cerro-cp2a-userdebug
EOF
    fi
  elif [[ ! -f $AP ]]; then
    cat >"$AP" <<'EOF'
PRODUCT_MAKEFILES := $(LOCAL_DIR)/voltage_cerro.mk
COMMON_LUNCH_CHOICES := voltage_cerro-cp2a-userdebug
EOF
  fi
else
  echo "[voltage-build] ERROR: device/nubia/cerro missing after sync" | tee -a "$LOG" >&2
  exit 1
fi

# Wipe previous out (ASCP) and point Voltage out there for space on /home
echo "[voltage-build] wiping $OUT_DIR" | tee -a "$LOG"
rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR"
ln -sfn "$OUT_DIR" "$SOURCE_DIR/out"

df -h /mnt/data /home | tee -a "$LOG"

echo "[voltage-build] $(date -Is) lunch $LUNCH_TARGET then mka bacon -j$JOBS" | tee -a "$LOG"
cd "$SOURCE_DIR"
set +e
# envsetup must run under bash
# shellcheck disable=SC1091
source build/envsetup.sh
set -e
export VOLTAGE_BUILD=cerro
lunch "$LUNCH_TARGET"
mka bacon -j"$JOBS" 2>&1 | tee -a "$LOG"
echo "[voltage-build] $(date -Is) EXIT:$?" | tee -a "$LOG"
