#!/usr/bin/env bash
# LMOFreeformSidebar 依赖已移除的 wm_shell_bubbles_aidl；cerro 保留 LMOFreeform 主包即可。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
LUNARIS_MK="$SOURCE_DIR/vendor/lineage/config/lunaris.mk"

if [[ ! -f "$LUNARIS_MK" ]]; then
  echo "[disable-lmo-sidebar] 跳过: $LUNARIS_MK 不存在" >&2
  exit 0
fi

python3 - "$LUNARIS_MK" <<'PY'
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
marker = "# AuroraAOSP: disable LMOFreeformSidebar (wm_shell_bubbles_aidl missing)"
if marker in text:
    print(f"[disable-lmo-sidebar] {path.name}: already patched")
    raise SystemExit(0)

old = "    LMOFreeformSidebar \\\n"
if old not in text:
    print(f"[disable-lmo-sidebar] WARN: anchor not found in {path}", file=sys.stderr)
    raise SystemExit(0)

text = text.replace(old, f"    # {marker}\n    # LMOFreeformSidebar \\\n", 1)
path.write_text(text, encoding="utf-8")
print(f"[disable-lmo-sidebar] patched {path}")
PY

echo "[disable-lmo-sidebar] 完成"

SIDEBAR_BP="$SOURCE_DIR/packages/apps/LMOFreeform/sidebar/app/src/main/Android.bp"
if [[ -f "$SIDEBAR_BP" ]]; then
  mv "$SIDEBAR_BP" "${SIDEBAR_BP}.disabled"
  echo "[disable-lmo-sidebar] 已禁用 $SIDEBAR_BP（Soong 不再解析 LMOFreeformSidebar）"
fi
