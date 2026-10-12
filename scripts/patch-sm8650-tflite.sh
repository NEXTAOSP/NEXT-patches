#!/usr/bin/env bash
# On Voltage/nubia trees the proprietary libtensorflowlite_gpu_jni.so is present.
# Do NOT strip shared_libs or the prebuilt module — check_elf_file requires them.
# Historical Lunaris/axion duplicate-module case: only remove the *module definition*
# when a second provider already exists AND the nubia prebuilt .so is absent.
set -euo pipefail

SOURCE_DIR="${1:-${SOURCE_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/source}}"
BP="$SOURCE_DIR/vendor/nubia/sm8650-common/Android.bp"
SO="$SOURCE_DIR/vendor/nubia/sm8650-common/proprietary/vendor/lib64/libtensorflowlite_gpu_jni.so"

if [[ ! -f "$BP" ]]; then
  echo "[patch-sm8650-tflite] skip: $BP missing"
  exit 0
fi

if [[ -f "$SO" ]]; then
  echo "[patch-sm8650-tflite] keep libtensorflowlite_gpu_jni (proprietary .so present)"
  exit 0
fi

echo "[patch-sm8650-tflite] proprietary .so missing — stripping dangling refs"
python3 - "$BP" <<'PY'
import re
from pathlib import Path
path = Path(__import__("sys").argv[1])
text = path.read_text(encoding="utf-8")
pattern = re.compile(
    r"\ncc_prebuilt_library_shared \{\n"
    r"    name: \"libtensorflowlite_gpu_jni\",[\s\S]*?\n\}\n",
    re.MULTILINE,
)
text, n = pattern.subn("\n", text)
text2, n2 = re.subn(r'\n\s*"libtensorflowlite_gpu_jni",?\n', "\n", text)
text = text2
marker = "// AuroraOS: stripped dangling libtensorflowlite_gpu_jni\n"
if marker not in text:
    text = marker + text
path.write_text(text, encoding="utf-8")
print(f"[patch-sm8650-tflite] removed module x{n}, refs x{n2}")
PY
