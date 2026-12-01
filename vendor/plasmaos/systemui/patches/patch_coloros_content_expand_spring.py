#!/usr/bin/env python3
"""ColorOS content grow-from-item spring params for SystemUI TransitionAnimator.

Aligns DEFAULT_SPRING_PARAMS with Oplus Zoom createSpringInner defaults
(bounce=-0.12, response≈0.3142 → stiffness≈400, damping≈1.12) and slows
ActivityTransitionAnimator.TIMINGS totalDuration 500→560.

Idempotent. Toggle: document as SYSTEMUI_COLOROS_CONTENT_EXPAND (apply script).
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: ColorOS Zoom createSpringInner"


def patch_transition_animator(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "centerXStiffness = 400f" in text and "1.12f" in text:
        print(f"[coloros-content-expand] already patched {path.name}")
        return
    old = """        private val DEFAULT_SPRING_PARAMS =
            SpringParams(
                centerXStiffness = 340f,
                centerXDampingRatio = 1.1f,
                centerYStiffness = 340f,
                centerYDampingRatio = 0.9f,
                scaleStiffness = 340f,
                scaleDampingRatio = 1f,
            )"""
    new = f"""        /**
         * {MARKER}
         * bounce=-0.12 response≈0.3142 → stiffness≈400, dampingRatio=1.12
         */
        private val DEFAULT_SPRING_PARAMS =
            SpringParams(
                centerXStiffness = 400f,
                centerXDampingRatio = 1.12f,
                centerYStiffness = 400f,
                centerYDampingRatio = 1.12f,
                scaleStiffness = 400f,
                scaleDampingRatio = 1.12f,
            )"""
    if old not in text:
        raise SystemExit(f"{path}: DEFAULT_SPRING_PARAMS stock block missing")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[coloros-content-expand] patched {path}")


def patch_activity_timings(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "totalDuration = 560L" in text:
        print(f"[coloros-content-expand] TIMINGS already 560 in {path.name}")
        return
    old = "                totalDuration = 500L,"
    new = (
        "                // AuroraOS: ColorOS content expand slower linear fallback\n"
        "                totalDuration = 560L,"
    )
    if old not in text:
        raise SystemExit(f"{path}: TIMINGS totalDuration=500 missing")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[coloros-content-expand] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <AOSP source root>")
    source = Path(sys.argv[1])
    ta = (
        source
        / "frameworks/base/packages/SystemUI/animation/src/com/android/systemui/animation/TransitionAnimator.kt"
    )
    ata = (
        source
        / "frameworks/base/packages/SystemUI/animation/src/com/android/systemui/animation/ActivityTransitionAnimator.kt"
    )
    for p in (ta, ata):
        if not p.is_file():
            raise SystemExit(f"missing {p}")
    patch_transition_animator(ta)
    patch_activity_timings(ata)


if __name__ == "__main__":
    main()
