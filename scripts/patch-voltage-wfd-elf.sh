#!/usr/bin/env bash
# Voltage A17: WFD prebuilts need check_elf bypass; libwfdservice must use audio types V5.
set -euo pipefail
SOURCE_DIR="${1:-${SOURCE_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/source}}"
BP="$SOURCE_DIR/vendor/nubia/sm8650-common/Android.bp"
[[ -f "$BP" ]] || { echo "[voltage-wfd] skip missing $BP"; exit 0; }
python3 - "$BP" <<'PY'
from pathlib import Path
import re
import sys
p = Path(sys.argv[1])
text = p.read_text(encoding="utf-8")
pattern = re.compile(r'cc_prebuilt_library_shared \{\n    name: "(libwfd[^"]*)",')
count = 0
out = []
i = 0
while True:
    m = pattern.search(text, i)
    if not m:
        out.append(text[i:])
        break
    out.append(text[i : m.start()])
    name = m.group(1)
    start = m.start()
    brace = 0
    j = start
    while j < len(text):
        if text[j] == "{":
            brace += 1
        elif text[j] == "}":
            brace -= 1
            if brace == 0:
                j += 1
                break
        j += 1
    block = text[start:j]
    if "check_elf_files: false" not in block:
        block = block.replace(
            f'name: "{name}",',
            f'name: "{name}",\n    check_elf_files: false,\n    allow_undefined_symbols: true,',
            1,
        )
        count += 1
    elif "allow_undefined_symbols: true" not in block:
        block = block.replace(
            "check_elf_files: false,",
            "check_elf_files: false,\n    allow_undefined_symbols: true,",
            1,
        )
        count += 1
    out.append(block)
    i = j
text2 = "".join(out).replace(
    "android.media.audio.common.types-V4-cpp",
    "android.media.audio.common.types-V5-cpp",
)
if "libwfdservice" in text2 and "check_elf_files: false" not in re.search(
    r'name: "libwfdservice",[\s\S]{0,120}', text2
).group(0):
    text2 = text2.replace(
        'name: "libwfdservice",',
        'name: "libwfdservice",\n    check_elf_files: false,',
        1,
    )
p.write_text(text2, encoding="utf-8")
print(f"[voltage-wfd] patched {count} libwfd* modules in {p}")
PY
