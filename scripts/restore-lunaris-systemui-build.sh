#!/usr/bin/env bash
# 恢复 Lunaris SystemUI 编译依赖（uwu / InfinityX 覆盖会删掉 ax_* / scrim / logo / onthego 等）
# 注意：不含 QS / 亮度 — 已由 InfinityX 全量替换
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
FB="$SOURCE_DIR/frameworks/base"
BP="$FB/packages/SystemUI/Android.bp"

if [[ ! -d "$FB/.git" ]]; then
  echo "[restore-sysui-build] 跳过: frameworks/base 不是 git 仓库"
  exit 0
fi

LOGO_DRAWABLES=(
  ic_android_logo ic_adidas ic_alien ic_apple_logo ic_avengers
  ic_batman ic_batman_tdk ic_beats ic_biohazard ic_blackberry
  ic_cannabis ic_emoticon_cool ic_emoticon_devil ic_fire ic_heart
  ic_nike ic_pac_man ic_puma ic_rog ic_spiderman ic_superman
  ic_windows ic_xbox ic_ghost ic_ninja ic_robot ic_ironman
  ic_captain_america ic_flash ic_tux_logo ic_ubuntu_logo ic_mint_logo
  ic_amogus
)

LUNARIS_PATHS=(
  packages/SystemUI/Android.bp
  packages/SystemUI/LineageManifest.xml
  packages/SystemUI/compose/core/src/com/android/compose/animation/Expandable.kt
  packages/SystemUI/src/com/android/systemui/util/ScrimUtils.kt
  packages/SystemUI/src/com/android/systemui/util/WeakListenerManager.kt
  packages/SystemUI/src/com/android/systemui/statusbar/phone/ScrimController.java
  packages/SystemUI/src/com/android/systemui/statusbar/BlurUtils.kt
  packages/SystemUI/src/com/android/systemui/statusbar/NotificationShadeDepthController.kt
  packages/SystemUI/src/com/android/systemui/window/data/repository/WindowRootViewBlurRepository.kt
  packages/SystemUI/shared/src/com/android/systemui/shared/system/BlurUtils.java
  packages/SystemUI/src/com/android/systemui/media/MediaViewController.kt
  packages/SystemUI/src/com/android/systemui/media/MediaSessionManager.kt
  packages/SystemUI/src/com/android/systemui/scrim/ScrimView.java
  packages/SystemUI/src/com/android/systemui/axion/volume/
  packages/SystemUI/src/com/android/systemui/lunaris/
  packages/SystemUI/src/com/android/systemui/biometrics/UdfpsIconDrawable.java
  packages/SystemUI/res/drawable/ic_qs_edit.xml
  packages/SystemUI/res/drawable/ic_lock_onthego.xml
  packages/SystemUI/res/drawable/ic_qs_onthego.xml
  packages/SystemUI/res/layout/quick_settings_onthego_dialog.xml
  packages/SystemUI/res/values/lunaris_strings.xml
  packages/SystemUI/res/values/cr_config.xml
  packages/SystemUI/res/values/cm_strings.xml
  packages/SystemUI/res/values-zh-rCN/cm_strings.xml
)

for d in "${LOGO_DRAWABLES[@]}"; do
  LUNARIS_PATHS+=("packages/SystemUI/res/drawable/${d}.xml")
done

RESTORE_PATHS=()
for p in "${LUNARIS_PATHS[@]}"; do
  if git -C "$FB" cat-file -e "HEAD:${p%/}" 2>/dev/null; then
    RESTORE_PATHS+=("$p")
  else
    echo "[restore-sysui-build] 跳过（Voltage HEAD 无此路径）: $p"
  fi
done

if ((${#RESTORE_PATHS[@]})); then
  git -C "$FB" checkout HEAD -- "${RESTORE_PATHS[@]}"
  echo "[restore-sysui-build] 已从 git HEAD 恢复 ${#RESTORE_PATHS[@]} 个路径（不含 QS/亮度）"
else
  echo "[restore-sysui-build] 没有可从 HEAD 恢复的路径"
fi

python3 - "$BP" <<'PY'
import sys
from pathlib import Path

bp = Path(sys.argv[1])
text = bp.read_text(encoding="utf-8")
needle = '        "vendor.lineage.powershare-V1-java",'
insert = needle + '\n        "org.lineageos.platform.internal",'
if "org.lineageos.platform.internal" not in text:
    if needle not in text:
        sys.exit(f"{bp}: vendor.lineage.powershare anchor not found")
    text = text.replace(needle, insert, 1)
    bp.write_text(text, encoding="utf-8")
    print("[restore-sysui-build] added org.lineageos.platform.internal to SystemUI-core")
else:
    print(f"[restore-sysui-build] {bp.name} already has org.lineageos.platform.internal")
PY

echo "[restore-sysui-build] 完成"
