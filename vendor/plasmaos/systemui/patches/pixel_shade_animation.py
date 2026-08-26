#!/usr/bin/env python3
"""Pixel/Avium-style legacy shade: QS squish during expansion + rounded top corners."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: Pixel-style QS squish during expansion"

SQUISH_HELPER = f"""
    /** {MARKER} */
    private static float squishinessForQsExpansion(float qsExpansionFraction) {{
        return MathUtils.constrain(0.1f + qsExpansionFraction * 0.9f, 0f, 1f);
    }}
"""

OLD_SQUISH_BLOCK = """        final float squishiness;
        if ((isExpandImmediate() || getExpanded()) && !mSplitShadeEnabled) {
            squishiness = 1;
        } else if (mTransitioningToFullShadeProgress > 0.0f) {
            squishiness = mLockscreenShadeTransitionController.getQsSquishTransitionFraction();
        } else if (getFullyExpanded() || mPanelViewControllerLazy.get().isFullyExpanded()) {
            squishiness = 1;
        } else {
            squishiness = mNotificationStackScrollLayoutController
                    .getNotificationSquishinessFraction();
        }
        final float qsExpansionFraction = computeExpansionFraction();"""

NEW_SQUISH_BLOCK = f"""        final float qsExpansionFraction = computeExpansionFraction();
        final float squishiness;
        if ((isExpandImmediate() || getExpanded()) && !mSplitShadeEnabled) {{
            // {MARKER}
            if (qsExpansionFraction < 1f && !getFullyExpanded()) {{
                squishiness = squishinessForQsExpansion(qsExpansionFraction);
            }} else {{
                squishiness = 1;
            }}
        }} else if (mTransitioningToFullShadeProgress > 0.0f) {{
            squishiness = mLockscreenShadeTransitionController.getQsSquishTransitionFraction();
        }} else if (getFullyExpanded() || mPanelViewControllerLazy.get().isFullyExpanded()) {{
            squishiness = 1;
        }} else {{
            squishiness = mNotificationStackScrollLayoutController
                    .getNotificationSquishinessFraction();
        }}"""

OLD_SQUISH_BLOCK_AOSP = OLD_SQUISH_BLOCK

OLD_SQUISH_BLOCK_AVIUM = """        final float squishiness;
        if ((isExpandImmediate() || getExpanded()) && !mSplitShadeEnabled) {
            squishiness = 1;
        } else if (mTransitioningToFullShadeProgress > 0.0f) {
            squishiness = mLockscreenShadeTransitionController.getQsSquishTransitionFraction();
        } else {
            squishiness = mNotificationStackScrollLayoutController
                    .getNotificationSquishinessFraction();
        }
        final float qsExpansionFraction = computeExpansionFraction();"""

NEW_SQUISH_BLOCK_AVIUM = f"""        final float qsExpansionFraction = computeExpansionFraction();
        final float squishiness;
        if ((isExpandImmediate() || getExpanded()) && !mSplitShadeEnabled) {{
            // {MARKER}
            if (qsExpansionFraction < 1f && !getFullyExpanded()) {{
                squishiness = squishinessForQsExpansion(qsExpansionFraction);
            }} else {{
                squishiness = 1;
            }}
        }} else if (mTransitioningToFullShadeProgress > 0.0f) {{
            squishiness = mLockscreenShadeTransitionController.getQsSquishTransitionFraction();
        }} else {{
            squishiness = mNotificationStackScrollLayoutController
                    .getNotificationSquishinessFraction();
        }}"""

OLD_RADIUS_LERP = """            radius = (int) MathUtils.lerp(screenCornerRadius, mScrimCornerRadius,
                    Math.min(top / (float) mScrimCornerRadius, 1f));"""

NEW_RADIUS_LERP = f"""            final float qsExpansionFraction = computeExpansionFraction();
            final float radiusProgress = Math.max(
                    Math.min(top / (float) mScrimCornerRadius, 1f),
                    qsExpansionFraction);
            // {MARKER}: lerp screen corner radius earlier during pull-down
            radius = (int) MathUtils.lerp(screenCornerRadius, mScrimCornerRadius,
                    radiusProgress);"""

OLD_NSSL_BOTTOM = """            int bottomRadius = mSplitShadeEnabled ? radius : 0;
            // TODO (b/265193930): remove dependency on NPVC
            int topRadius = mSplitShadeEnabled"""

NEW_NSSL_BOTTOM = f"""            int bottomRadius = mSplitShadeEnabled ? radius : 0;
            if (!mSplitShadeEnabled && mIsFullWidth) {{
                final float qsExpansionFraction = computeExpansionFraction();
                if (qsExpansionFraction > 0f && qsExpansionFraction < 1f) {{
                    bottomRadius = (int) MathUtils.lerp(mScreenCornerRadius, 0,
                            qsExpansionFraction);
                }}
            }}
            // TODO (b/265193930): remove dependency on NPVC
            int topRadius = mSplitShadeEnabled"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[artistos-shade-anim] already patched {path}")
        return

    anchor = "    /** update expanded state of QS */"
    if anchor not in text:
        raise SystemExit(f"{path}: missing updateExpansion anchor")
    text = text.replace(anchor, SQUISH_HELPER + "\n" + anchor, 1)

    if OLD_SQUISH_BLOCK_AOSP in text:
        text = text.replace(OLD_SQUISH_BLOCK_AOSP, NEW_SQUISH_BLOCK, 1)
    elif OLD_SQUISH_BLOCK_AVIUM in text:
        text = text.replace(OLD_SQUISH_BLOCK_AVIUM, NEW_SQUISH_BLOCK_AVIUM, 1)
    else:
        raise SystemExit(f"{path}: squishiness block not found")

    if OLD_RADIUS_LERP not in text:
        raise SystemExit(f"{path}: radius lerp block not found")
    text = text.replace(OLD_RADIUS_LERP, NEW_RADIUS_LERP, 1)

    if OLD_NSSL_BOTTOM not in text:
        raise SystemExit(f"{path}: nssl bottom radius block not found")
    text = text.replace(OLD_NSSL_BOTTOM, NEW_NSSL_BOTTOM, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[artistos-shade-anim] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} QuickSettingsControllerImpl.java")
    patch(Path(sys.argv[1]))
