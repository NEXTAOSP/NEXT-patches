#!/usr/bin/env bash
# Install fcitx5 boot receiver into Settings (Android 15+ no longer reads SettingsProvider IME defaults).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AURORAOS="$ROOT/vendor/auroraos"
SETTINGS="$SOURCE_DIR/packages/apps/Settings"

if [[ ! -d "$SETTINGS" ]]; then
  echo "[cerro-fcitx5-default] 跳过：Settings 源码不存在" >&2
  exit 0
fi

RECEIVER_SRC="$AURORAOS/personalizations/src/com/custom/settings/AuroraOsInputMethodReceiver.java"
MANIFEST_SNIP="$AURORAOS/personalizations/patches/AndroidManifest_input_method.snippet"
RECEIVER_LEGACY="$SETTINGS/src/com/custom/settings/AuroraOsInputMethodReceiver.java"

if [[ ! -f "$RECEIVER_SRC" ]]; then
  echo "[cerro-fcitx5-default] 错误: 缺少 $RECEIVER_SRC" >&2
  exit 1
fi

# Receiver 由 Personalizations/ 编入 Settings-core；勿再复制到 Settings/src/
rm -f "$RECEIVER_LEGACY"
echo "[cerro-fcitx5-default] 使用 Personalizations 内 AuroraOsInputMethodReceiver（已移除 $RECEIVER_LEGACY）"

python3 - "$SETTINGS/AndroidManifest.xml" "$MANIFEST_SNIP" <<'PY'
import re
import sys
from pathlib import Path

manifest = Path(sys.argv[1])
snippet = Path(sys.argv[2]).read_text(encoding="utf-8")
text = manifest.read_text(encoding="utf-8")
marker = "com.custom.settings.AuroraOsInputMethodReceiver"
if marker in text:
    pattern = (
        r'        <receiver\n'
        r'            android:name="com\.custom\.settings\.AuroraOsInputMethodReceiver"[\s\S]*?'
        r'        </receiver>\n'
    )
    if re.search(pattern, text):
        text = re.sub(pattern, snippet, text, count=1)
        manifest.write_text(text, encoding="utf-8")
        print(f"[cerro-fcitx5-default] refreshed {manifest}")
    else:
        print("[cerro-fcitx5-default] manifest already contains receiver")
    sys.exit(0)

anchor = "    </application>"
idx = text.rfind(anchor)
if idx == -1:
    sys.exit("AndroidManifest.xml: </application> not found")
text = text[:idx] + snippet + text[idx:]
manifest.write_text(text, encoding="utf-8")
print(f"[cerro-fcitx5-default] patched {manifest}")
PY

echo "[cerro-fcitx5-default] 完成"
