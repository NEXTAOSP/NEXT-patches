#!/usr/bin/env bash
# Force Android message bubbles: Settings toggle + expanded-row header button + HUN promote.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
FB="$SOURCE_DIR/frameworks/base"
SYSUI_SRC="$FB/packages/SystemUI/src/com/android/systemui/statusbar/notification"

if [[ ! -d "$FB" ]]; then
  echo "[notif-bubbles] skip: missing frameworks/base"
  exit 0
fi

mkdir -p "$SYSUI_SRC"
cp -a "$ROOT/vendor/auroraos/systemui/src/com/android/systemui/statusbar/notification/AuroraNotificationBubbles.java" \
  "$SYSUI_SRC/AuroraNotificationBubbles.java"
echo "[notif-bubbles] -> AuroraNotificationBubbles.java"

python3 "$ROOT/vendor/auroraos/systemui/patches/patch_aurora_force_bubbles_nms.py" \
  "$FB/services/core/java/com/android/server/notification/BubbleExtractor.java" \
  "$FB/services/core/java/com/android/server/notification/NotificationManagerService.java"

python3 "$ROOT/vendor/auroraos/systemui/patches/patch_aurora_app_bubbles_api.py" "$FB"

python3 "$ROOT/vendor/auroraos/systemui/patches/patch_aurora_bubble_flag_helper.py" "$FB"

python3 "$ROOT/vendor/auroraos/systemui/patches/patch_notification_header_bubble_button.py" "$FB"

python3 "$ROOT/vendor/auroraos/systemui/patches/patch_aurora_notif_bubbles_systemui.py" "$FB"

# Settings toggle (also copied by AURORA_PERSONALIZATIONS; keep this script self-contained).
PERS="$SOURCE_DIR/packages/apps/Settings/Personalizations"
if [[ -d "$PERS" ]]; then
  mkdir -p "$PERS/res/xml" "$PERS/res/values" "$PERS/res/values-zh-rCN" \
    "$PERS/src/com/custom/settings/fragments"
  cp -a "$ROOT/vendor/auroraos/personalizations/res/xml/aurora_appearance.xml" \
    "$PERS/res/xml/aurora_appearance.xml"
  cp -a "$ROOT/vendor/auroraos/personalizations/src/com/custom/settings/fragments/Appearance.java" \
    "$PERS/src/com/custom/settings/fragments/Appearance.java"
  cp -a "$ROOT/vendor/auroraos/personalizations/res/values/aurora_strings.xml" \
    "$PERS/res/values/aurora_strings.xml"
  cp -a "$ROOT/vendor/auroraos/personalizations/res/values-zh-rCN/aurora_strings.xml" \
    "$PERS/res/values-zh-rCN/aurora_strings.xml"
  echo "[notif-bubbles] -> Personalizations appearance toggle"
fi

echo "[notif-bubbles] done"
