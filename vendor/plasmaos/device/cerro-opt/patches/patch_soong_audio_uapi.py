#!/usr/bin/env python3
"""Patch vendor/lineage/build/soong/Android.bp to stage audio-kernel UAPI into generated_kernel_includes.

Avoid shell $VAR — lineage_generator treats $x as template vars (must be $(x) or literal paths).
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: stage audio-kernel UAPI"

STAGE_BLOCK = '''\
         "vendor/lineage/tools/clean_headers.sh $(KERNEL_BUILD_OUT_PREFIX)$(genDir); " +
         // PlasmaOS: stage audio-kernel UAPI (SM8650 out-of-tree; CAF expects usr/include/audio)
         "if [ -d kernel/nubia/sm8650-modules/qcom/opensource/audio-kernel/include/uapi/audio ]; then " +
         "mkdir -p $(KERNEL_BUILD_OUT_PREFIX)$(genDir)/usr/include/audio " +
         "$(KERNEL_BUILD_OUT_PREFIX)$(genDir)/usr/audio/include/uapi " +
         "$(KERNEL_BUILD_OUT_PREFIX)$(genDir)/usr/include/audio/include/uapi; " +
         "cp -a kernel/nubia/sm8650-modules/qcom/opensource/audio-kernel/include/uapi/audio/. $(KERNEL_BUILD_OUT_PREFIX)$(genDir)/usr/include/audio/; " +
         "cp -a kernel/nubia/sm8650-modules/qcom/opensource/audio-kernel/include/uapi/audio/. $(KERNEL_BUILD_OUT_PREFIX)$(genDir)/usr/audio/include/uapi/; " +
         "cp -a kernel/nubia/sm8650-modules/qcom/opensource/audio-kernel/include/uapi/audio/. $(KERNEL_BUILD_OUT_PREFIX)$(genDir)/usr/include/audio/include/uapi/; " +
         "fi",
'''

STAGE_BLOCK_ONLYAOSP = STAGE_BLOCK.replace(
    "vendor/lineage/tools/clean_headers.sh",
    "vendor/onlyaosp_soong/tools/clean_headers.sh",
)


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[audio-uapi] already patched: {path}")
        return

    for old, block in (
        (
            '         "vendor/lineage/tools/clean_headers.sh $(KERNEL_BUILD_OUT_PREFIX)$(genDir)",\n',
            STAGE_BLOCK,
        ),
        (
            '         "vendor/onlyaosp_soong/tools/clean_headers.sh $(KERNEL_BUILD_OUT_PREFIX)$(genDir)",\n',
            STAGE_BLOCK_ONLYAOSP,
        ),
    ):
        if old in text:
            # only first (generated_kernel_includes)
            text = text.replace(old, block, 1)
            path.write_text(text, encoding="utf-8")
            print(f"[audio-uapi] patched: {path}")
            return

    # Already mangled single-line form from older patch — replace that line
    import re

    pat = re.compile(
        r'         "vendor/(?:lineage|onlyaosp_soong)/tools/clean_headers\.sh \$\{0\}.*?",\s*(?://.*)?\n'.format(
            r"(KERNEL_BUILD_OUT_PREFIX)\$\(genDir\)"
        ),
        re.DOTALL,
    )
    # simpler: find clean_headers line containing AUDIO or PlasmaOS broken form
    lines = text.splitlines(keepends=True)
    out = []
    replaced = False
    for line in lines:
        if (not replaced) and "clean_headers.sh $(KERNEL_BUILD_OUT_PREFIX)$(genDir)" in line and (
            "AUDIO_UAPI" in line or "audio-kernel/include/uapi/audio" in line or MARKER in line
        ):
            tool = "onlyaosp_soong" if "onlyaosp_soong" in line else "lineage"
            block = STAGE_BLOCK_ONLYAOSP if tool == "onlyaosp_soong" else STAGE_BLOCK
            out.append(block)
            replaced = True
            continue
        if (not replaced) and line.strip() == '"vendor/lineage/tools/clean_headers.sh $(KERNEL_BUILD_OUT_PREFIX)$(genDir)",':
            out.append(STAGE_BLOCK)
            replaced = True
            continue
        out.append(line)
    if not replaced:
        raise SystemExit(f"{path}: clean_headers anchor not found")
    path.write_text("".join(out), encoding="utf-8")
    print(f"[audio-uapi] patched (rewrite): {path}")


def main() -> None:
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
