#!/usr/bin/env python3
"""ColorOS 17 app open/close/interrupt/predictive-back spring alignment for Launcher3.

Applies when LAUNCHER_COLOROS_APP_TRANSITION_SPRING=1. Idempotent via markers /
already-present tokens. Prefer tree already patched; this re-syncs fresh checkouts.

Evidence (ColorOS_Launcher_REA / PYB110):
  ji.o open, ji.u close, ji.p break (~400/1), ji.q predictive (200/0.85).
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: ColorOS17 app transition springs"


def patch_config(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "coloros_break_rect_x_stiffness" in text:
        print(f"[coloros-app-transition] config break/predictive dimens already present")
    else:
        anchor = (
            '    <item name="swipe_up_rect_y_stiffness" type="dimen" format="float">200</item>\n'
        )
        if anchor not in text:
            raise SystemExit(f"{path}: y_stiffness=200 anchor missing (apply close ji.u first)")
        extra = f"""
    <!-- {MARKER} SWIPE_BREAK_LAUNCH ≈ ji.p 400/1.0 -->
    <item name="coloros_break_rect_x_stiffness" type="dimen" format="float">400</item>
    <item name="coloros_break_rect_x_damping_ratio" type="dimen" format="float">1.0</item>
    <item name="coloros_break_rect_y_stiffness" type="dimen" format="float">400</item>
    <item name="coloros_break_rect_y_damping_ratio" type="dimen" format="float">1.0</item>
    <item name="coloros_break_rect_scale_stiffness" type="dimen" format="float">400</item>
    <item name="coloros_break_rect_scale_damping_ratio" type="dimen" format="float">1.0</item>
    <!-- {MARKER} PREDICTIVE_BACK_TO_HOME ≈ ji.q XY/scale 200/0.85 -->
    <item name="coloros_predictive_rect_x_stiffness" type="dimen" format="float">200</item>
    <item name="coloros_predictive_rect_x_damping_ratio" type="dimen" format="float">0.85</item>
    <item name="coloros_predictive_rect_y_stiffness" type="dimen" format="float">200</item>
    <item name="coloros_predictive_rect_y_damping_ratio" type="dimen" format="float">0.85</item>
    <item name="coloros_predictive_rect_scale_stiffness" type="dimen" format="float">200</item>
    <item name="coloros_predictive_rect_scale_damping_ratio" type="dimen" format="float">0.85</item>
"""
        text = text.replace(anchor, anchor + extra, 1)
        path.write_text(text, encoding="utf-8")
        print(f"[coloros-app-transition] patched {path}")


def patch_duration_note(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "APP_LAUNCH_DURATION = 580" in text and "mColorOsAppLaunchRunning" in text:
        print(f"[coloros-app-transition] QuickstepTransitionManager already v2")
        return
    print(
        f"[coloros-app-transition] WARN: {path} missing v2 edits "
        "(duration 580 / interrupt flag / spring pick) — re-apply from ArtistAOSP source tree"
    )


def patch_rectf_note(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "ColorOsBreakSpringConfig" in text and "ColorOsPredictiveSpringConfig" in text:
        print(f"[coloros-app-transition] RectFSpringAnim already has ji.p/ji.q configs")
        return
    print(f"[coloros-app-transition] WARN: {path} missing ColorOs*SpringConfig — re-apply source")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <AOSP source root>")
    source = Path(sys.argv[1])
    cfg = source / "packages/apps/Launcher3/res/values/config.xml"
    tm = (
        source
        / "packages/apps/Launcher3/quickstep/src/com/android/launcher3/QuickstepTransitionManager.java"
    )
    rectf = (
        source
        / "packages/apps/Launcher3/quickstep/src/com/android/quickstep/util/RectFSpringAnim.java"
    )
    for p in (cfg, tm, rectf):
        if not p.is_file():
            raise SystemExit(f"missing {p}")
    patch_config(cfg)
    patch_duration_note(tm)
    patch_rectf_note(rectf)


if __name__ == "__main__":
    main()
