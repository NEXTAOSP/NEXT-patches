#!/usr/bin/env python3
"""Align Launcher3 RectFSpringAnim (close/home) + open duration feel with ColorOS 17.

Evidence (ColorOS_Launcher_REA):
  oa.y → isOpenAnim → ji.o (open): XY/width/radio 420/1.04, radius 400/1, alpha 2000/1
  oa.y → SWIPE_TO_HOME → ji.u (close): X 200/0.82, Y 200/0.8, width/radio 200/0.82,
         radius 400/1, alpha 1000/1

ArtistAOSP close path already uses RectFSpringAnim.DefaultSpringConfig reading:
  swipe_up_rect_{x,y}_{stiffness,damping_ratio}, swipe_up_rect_scale_*_v2

This patch retunes those dimens to ji.u, and nudges APP_LAUNCH_DURATION toward
ColorOS open spring settling (~420 stiffness). Full multi-channel CustomRectF +
interrupt merge is a follow-up.

Idempotent via MARKER in config.xml comment and QuickstepTransitionManager.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: ColorOS17 app transition springs"

CONFIG_REPLACEMENTS = [
    (
        '<item name="swipe_up_rect_scale_damping_ratio_v2" type="dimen" format="float">0.99</item>\n'
        '    <item name="swipe_up_rect_scale_stiffness_v2" type="dimen" format="float">500</item>',
        f'<!-- {MARKER} close scale ≈ ji.u RECT_WIDTH 200/0.82 -->\n'
        '    <item name="swipe_up_rect_scale_damping_ratio_v2" type="dimen" format="float">0.82</item>\n'
        '    <item name="swipe_up_rect_scale_stiffness_v2" type="dimen" format="float">200</item>',
    ),
    (
        '<item name="swipe_up_rect_x_damping_ratio" type="dimen" format="float">0.965</item>\n'
        '    <item name="swipe_up_rect_x_stiffness" type="dimen" format="float">450</item>\n'
        '    <item name="swipe_up_rect_y_damping_ratio" type="dimen" format="float">0.95</item>\n'
        '    <item name="swipe_up_rect_y_stiffness" type="dimen" format="float">400</item>',
        f'<!-- {MARKER} close XY ≈ ji.u RECT_CENTER_X 200/0.82, RECT_Y 200/0.8 -->\n'
        '    <item name="swipe_up_rect_x_damping_ratio" type="dimen" format="float">0.82</item>\n'
        '    <item name="swipe_up_rect_x_stiffness" type="dimen" format="float">200</item>\n'
        '    <item name="swipe_up_rect_y_damping_ratio" type="dimen" format="float">0.8</item>\n'
        '    <item name="swipe_up_rect_y_stiffness" type="dimen" format="float">200</item>',
    ),
]

# Open: AOSP uses fixed 500ms LINEAR progress. ColorOS open spring ~420/1.04 settles
# faster/snappier with slight overshoot suppression — use 420ms + decelerate-like
# PathInterpolator approximating overdamped spring (no true multi-channel yet).
OLD_DURATION = "    public static final long APP_LAUNCH_DURATION = 500;\n"
NEW_DURATION = (
    f"    // {MARKER} open progress duration (ji.o stiff≈420; multi-channel spring TBD)\n"
    "    public static final long APP_LAUNCH_DURATION = 420;\n"
)


def patch_config(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[coloros-app-transition] already patched {path}")
        return
    for old, new in CONFIG_REPLACEMENTS:
        if old not in text:
            raise SystemExit(f"{path}: missing expected block:\n{old[:120]}...")
        text = text.replace(old, new, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[coloros-app-transition] patched {path}")


def patch_transition_manager(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text and "APP_LAUNCH_DURATION = 420" in text:
        print(f"[coloros-app-transition] already patched {path}")
        return
    if OLD_DURATION not in text:
        raise SystemExit(f"{path}: APP_LAUNCH_DURATION = 500 not found")
    text = text.replace(OLD_DURATION, NEW_DURATION, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[coloros-app-transition] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <AOSP source root>")
    source = Path(sys.argv[1])
    cfg = source / "packages/apps/Launcher3/res/values/config.xml"
    tm = (
        source
        / "packages/apps/Launcher3/quickstep/src/com/android/launcher3/QuickstepTransitionManager.java"
    )
    for p in (cfg, tm):
        if not p.is_file():
            raise SystemExit(f"missing {p}")
    patch_config(cfg)
    patch_transition_manager(tm)


if __name__ == "__main__":
    main()
