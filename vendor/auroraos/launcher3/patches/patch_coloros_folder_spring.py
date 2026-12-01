#!/usr/bin/env python3
"""Align FolderSpringAnimatorSet stiffness/damping with ColorOS 17 folder springs.

Evidence (ColorOS_Launcher_REA):
  dampingRatio = 1 - bounce
  stiffness    = (2π / response)^2
  open XY/scale 0.15/0.45 → 194.96 / 0.85
  close XY/scale */0.4   → 246.74 / 0.84..0.90 (mid 0.87)
  child alpha 0/0.3      → 438.65 / 1.0  (clamped to 0.99: SpringAnimationBuilder requires <1)

Idempotent via MARKER.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: ColorOS17 folder spring params"

OLD_CONSTS = """        private const val STIFFNESS_SHAPE_POSITION = 380f
        private const val DAMPING_SHAPE_POSITION = 0.8f
        private const val STIFFNESS_ALPHA = 1600f
        private const val DAMPING_ALPHA = 0.9f
"""

NEW_CONSTS = f"""        // {MARKER}
        // ColorOS 17 PYB110: open 0.15/0.45→194.96/0.85; close */0.4→246.74/0.87; alpha 0/0.3→438.65/0.99
        private const val STIFFNESS_SHAPE_OPEN = 194.96f
        private const val DAMPING_SHAPE_OPEN = 0.85f
        private const val STIFFNESS_SHAPE_CLOSE = 246.74f
        private const val DAMPING_SHAPE_CLOSE = 0.87f
        private const val STIFFNESS_ALPHA = 438.65f
        private const val DAMPING_ALPHA = 0.99f
        private fun shapeStiffness(isOpening: Boolean) =
            if (isOpening) STIFFNESS_SHAPE_OPEN else STIFFNESS_SHAPE_CLOSE
        private fun shapeDamping(isOpening: Boolean) =
            if (isOpening) DAMPING_SHAPE_OPEN else DAMPING_SHAPE_CLOSE
"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[coloros-folder-spring] already patched {path}")
        return
    if OLD_CONSTS not in text:
        raise SystemExit(
            f"{path}: expected STIFFNESS_SHAPE_POSITION block missing "
            "(tree already diverged?)"
        )
    text = text.replace(OLD_CONSTS, NEW_CONSTS, 1)
    text = text.replace(
        "stiffness = STIFFNESS_SHAPE_POSITION,",
        "stiffness = shapeStiffness(isOpening),",
    )
    text = text.replace(
        "damping = DAMPING_SHAPE_POSITION,",
        "damping = shapeDamping(isOpening),",
    )
    if "STIFFNESS_SHAPE_POSITION" in text or "DAMPING_SHAPE_POSITION" in text:
        raise SystemExit(f"{path}: leftover STIFFNESS/DAMPING_SHAPE_POSITION references")
    path.write_text(text, encoding="utf-8")
    print(f"[coloros-folder-spring] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <AOSP source root>")
    source = Path(sys.argv[1])
    path = (
        source
        / "packages/apps/Launcher3/src/com/android/launcher3/folder/FolderSpringAnimatorSet.kt"
    )
    if not path.is_file():
        raise SystemExit(f"missing {path}")
    patch(path)


if __name__ == "__main__":
    main()
