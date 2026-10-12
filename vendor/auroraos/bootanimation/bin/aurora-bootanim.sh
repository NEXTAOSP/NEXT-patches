#!/system/bin/sh
# AuroraOS boot animation debug helper (adb-friendly; safe to keep for engineering builds).
# Usage:
#   plasma-bootanim list
#   plasma-bootanim get
#   plasma-bootanim set <index>
#   plasma-bootanim reset
#   plasma-bootanim path [index]
#   plasma-bootanim custom /sdcard/Download/bootanimation.zip
#
set -e

PROP="persist.sys.bootanimation_style"
CUSTOM="/data/misc/bootanim/bootanimation.zip"
STYLE_CUSTOM=13

paths=(
  "/product/media/bootanimation.zip"
  "/product/media/bootanimation_evo_reveal.zip"
  "/product/media/bootanimation_aokp.zip"
  "/product/media/bootanimation_cm.zip"
  "/product/media/bootanimation_ctos.zip"
  "/product/media/bootanimation_cyberpunk.zip"
  "/product/media/bootanimation_du.zip"
  "/product/media/bootanimation_google.zip"
  "/product/media/bootanimation_google_monet.zip"
  "/product/media/bootanimation_pac.zip"
  "/product/media/bootanimation_rr.zip"
  "/product/media/bootanimation_slim.zip"
  "/product/media/bootanimation_valorant.zip"
  "$CUSTOM"
)

cmd="${1:-}"
arg="${2:-}"

get_index() {
  getprop "$PROP" 2>/dev/null || echo 0
}

case "$cmd" in
  list)
    i=0
    for p in "${paths[@]}"; do
      if [ -r "$p" ]; then
        state="ok"
      else
        state="missing"
      fi
      echo "$i $state $p"
      i=$((i + 1))
    done
    ;;
  get)
    echo "$(get_index)"
    ;;
  set)
    if [ -z "$arg" ]; then
      echo "usage: plasma-bootanim set <index>" >&2
      exit 1
    fi
    if [ "$arg" -lt 0 ] || [ "$arg" -ge "${#paths[@]}" ]; then
      echo "index out of range (0-$((${#paths[@]} - 1)))" >&2
      exit 1
    fi
    setprop "$PROP" "$arg"
    echo "persist.sys.bootanimation_style=$arg (reboot to apply)"
    ;;
  reset)
    setprop "$PROP" 0
    echo "reset to 0 (reboot to apply)"
    ;;
  path)
    idx="${arg:-$(get_index)}"
    if [ "$idx" -lt 0 ] || [ "$idx" -ge "${#paths[@]}" ]; then
      echo "index out of range" >&2
      exit 1
    fi
    echo "${paths[$idx]}"
    ;;
  custom)
    if [ -z "$arg" ] || [ ! -f "$arg" ]; then
      echo "usage: plasma-bootanim custom <zip-path>" >&2
      exit 1
    fi
    mkdir -p "$(dirname "$CUSTOM")"
    cp -f "$arg" "$CUSTOM"
    chmod 0644 "$CUSTOM"
    chown system:system "$CUSTOM" 2>/dev/null || true
    setprop "$PROP" "$STYLE_CUSTOM"
    echo "custom zip installed -> $CUSTOM, style=$STYLE_CUSTOM (reboot to apply)"
    ;;
  *)
    echo "AuroraOS boot animation helper" >&2
    echo "commands: list | get | set <n> | reset | path [n] | custom <zip>" >&2
    exit 1
    ;;
esac
