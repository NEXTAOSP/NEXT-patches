#!/usr/bin/env python3
"""Ensure Settings-core compiles Personalizations/ (PlasmaOS 特色功能)."""
import sys
from pathlib import Path

SRC_JAVA = '        "Personalizations/src/**/*.java",\n'
SRC_KT = '        "Personalizations/src/**/*.kt",\n'
RES = '        "Personalizations/res",\n'


def patch_android_bp(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if SRC_JAVA.strip() in text and SRC_KT.strip() in text and RES.strip() in text:
        print(f"[plasma] {path}: Personalizations already in Android.bp")
        return

    # Prefer Lunaris Singularity anchors; Voltage uses Powerhub; else append into srcs/resource_dirs.
    src_anchors = (
        '        "Singularity/src/**/*.kt",\n',
        '           "Powerhub/src/**/*.kt",\n',
        '           "Powerhub/src/**/*.java",\n',
    )
    res_anchors = (
        '        "Singularity/res",\n',
        '        "Powerhub/res",\n',
        '        "TouchGestures/res"\n',
        '        "TouchGestures/res",\n',
    )

    src_anchor = next((a for a in src_anchors if a in text), None)
    if src_anchor is None:
        print(f"[plasma] 跳过: {path}: no srcs anchor for Personalizations（需手挂 Android.bp）")
        return
    if SRC_JAVA not in text:
        insert = SRC_JAVA + SRC_KT
        text = text.replace(src_anchor, src_anchor + insert, 1)

    res_anchor = next((a for a in res_anchors if a in text), None)
    if res_anchor is None:
        print(f"[plasma] 跳过: {path}: no resource_dirs anchor for Personalizations")
        return
    if RES not in text:
        # Keep list formatting: insert before TouchGestures or after Powerhub
        if res_anchor.startswith('        "TouchGestures'):
            text = text.replace(res_anchor, RES + res_anchor, 1)
        else:
            text = text.replace(res_anchor, res_anchor + RES, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[plasma] patched {path} (Personalizations src + res)")


if __name__ == "__main__":
    patch_android_bp(Path(sys.argv[1]))
