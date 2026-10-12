#!/usr/bin/env python3
"""QS shade visibility fixes: landscape split-shade + Compose QS visibility.

Restore after a bad edit or SystemUI sync:
  bash scripts/restore-qs-landscape-split-shade.sh
  bash scripts/restore-qs-landscape-split-shade.sh --build --push

Verify only:
  python3 vendor/auroraos/systemui/patches/verify_qs_shade_landscape_fix.py \\
      source/frameworks/base/packages/SystemUI

Do NOT call patch_qsc_split_shade_rounded_corners from main() — it breaks the
good layout. Do NOT reintroduce split-shade NSSL topMargin=0.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: qs shade visibility fixes"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-qs-vis] patched {path}")


def patch_qs_fragment_compose_view_model(path: Path) -> None:
    if not path.is_file():
        print(f"[artistos-qs-vis] skip missing {path.name}")
        return
    text = read(path)
    if MARKER in text and "anyShadeExpanded && isQsVisible" in text:
        print(f"[artistos-qs-vis] skip {path.name} (already patched)")
        return

    if "import com.android.systemui.shade.domain.interactor.ShadeInteractor" not in text:
        if "import com.android.systemui.shade.domain.interactor.ShadeStatusBarComponentsInteractor" in text:
            text = text.replace(
                "import com.android.systemui.shade.domain.interactor.ShadeStatusBarComponentsInteractor\n",
                "import com.android.systemui.shade.domain.interactor.ShadeInteractor\n"
                "import com.android.systemui.shade.domain.interactor.ShadeStatusBarComponentsInteractor\n",
                1,
            )
        else:
            text = text.replace(
                "import com.android.systemui.shade.ShadeDisplayAware\n"
                "import com.android.systemui.shade.transition.LargeScreenShadeInterpolator",
                "import com.android.systemui.shade.ShadeDisplayAware\n"
                "import com.android.systemui.shade.domain.interactor.ShadeInteractor\n"
                "import com.android.systemui.shade.transition.LargeScreenShadeInterpolator",
                1,
            )

    if "shadeInteractor: ShadeInteractor," not in text:
        text = text.replace(
            "    private val largeScreenShadeInterpolator: LargeScreenShadeInterpolator,\n"
            "    @ShadeDisplayAware configurationInteractor: ConfigurationInteractor,",
            "    private val largeScreenShadeInterpolator: LargeScreenShadeInterpolator,\n"
            "    shadeInteractor: ShadeInteractor,\n"
            "    @ShadeDisplayAware configurationInteractor: ConfigurationInteractor,",
            1,
        )

    text = text.replace(
        "    val isQsVisibleAndAnyShadeExpanded: Boolean\n"
        "        get() = isPanelExpanded && isQsVisible",
        "    val isQsVisibleAndAnyShadeExpanded: Boolean\n"
        "        get() = anyShadeExpanded && isQsVisible",
        1,
    )

    if "private val anyShadeExpanded by" not in text:
        text = text.replace(
            "        )\n\n    fun applyNewQsScrollerBounds(left: Float, top: Float, right: Float, bottom: Float) {",
            "        )\n\n"
            f"    // {MARKER}: use shadeInteractor.isAnyExpanded for Compose QS visibility\n"
            "    private val anyShadeExpanded by\n"
            "        hydrator.hydratedStateOf(\n"
            '            traceName = "anyShadeExpanded",\n'
            "            source = shadeInteractor.isAnyExpanded,\n"
            "        )\n\n"
            "    fun applyNewQsScrollerBounds(left: Float, top: Float, right: Float, bottom: Float) {",
            1,
        )

    if 'println("anyShadeExpanded", anyShadeExpanded)' not in text:
        text = text.replace(
            '                println("isPanelExpanded", isPanelExpanded)\n'
            '                println("isQSVisibleAndAnyShadeExpanded", isQsVisibleAndAnyShadeExpanded)',
            '                println("isPanelExpanded", isPanelExpanded)\n'
            '                println("anyShadeExpanded", anyShadeExpanded)\n'
            '                println("isQSVisibleAndAnyShadeExpanded", isQsVisibleAndAnyShadeExpanded)',
            1,
        )

    write(path, text)


def patch_shared_notification_container_view_model(path: Path) -> None:
    if not path.is_file():
        print(f"[artistos-qs-vis] skip missing {path.name}")
        return
    text = read(path)
    marker_line = f"// {MARKER}: topPosition combine"
    if marker_line in text:
        print(f"[artistos-qs-vis] skip {path.name} (already patched)")
        return

    old = (
        "                interactor.topPosition\n"
        "                    .sampleCombine(\n"
        "                        keyguardTransitionInteractor.isInTransition,\n"
        "                        shadeInteractor.qsExpansion,\n"
        "                    )\n"
        "                    .onStart { emit(Triple(0f, false, 0f)) },"
    )
    new = (
        f"                {marker_line}\n"
        "                combine(\n"
        "                    interactor.topPosition,\n"
        "                    keyguardTransitionInteractor.isInTransition,\n"
        "                    shadeInteractor.qsExpansion,\n"
        "                ) { top, isInTransitionToAnyState, qsExpansion ->\n"
        "                    Triple(top, isInTransitionToAnyState, qsExpansion)\n"
        "                },"
    )
    if old not in text:
        if "interactor.topPosition," in text and "Triple(top, isInTransitionToAnyState, qsExpansion)" in text:
            print(f"[artistos-qs-vis] skip {path.name} (combine already present)")
            return
        raise SystemExit(f"{path}: topPosition sampleCombine anchor missing")
    write(path, text.replace(old, new, 1))


def patch_notification_panel_view_controller(path: Path) -> None:
    if not path.is_file():
        print(f"[artistos-qs-vis] skip missing {path.name}")
        return
    text = read(path)
    marker_line = f"// {MARKER}: sync NSSL top padding"
    if marker_line in text:
        print(f"[artistos-qs-vis] skip {path.name} (already patched)")
        return

    old = (
        "            mSharedNotificationContainerInteractor.setTopPosition(padding);\n"
        "        }\n\n"
        "        if (isKeyguardShowing()"
    )
    new = (
        "            mSharedNotificationContainerInteractor.setTopPosition(padding);\n"
        f"            {marker_line}\n"
        "            mNotificationStackScrollLayoutController.updateTopPadding(\n"
        "                    padding, mIsExpandingOrCollapsing);\n"
        "        }\n\n"
        "        if (isKeyguardShowing()"
    )
    if old not in text:
        if "mNotificationStackScrollLayoutController.updateTopPadding(" in text:
            print(f"[artistos-qs-vis] skip {path.name} (updateTopPadding already present)")
            return
        raise SystemExit(f"{path}: requestScrollerTopPaddingUpdate anchor missing")
    write(path, text.replace(old, new, 1))


def patch_npvc_split_shade_full_width(path: Path) -> None:
    """Split shade must not use full-width notification clipping in landscape."""
    if not path.is_file():
        print(f"[artistos-qs-vis] skip missing {path.name}")
        return
    text = read(path)
    marker = "// AuroraOS: qs shade visibility fixes: split shade is never full width"
    if marker in text:
        print(f"[artistos-qs-vis] skip {path.name} split shade full width (already patched)")
        return

    old = (
        "    private void setIsFullWidth(boolean isFullWidth) {\n"
        "        mIsFullWidth = isFullWidth;"
    )
    new = (
        "    private void setIsFullWidth(boolean isFullWidth) {\n"
        f"        {marker}\n"
        "        if (mSplitShadeEnabled) {\n"
        "            isFullWidth = false;\n"
        "        }\n"
        "        mIsFullWidth = isFullWidth;"
    )
    if old not in text:
        if "mSplitShadeEnabled) {\n            isFullWidth = false;" in text:
            print(f"[artistos-qs-vis] skip {path.name} split shade full width (guard present)")
            return
        raise SystemExit(f"{path}: setIsFullWidth anchor missing")
    write(path, text.replace(old, new, 1))


def patch_notifications_qs_container_nssl_constraints(path: Path) -> None:
    """Apply AOSP/Lineage split-shade NSSL constraints (top margin + portrait restore)."""
    if not path.is_file():
        print(f"[artistos-qs-vis] skip missing {path.name}")
        return
    text = read(path)
    marker = "// AuroraOS: qs shade visibility fixes: NSSL constraints"
    if marker in text:
        print(f"[artistos-qs-vis] skip {path.name} NSSL constraints (already patched)")
        return

    bottom_import = "import androidx.constraintlayout.widget.ConstraintSet.BOTTOM\n"
    if bottom_import not in text:
        text = text.replace(
            "import androidx.constraintlayout.widget.ConstraintSet.END\n",
            bottom_import + "import androidx.constraintlayout.widget.ConstraintSet.END\n",
            1,
        )

    old_hack = (
        "            setMargin(R.id.qs_frame, TOP, topMargin)\n\n"
        "            // When Avium custom lockscreen is on, NSSL stays in this container (not moved to\n"
        "            // SharedNotificationContainer). Pin notifications to the right half in split shade.\n"
        "            if (splitShadeEnabled) {\n"
        "                connect(R.id.notification_stack_scroller, START, R.id.qs_edge_guideline, END)\n"
        "                connect(R.id.notification_stack_scroller, END, PARENT_ID, END)\n"
        "                setMargin(R.id.notification_stack_scroller, START, 0)\n"
        "                setMargin(R.id.notification_stack_scroller, END, 0)\n"
        "            }\n"
        "        }\n"
        "    }"
    )
    if old_hack in text:
        text = text.replace(
            old_hack,
            "            setMargin(R.id.qs_frame, TOP, topMargin)\n"
            "        }\n"
            "    }\n\n"
            f"    {marker}\n"
            "    private fun setNotificationsConstraints(constraintSet: ConstraintSet) {\n"
            "        if (mView.findViewById<View>(R.id.notification_stack_scroller) == null) {\n"
            "            return\n"
            "        }\n"
            "        val startConstraintId = if (splitShadeEnabled) R.id.qs_edge_guideline else PARENT_ID\n"
            "        val nsslId = R.id.notification_stack_scroller\n"
            "        constraintSet.apply {\n"
            "            connect(nsslId, START, startConstraintId, START)\n"
            "            connect(nsslId, END, PARENT_ID, END)\n"
            "            connect(nsslId, TOP, PARENT_ID, TOP)\n"
            "            setMargin(nsslId, START, if (splitShadeEnabled) 0 else panelMarginHorizontal)\n"
            "            setMargin(nsslId, END, panelMarginHorizontal)\n"
            "            setMargin(nsslId, TOP, topMargin)\n"
            "            setMargin(nsslId, BOTTOM, notificationsBottomMargin)\n"
            "        }\n"
            "    }",
            1,
        )
        if "setNotificationsConstraints(constraintSet)" not in text:
            text = text.replace(
                "        setQsConstraints(constraintSet)\n"
                "        setLargeScreenShadeHeaderConstraints(constraintSet)",
                "        setQsConstraints(constraintSet)\n"
                "        setNotificationsConstraints(constraintSet)\n"
                "        setLargeScreenShadeHeaderConstraints(constraintSet)",
                1,
            )
        write(path, text)
        return

    old = (
        "        setQsConstraints(constraintSet)\n"
        "        setLargeScreenShadeHeaderConstraints(constraintSet)\n"
        "        mView.applyConstraints(constraintSet)\n"
        "    }\n\n"
        "    private fun setLargeScreenShadeHeaderConstraints(constraintSet: ConstraintSet) {"
    )
    new = (
        "        setQsConstraints(constraintSet)\n"
        "        setNotificationsConstraints(constraintSet)\n"
        "        setLargeScreenShadeHeaderConstraints(constraintSet)\n"
        "        mView.applyConstraints(constraintSet)\n"
        "    }\n\n"
        "    private fun setLargeScreenShadeHeaderConstraints(constraintSet: ConstraintSet) {"
    )
    if old not in text:
        if "setNotificationsConstraints(constraintSet)" in text:
            print(f"[artistos-qs-vis] skip {path.name} NSSL constraints (method present)")
            return
        raise SystemExit(f"{path}: updateConstraints anchor missing")

    text = text.replace(old, new, 1)

    old_qs_end = (
        "            setMargin(R.id.qs_frame, TOP, topMargin)\n"
        "        }\n"
        "    }\n\n"
        "    private fun ensureAllViewsHaveIds(parentView: ViewGroup) {"
    )
    new_qs_end = (
        "            setMargin(R.id.qs_frame, TOP, topMargin)\n"
        "        }\n"
        "    }\n\n"
        f"    {marker}\n"
        "    private fun setNotificationsConstraints(constraintSet: ConstraintSet) {\n"
        "        if (mView.findViewById<View>(R.id.notification_stack_scroller) == null) {\n"
        "            return\n"
        "        }\n"
        "        val startConstraintId = if (splitShadeEnabled) R.id.qs_edge_guideline else PARENT_ID\n"
        "        val nsslId = R.id.notification_stack_scroller\n"
        "        constraintSet.apply {\n"
        "            connect(nsslId, START, startConstraintId, START)\n"
        "            connect(nsslId, END, PARENT_ID, END)\n"
        "            setMargin(nsslId, START, if (splitShadeEnabled) 0 else panelMarginHorizontal)\n"
        "            setMargin(nsslId, END, panelMarginHorizontal)\n"
        "            setMargin(nsslId, TOP, topMargin)\n"
        "            setMargin(nsslId, BOTTOM, notificationsBottomMargin)\n"
        "        }\n"
        "    }\n\n"
        "    private fun ensureAllViewsHaveIds(parentView: ViewGroup) {"
    )
    if old_qs_end not in text:
        raise SystemExit(f"{path}: setQsConstraints anchor missing")
    write(path, text.replace(old_qs_end, new_qs_end, 1))


def patch_qsc_split_shade_rounded_corners(path: Path) -> None:
    """Split shade: screen corner radius on scrim + top padding below rounded clip."""
    if not path.is_file():
        print(f"[artistos-qs-vis] skip missing {path.name}")
        return
    text = read(path)
    marker = "// AuroraOS: qs shade visibility fixes: split shade rounded corners"
    if marker in text:
        print(f"[artistos-qs-vis] skip {path.name} split shade rounded corners (already patched)")
        return

    if "mLargeScreenShadeHeaderHeight + mScrimCornerRadius" in text:
        print(f"[artistos-qs-vis] skip {path.name} split shade rounded corners (present)")
        return

    old_padding = (
        "        if (mSplitShadeEnabled) {\n"
        "            return keyguardShowing\n"
        "                    ? keyguardNotificationStaticPadding : 0;\n"
        "        }"
    )
    new_padding = (
        f"        {marker}\n"
        "        if (mSplitShadeEnabled) {\n"
        "            return keyguardShowing\n"
        "                    ? keyguardNotificationStaticPadding\n"
        "                    : mLargeScreenShadeHeaderHeight + mScrimCornerRadius;\n"
        "        }"
    )
    if old_padding not in text:
        if "mLargeScreenShadeHeaderHeight + mScrimCornerRadius" in text:
            print(f"[artistos-qs-vis] skip {path.name} split shade padding (present)")
        else:
            raise SystemExit(f"{path}: split shade top padding anchor missing")

    text = text.replace(old_padding, new_padding, 1)

    old_clip = (
        "        int radius = mScrimCornerRadius;\n"
        "        boolean clipStatusView = false;\n"
        "        mLastClipBounds.set(left, top, right, bottom);\n"
        "        if (mIsFullWidth) {\n"
        "            clipStatusView = qsVisible;\n"
        "            float screenCornerRadius =\n"
        "                    mRecordingController.isRecording() || mCastController.hasConnectedCastDevice()\n"
        "                            ? 0 : mScreenCornerRadius;\n"
        "            radius = (int) MathUtils.lerp(screenCornerRadius, mScrimCornerRadius,\n"
        "                    Math.min(top / (float) mScrimCornerRadius, 1f));\n\n"
        "            float bottomRadius = mSplitShadeEnabled ? screenCornerRadius : 0;\n"
        "            if (!getExpanded()) {\n"
        "                bottomRadius = calculateBottomCornerRadius(bottomRadius);\n"
        "            }\n"
        "            mScrimController.setNotificationBottomRadius(bottomRadius);\n"
        "        }"
    )
    new_clip = (
        "        int radius = mScrimCornerRadius;\n"
        "        boolean clipStatusView = false;\n"
        "        mLastClipBounds.set(left, top, right, bottom);\n"
        "        final float screenCornerRadius =\n"
        "                mRecordingController.isRecording() || mCastController.hasConnectedCastDevice()\n"
        "                        ? 0 : mScreenCornerRadius;\n"
        "        if (mSplitShadeEnabled) {\n"
        "            final int splitRadius = screenCornerRadius > 0\n"
        "                    ? (int) screenCornerRadius : mScrimCornerRadius;\n"
        "            radius = splitRadius;\n"
        "            float bottomRadius = screenCornerRadius > 0\n"
        "                    ? screenCornerRadius : mScrimCornerRadius;\n"
        "            if (!getExpanded()) {\n"
        "                bottomRadius = calculateBottomCornerRadius(bottomRadius);\n"
        "            }\n"
        "            mScrimController.setNotificationBottomRadius(bottomRadius);\n"
        "        } else if (mIsFullWidth) {\n"
        "            clipStatusView = qsVisible;\n"
        "            radius = (int) MathUtils.lerp(screenCornerRadius, mScrimCornerRadius,\n"
        "                    Math.min(top / (float) mScrimCornerRadius, 1f));\n\n"
        "            float bottomRadius = 0;\n"
        "            if (!getExpanded()) {\n"
        "                bottomRadius = calculateBottomCornerRadius(bottomRadius);\n"
        "            }\n"
        "            mScrimController.setNotificationBottomRadius(bottomRadius);\n"
        "        }"
    )
    if old_clip not in text:
        if "if (mSplitShadeEnabled) {\n            radius = (int) screenCornerRadius;" in text:
            print(f"[artistos-qs-vis] skip {path.name} split shade clip (present)")
            return
        raise SystemExit(f"{path}: applyClippingImmediately anchor missing")
    write(path, text.replace(old_clip, new_clip, 1))


def patch_notifications_qs_container_nssl_top_margin_restore(path: Path) -> None:
    """Restore split-shade NSSL topMargin aligned with QS (undo bad topMargin=0 upgrade)."""
    if not path.is_file():
        return
    text = read(path)
    for old in (
        "            // Split shade: NSSL is full-height; rounded clip arcs live in the header gap.\n"
        "            setMargin(nsslId, TOP, if (splitShadeEnabled) 0 else topMargin)\n",
        "            // Split shade: keep NSSL full-height so rounded clip arcs fit inside the view.\n"
        "            setMargin(nsslId, TOP, if (splitShadeEnabled) 0 else topMargin)\n",
    ):
        if old in text:
            text = text.replace(old, "            setMargin(nsslId, TOP, topMargin)\n", 1)
            write(path, text)
            print(f"[artistos-qs-vis] restored {path.name} split shade NSSL topMargin")
            return


def patch_bool_nubia_split_shade_rounded_corners(path: Path) -> None:
    if not path.is_file():
        print("[artistos-qs-vis] skip missing bools.xml")
        return
    text = read(path)
    if "config_nubia_split_shade_notification_rounded_corners" in text:
        print("[artistos-qs-vis] skip bools nubia split shade rounded corners (present)")
        return
    snippet = (
        "\n    <!-- Split-shade notification panel rounded-corner tweaks (Nubia overlay sets true). -->\n"
        '    <bool name="config_nubia_split_shade_notification_rounded_corners">false</bool>\n'
    )
    old = '    <bool name="volume_dialog_ringer_drawer_should_open_to_the_side">false</bool>\n</resources>\n'
    new = (
        '    <bool name="volume_dialog_ringer_drawer_should_open_to_the_side">false</bool>\n'
        + snippet
        + "</resources>\n"
    )
    if old in text:
        write(path, text.replace(old, new, 1))
        print(f"[artistos-qs-vis] patched {path.name} nubia split shade rounded corners")
        return
    # Voltage 17: extra bools after volume_dialog; insert before </resources>
    if "</resources>" not in text:
        raise SystemExit(f"{path}: missing </resources> for nubia split shade bool")
    write(path, text.replace("</resources>", snippet + "</resources>", 1))
    print(f"[artistos-qs-vis] patched {path.name} nubia split shade rounded corners (fallback)")


def patch_qsc_nubia_split_shade_rounded_corners(path: Path) -> None:
    """Nubia-only split shade scrim bottom radius; scrim top stays at `top`."""
    if not path.is_file():
        print(f"[artistos-qs-vis] skip missing {path.name}")
        return
    text = read(path)
    if "mNubiaSplitShadeRoundedCorners" in text:
        print(f"[artistos-qs-vis] skip {path.name} nubia split shade corners (present)")
        return

    text = text.replace(
        "    private boolean mSplitShadeEnabled;\n",
        "    private boolean mSplitShadeEnabled;\n"
        "    private boolean mNubiaSplitShadeRoundedCorners;\n",
        1,
    )
    text = text.replace(
        "        mDistanceForFullShadeTransition = mResources.getDimensionPixelSize(\n"
        "                R.dimen.lockscreen_shade_qs_transition_distance);\n"
        "    }\n",
        "        mDistanceForFullShadeTransition = mResources.getDimensionPixelSize(\n"
        "                R.dimen.lockscreen_shade_qs_transition_distance);\n"
        "        mNubiaSplitShadeRoundedCorners = mResources.getBoolean(\n"
        "                R.bool.config_nubia_split_shade_notification_rounded_corners);\n"
        "    }\n",
        1,
    )

    # Revert any scrim top offset experiments back to stock `top`.
    for old_bounds, label in (
        (
            "        final int notificationsScrimBottom = mSplitShadeEnabled ? bottom : bottom + radius;\n"
            "        // AuroraOS: push notification scrim top down in split shade; NSSL/cards stay aligned.\n"
            "        final int scrimTop = mSplitShadeEnabled\n"
            "                ? top + mResources.getDimensionPixelSize(\n"
            "                        R.dimen.split_shade_notifications_scrim_top_inset)\n"
            "                : top;\n"
            "        mScrimController.setNotificationsBounds(left, scrimTop, right, notificationsScrimBottom);",
            "30dp inset",
        ),
        (
            "        final int notificationsScrimBottom = mSplitShadeEnabled ? bottom : bottom + radius;\n"
            "        // AuroraOS: split shade scrim extends upward so top corner arcs render above the\n"
            "        // aligned NSSL top; bottom edge stays at `bottom`, notifications are not moved.\n"
            "        final int scrimTop = mSplitShadeEnabled ? top - radius : top;\n"
            "        mScrimController.setNotificationsBounds(left, scrimTop, right, notificationsScrimBottom);",
            "upward extend",
        ),
    ):
        if old_bounds in text:
            text = text.replace(
                old_bounds,
                "        final int notificationsScrimBottom = mSplitShadeEnabled ? bottom : bottom + radius;\n"
                "        mScrimController.setNotificationsBounds(left, top, right, notificationsScrimBottom);",
                1,
            )
            print(f"[artistos-qs-vis] reverted {path.name} scrim top ({label})")

    old_bottom = (
        "            mScrimController.setNotificationBottomRadius(bottomRadius);\n"
        "        }\n"
        "        if (isQsFragmentCreated()) {"
    )
    new_bottom = (
        "            mScrimController.setNotificationBottomRadius(bottomRadius);\n"
        "        } else if (mSplitShadeEnabled && mNubiaSplitShadeRoundedCorners) {\n"
        "            mScrimController.setNotificationBottomRadius(mScrimCornerRadius);\n"
        "        }\n"
        "        if (isQsFragmentCreated()) {"
    )
    if old_bottom not in text:
        text = text.replace(
            "        } else if (mSplitShadeEnabled) {\n"
            "            mScrimController.setNotificationBottomRadius(mScrimCornerRadius);\n"
            "        }\n",
            "        } else if (mSplitShadeEnabled && mNubiaSplitShadeRoundedCorners) {\n"
            "            mScrimController.setNotificationBottomRadius(mScrimCornerRadius);\n"
            "        }\n",
            1,
        )
    else:
        text = text.replace(old_bottom, new_bottom, 1)

    old_nssl = (
        "            int nsslTop = getNotificationsClippingTopBounds(top);\n"
        "            if (mSplitShadeEnabled\n"
        "                    && !mPanelViewControllerLazy.get().isExpandingFromHeadsUp()) {\n"
        "                // Top corner arcs live in the header gap; stack content stays below.\n"
        "                nsslTop = radius;\n"
        "            }\n"
        "            int nsslBottom = bottom - mNotificationStackScrollLayoutController.getTop();"
    )
    if old_nssl in text:
        text = text.replace(
            old_nssl,
            "            int nsslTop = getNotificationsClippingTopBounds(top);\n"
            "            int nsslBottom = bottom - mNotificationStackScrollLayoutController.getTop();",
            1,
        )

    write(path, text)


def patch_qsc_split_shade_left_clip(path: Path) -> None:
    if not path.is_file():
        print(f"[artistos-qs-vis] skip missing {path.name}")
        return
    text = read(path)
    marker = "// AuroraOS: qs shade visibility fixes: split shade left clip at QS edge"
    if marker in text:
        print(f"[artistos-qs-vis] skip {path.name} split shade left clip (already patched)")
        return
    old = (
        "    private int calculateLeftClippingBound() {\n"
        "        if (mIsFullWidth) {"
    )
    new = (
        "    private int calculateLeftClippingBound() {\n"
        f"        {marker}\n"
        "        if (mSplitShadeEnabled && mQsFrame != null) {\n"
        "            return (int) mQsFrame.getRight() + mDisplayLeftInset;\n"
        "        }\n"
        "        if (mIsFullWidth) {"
    )
    if old not in text:
        if "mQsFrame.getRight()" in text:
            print(f"[artistos-qs-vis] skip {path.name} split shade left clip (guard present)")
            return
        raise SystemExit(f"{path}: calculateLeftClippingBound anchor missing")
    write(path, text.replace(old, new, 1))


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SystemUI-src-root>")
    root = Path(sys.argv[1])
    patch_qs_fragment_compose_view_model(
        root
        / "src/com/android/systemui/qs/composefragment/viewmodel/QSFragmentComposeViewModel.kt"
    )
    patch_shared_notification_container_view_model(
        root
        / "src/com/android/systemui/statusbar/notification/stack/ui/viewmodel/"
        "SharedNotificationContainerViewModel.kt"
    )
    patch_notification_panel_view_controller(
        root / "src/com/android/systemui/shade/NotificationPanelViewController.java"
    )
    patch_npvc_split_shade_full_width(
        root / "src/com/android/systemui/shade/NotificationPanelViewController.java"
    )
    patch_notifications_qs_container_nssl_constraints(
        root / "src/com/android/systemui/shade/NotificationsQSContainerController.kt"
    )
    patch_notifications_qs_container_nssl_top_margin_restore(
        root / "src/com/android/systemui/shade/NotificationsQSContainerController.kt"
    )
    patch_bool_nubia_split_shade_rounded_corners(
        root / "res/values/bools.xml"
    )
    patch_qsc_nubia_split_shade_rounded_corners(
        root / "src/com/android/systemui/shade/QuickSettingsControllerImpl.java"
    )
    patch_qsc_split_shade_left_clip(
        root / "src/com/android/systemui/shade/QuickSettingsControllerImpl.java"
    )

    # Self-check when run from a full AuroraAOSP tree.
    repo = root.parents[4]
    verify_py = repo / "vendor/auroraos/systemui/patches/verify_qs_shade_landscape_fix.py"
    if verify_py.is_file():
        import subprocess

        subprocess.run(
            [sys.executable, str(verify_py), str(root), str(repo)],
            check=True,
        )


if __name__ == "__main__":
    main()
