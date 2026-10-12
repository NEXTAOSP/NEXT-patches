#!/usr/bin/env python3
"""EvolutionX dual shade xor for aurora_qs_framework==3.

Portrait/landscape Separate: left=notifications, right=QS (xor until shade closes).
Combined: stock stacked shade. Does not use scene_container or Secure.dual_shade.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: EvolutionX dual shade xor"


def patch(path: Path) -> int:
    if not path.is_file():
        print(f"[evo-dual-shade] missing {path}")
        return 1
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[evo-dual-shade] already patched {path.name}")
        return 0

    # --- fields next to one-finger pulldown ---
    field_anchor = (
        "    // AuroraOS: one-finger QS pulldown\n"
        "    private int mOneFingerQuickSettingsIntercept;\n"
        "    private ContentObserver mOneFingerQuickSettingsInterceptObserver;\n"
    )
    if field_anchor not in text:
        print("[evo-dual-shade] ERROR: one-finger field anchor missing", file=sys.stderr)
        return 1
    field_insert = (
        field_anchor
        + f"\n    // {MARKER}\n"
        + "    private int mAuroraQsFramework;\n"
        + "    private boolean mEvoDualShadePortraitSeparate;\n"
        + "    private boolean mEvoDualShadeLandscapeSeparate;\n"
        + "    private ContentObserver mEvoDualShadeObserver;\n"
        + "    private boolean mSwipeInProgress;\n"
        + "    private boolean mLastSwipeToQs;\n"
        + "    private void refreshEvoDualShadeSettings() {\n"
        + "        android.content.ContentResolver cr =\n"
        + "                mPanelView.getContext().getContentResolver();\n"
        + "        mAuroraQsFramework = Settings.System.getIntForUser(\n"
        + "                cr, Settings.System.AURORA_QS_FRAMEWORK, 0, UserHandle.USER_CURRENT);\n"
        + "        mEvoDualShadePortraitSeparate = Settings.System.getIntForUser(\n"
        + "                cr, Settings.System.AURORA_DUAL_SHADE_PORTRAIT, 1, UserHandle.USER_CURRENT) != 0;\n"
        + "        mEvoDualShadeLandscapeSeparate = Settings.System.getIntForUser(\n"
        + "                cr, Settings.System.AURORA_DUAL_SHADE_LANDSCAPE, 0, UserHandle.USER_CURRENT) != 0;\n"
        + "    }\n"
        + "    public boolean isEvoDualShadeSeparate() {\n"
        + "        if (mAuroraQsFramework != 3) {\n"
        + "            return false;\n"
        + "        }\n"
        + "        if (mResources == null) {\n"
        + "            return mEvoDualShadePortraitSeparate;\n"
        + "        }\n"
        + "        boolean landscape = mResources.getConfiguration().orientation\n"
        + "                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;\n"
        + "        return landscape ? mEvoDualShadeLandscapeSeparate : mEvoDualShadePortraitSeparate;\n"
        + "    }\n"
        + "    public boolean isEvoDualShadeShowingQs() {\n"
        + "        return isEvoDualShadeSeparate()\n"
        + "                && mBarState == StatusBarState.SHADE\n"
        + "                && (isExpandImmediate() || mLastSwipeToQs);\n"
        + "    }\n"
        + "    public void applyEvoDualShadeFromDown(float x, float panelWidth, boolean rtl) {\n"
        + "        if (!isEvoDualShadeSeparate() || mBarState != StatusBarState.SHADE) {\n"
        + "            return;\n"
        + "        }\n"
        + "        if (panelWidth <= 0f) {\n"
        + "            return;\n"
        + "        }\n"
        + "        boolean showQs = rtl ? x < panelWidth / 2f : x >= panelWidth / 2f;\n"
        + "        mLastSwipeToQs = showQs;\n"
        + "        setExpandImmediate(showQs);\n"
        + "        mNotificationStackScrollLayoutController.setShouldShowShelfOnly(showQs);\n"
        + "        updateQsState();\n"
        + "    }\n"
        + "    public void onEvoDualShadeClosed() {\n"
        + "        mLastSwipeToQs = false;\n"
        + "        setExpandImmediate(false);\n"
        + "        updateQsState();\n"
        + "    }\n"
    )
    text = text.replace(field_anchor, field_insert, 1)

    # --- observer registration next to one-finger observer ---
    obs_anchor = (
        "        mOneFingerQuickSettingsInterceptObserver.onChange(true);\n"
    )
    if obs_anchor not in text:
        print("[evo-dual-shade] ERROR: observer seed anchor missing", file=sys.stderr)
        return 1
    obs_insert = (
        "        mOneFingerQuickSettingsInterceptObserver.onChange(true);\n"
        f"\n        // {MARKER}\n"
        "        mEvoDualShadeObserver = new ContentObserver(null) {\n"
        "            @Override\n"
        "            public void onChange(boolean selfChange) {\n"
        "                refreshEvoDualShadeSettings();\n"
        "            }\n"
        "        };\n"
        "        android.content.ContentResolver evoCr =\n"
        "                mPanelView.getContext().getContentResolver();\n"
        "        evoCr.registerContentObserver(\n"
        "                Settings.System.getUriFor(Settings.System.AURORA_QS_FRAMEWORK),\n"
        "                false, mEvoDualShadeObserver, UserHandle.USER_ALL);\n"
        "        evoCr.registerContentObserver(\n"
        "                Settings.System.getUriFor(Settings.System.AURORA_DUAL_SHADE_PORTRAIT),\n"
        "                false, mEvoDualShadeObserver, UserHandle.USER_ALL);\n"
        "        evoCr.registerContentObserver(\n"
        "                Settings.System.getUriFor(Settings.System.AURORA_DUAL_SHADE_LANDSCAPE),\n"
        "                false, mEvoDualShadeObserver, UserHandle.USER_ALL);\n"
        "        mEvoDualShadeObserver.onChange(true);\n"
    )
    text = text.replace(obs_anchor, obs_insert, 1)

    # --- isOpenQsEvent: half-screen when legacy split on ---
    open_qs_switch = (
        "        switch (mOneFingerQuickSettingsIntercept) {\n"
        "            case 1: // Right edge → QS (left → notifications)\n"
        "                showQsOverride = isRtl ? x < region : w - region < x;\n"
        "                break;\n"
        "            case 2: // Left edge → QS\n"
        "                showQsOverride = isRtl ? w - region < x : x < region;\n"
        "                break;\n"
        "            case 3: // Entire status bar → QS\n"
        "                showQsOverride = true;\n"
        "                break;\n"
        "            default:\n"
        "                break;\n"
        "        }\n"
        "        showQsOverride &= mBarState == StatusBarState.SHADE;\n"
    )
    if open_qs_switch not in text:
        print("[evo-dual-shade] ERROR: isOpenQsEvent switch missing", file=sys.stderr)
        return 1
    open_qs_new = (
        f"        // {MARKER}\n"
        "        if (isEvoDualShadeSeparate() && mBarState == StatusBarState.SHADE) {\n"
        "            final float halfRegion = w / 2.f;\n"
        "            showQsOverride = isRtl ? x < halfRegion : w - halfRegion < x;\n"
        "        } else {\n"
        "        switch (mOneFingerQuickSettingsIntercept) {\n"
        "            case 1: // Right edge → QS (left → notifications)\n"
        "                showQsOverride = isRtl ? x < region : w - region < x;\n"
        "                break;\n"
        "            case 2: // Left edge → QS\n"
        "                showQsOverride = isRtl ? w - region < x : x < region;\n"
        "                break;\n"
        "            case 3: // Entire status bar → QS\n"
        "                showQsOverride = true;\n"
        "                break;\n"
        "            default:\n"
        "                break;\n"
        "        }\n"
        "        showQsOverride &= mBarState == StatusBarState.SHADE;\n"
        "        }\n"
    )
    text = text.replace(open_qs_switch, open_qs_new, 1)

    # --- shouldQuickSettingsIntercept: don't steal left-side pulls when legacy on ---
    sqi_sig = "    public boolean shouldQuickSettingsIntercept(float x, float y, float yDiff,"
    # find method start and inject early return after signature block
    idx = text.find(sqi_sig)
    if idx < 0:
        print("[evo-dual-shade] ERROR: shouldQuickSettingsIntercept missing", file=sys.stderr)
        return 1
    # Find first `{` after signature
    brace = text.find("{", idx)
    if brace < 0:
        return 1
    early = (
        "{\n"
        f"        // {MARKER}: left half must open notifications-only shade\n"
        "        if (isEvoDualShadeSeparate() && mBarState == StatusBarState.SHADE) {\n"
        "            return false;\n"
        "        }\n"
    )
    text = text[:brace] + early + text[brace + 1 :]

    # --- handleTouch: shelf-only / expand-immediate for right half ---
    handle_touch_old = (
        "        if (action == MotionEvent.ACTION_DOWN && isFullyCollapsed && isExpansionEnabled()) {\n"
        "            mTwoFingerExpandPossible = true;\n"
        "        }\n"
        "        if (mTwoFingerExpandPossible && isOpenQsEvent(event) && isInStatusBar) {\n"
        "            mMetricsLogger.count(COUNTER_PANEL_OPEN_QS, 1);\n"
        "            setExpandImmediate(true);\n"
        "            mNotificationStackScrollLayoutController.setShouldShowShelfOnly(!mSplitShadeEnabled);\n"
    )
    if handle_touch_old not in text:
        print("[evo-dual-shade] ERROR: handleTouch two-finger block missing", file=sys.stderr)
        return 1
    handle_touch_new = (
        "        if (action == MotionEvent.ACTION_DOWN && isFullyCollapsed && isExpansionEnabled()) {\n"
        "            mTwoFingerExpandPossible = true;\n"
        f"            // {MARKER}\n"
        "            if (isEvoDualShadeSeparate()) {\n"
        "                boolean shouldOpenQs = isOpenQsEvent(event) && isInStatusBar;\n"
        "                setExpandImmediate(shouldOpenQs);\n"
        "                mNotificationStackScrollLayoutController.setShouldShowShelfOnly(shouldOpenQs);\n"
        "                updateQsState();\n"
        "            }\n"
        "        }\n"
        "        if (!isEvoDualShadeSeparate()\n"
        "                && mTwoFingerExpandPossible && isOpenQsEvent(event) && isInStatusBar) {\n"
        "            mMetricsLogger.count(COUNTER_PANEL_OPEN_QS, 1);\n"
        "            setExpandImmediate(true);\n"
        "            mNotificationStackScrollLayoutController.setShouldShowShelfOnly(!mSplitShadeEnabled);\n"
    )
    text = text.replace(handle_touch_old, handle_touch_new, 1)

    # Also raise status-bar hit slop when legacy split (optional but matches InfinityX)
    status_bar_old = (
        "        boolean isInStatusBar = event.getY(event.getActionIndex()) < mStatusBarMinHeight;\n"
    )
    if status_bar_old in text:
        text = text.replace(
            status_bar_old,
            f"        // {MARKER}\n"
            "        float statusBarThreshold = isEvoDualShadeSeparate()\n"
            "                && mBarState == StatusBarState.SHADE\n"
            "                ? mStatusBarMinHeight * 2.0f : mStatusBarMinHeight;\n"
            "        boolean isInStatusBar = event.getY(event.getActionIndex()) < statusBarThreshold;\n",
            1,
        )

    path.write_text(text, encoding="utf-8")
    print(f"[evo-dual-shade] patched {path}")
    return 0



def apply_evo_qsci_behavior(path: Path) -> None:
    """Align live QSCI with InfinityX QSCI (xor visibility, handleTouch, alpha reset).

    Voltage Compose QS treats setInSplitShade as AOSP landscape two-pane, so portrait
    must NOT call setInSplitShade(true). EvoX / AxionOS trees here have no this feature.
    """
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    orig = text
    marker = "EvolutionX: once the shade is open, NPVC owns the gesture"
    if marker not in text and "if (isTrackpadThreeFingerSwipe(event)) {\n            return false;\n        }\n        boolean isSwipeDisabled" in text:
        text = text.replace(
            "        if (isTrackpadThreeFingerSwipe(event)) {\n            return false;\n        }\n        boolean isSwipeDisabled",
            "        if (isTrackpadThreeFingerSwipe(event)) {\n            return false;\n        }\n"
            "        // EvolutionX: once the shade is open, NPVC owns the gesture (xor QS vs notifications).\n"
            "        if (isEvoDualShadeSeparate() && mBarState == StatusBarState.SHADE) {\n"
            "            if (!isFullyCollapsed) {\n"
            "                return false;\n"
            "            }\n"
            "        }\n"
            "        boolean isSwipeDisabled",
            1,
        )
    text = text.replace(
        "            boolean isQsVisible = isExpandImmediate() || mLastSwipeToQs;",
        "            boolean isQsVisible = isExpandImmediate();",
    )
    text = text.replace(
        "        } else if (mQsFrame != null && !mSplitShadeEnabled) {\n"
        "            mQsFrame.setTranslationY(0f);\n"
        "            mQsFrame.setAlpha(1.0f);\n"
        "        }",
        "        } else if (mQsFrame != null) {\n"
        "            mQsFrame.setTranslationY(0f);\n"
        "            mQsFrame.setAlpha(1.0f);\n"
        "        }",
    )
    text = text.replace(
        "        if (!isFullyCollapsed && !isShadeOrQsHeightAnimationRunning\n"
        "                && !isEvoDualShadeSeparate()) {\n"
        "            handleDown(event);\n"
        "        }",
        "        if (!isFullyCollapsed && !isShadeOrQsHeightAnimationRunning) {\n"
        "            handleDown(event);\n"
        "        }",
    )
    text = text.replace(
        "            mQs.setInSplitShade(mSplitShadeEnabled || isEvoDualShadeSeparate());",
        "            mQs.setInSplitShade(mSplitShadeEnabled);",
    )
    clip_old = (
        "            mVisible = qsVisible;\n"
        "            ScrimUtils.get().setQsVisible(mVisible);\n"
        "            mQs.setQsVisible(qsVisible);\n"
    )
    clip_new = (
        "            mVisible = qsVisible;\n"
        "            ScrimUtils.get().setQsVisible(mVisible);\n"
        "            boolean composeQsVisible = qsVisible;\n"
        "            if (isEvoDualShadeSeparate() && mBarState == StatusBarState.SHADE) {\n"
        "                composeQsVisible = qsVisible && isEvoDualShadeShowingQs();\n"
        "            }\n"
        "            mQs.setQsVisible(composeQsVisible);\n"
    )
    if clip_old in text:
        text = text.replace(clip_old, clip_new, 1)
    fancy_old = "                        qsVisible && !mSplitShadeEnabled,\n"
    fancy_new = "                        qsVisible && !mSplitShadeEnabled && !isEvoDualShadeSeparate(),\n"
    if fancy_old in text:
        text = text.replace(fancy_old, fancy_new, 1)
    if "private void updateQsSplitShadeState()" not in text:
        text = text.replace(
            "    void setBarState(int barState) {\n        mBarState = barState;\n    }",
            "    void setBarState(int barState) {\n"
            "        mBarState = barState;\n"
            "        updateQsSplitShadeState();\n"
            "    }\n\n"
            "    private void updateQsSplitShadeState() {\n"
            "        if (mQs != null) {\n"
            "            mQs.setInSplitShade(mSplitShadeEnabled);\n"
            "        }\n"
            "    }",
            1,
        )
    if "updateQsSplitShadeState();" not in text.split("void updateResources()")[1][:400] if "void updateResources()" in text else "":
        text = text.replace(
            "        mSplitShadeEnabled = mSplitShadeStateController.shouldUseSplitNotificationShade(mResources);\n"
            "        if (mQs != null) {\n"
            "            mQs.setInSplitShade(mSplitShadeEnabled);\n"
            "        }",
            "        mSplitShadeEnabled = mSplitShadeStateController.shouldUseSplitNotificationShade(mResources);\n"
            "        updateQsSplitShadeState();",
            1,
        )
    xor_anchor = "        mQs.setExpanded(getExpanded());\n"
    xor_body = (
        xor_anchor
        + "        // PlasmaOS: EvolutionX dual shade — show QS xor notifications, not stacked pull.\n"
        + "        if (isEvoDualShadeSeparate() && mBarState == StatusBarState.SHADE) {\n"
        + "            boolean isQsVisible = isEvoDualShadeShowingQs();\n"
        + "            int qsVisibility = isQsVisible ? android.view.View.VISIBLE : android.view.View.GONE;\n"
        + "            int nsslVisibility = isQsVisible ? android.view.View.GONE : android.view.View.VISIBLE;\n"
        + "            if (mQsFrame != null && mQsFrame.getVisibility() != qsVisibility) {\n"
        + "                mQsFrame.setVisibility(qsVisibility);\n"
        + "            }\n"
        + "            if (mQs.getView() != null && mQs.getView().getVisibility() != qsVisibility) {\n"
        + "                mQs.getView().setVisibility(qsVisibility);\n"
        + "            }\n"
        + "            mQs.setQsVisible(isQsVisible);\n"
        + "            mNotificationStackScrollLayoutController.setShouldShowShelfOnly(isQsVisible);\n"
        + "            if (mNotificationStackScrollLayoutController.getView() != null\n"
        + "                    && mNotificationStackScrollLayoutController.getView().getVisibility()\n"
        + "                    != nsslVisibility) {\n"
        + "                mNotificationStackScrollLayoutController.getView().setVisibility(nsslVisibility);\n"
        + "            }\n"
        + "        } else {\n"
        + "            if (mQsFrame != null && mQsFrame.getVisibility() != android.view.View.VISIBLE) {\n"
        + "                mQsFrame.setVisibility(android.view.View.VISIBLE);\n"
        + "            }\n"
        + "            if (mQs.getView() != null && mQs.getView().getVisibility() != android.view.View.VISIBLE) {\n"
        + "                mQs.getView().setVisibility(android.view.View.VISIBLE);\n"
        + "            }\n"
        + "            if (mNotificationStackScrollLayoutController.getView() != null\n"
        + "                    && mNotificationStackScrollLayoutController.getView().getVisibility()\n"
        + "                    != android.view.View.VISIBLE) {\n"
        + "                mNotificationStackScrollLayoutController.getView().setVisibility(\n"
        + "                        android.view.View.VISIBLE);\n"
        + "            }\n"
        + "        }\n"
    )
    if "show QS xor notifications" not in text and xor_anchor in text:
        # Only first updateQsState occurrence
        idx = text.find("    void updateQsState()")
        if idx >= 0:
            sub = text[idx:]
            if xor_anchor in sub:
                text = text[:idx] + sub.replace(xor_anchor, xor_body, 1)
    if text != orig:
        path.write_text(text, encoding="utf-8")
        print(f"[evo-dual-shade] applied EvolutionX QSCI behavior {path.name}")


def patch_npvc(path: Path) -> None:
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    orig = text
    marker = "mQsController.isEvoDualShadeSeparate()"
    already = marker in text
    if already:
        print(f"[evo-dual-shade] NPVC already has portrait split hooks; applying upgrades")
    old = (
        "            if (mSplitShadeEnabled) {\n"
        "                // Quick settings are not on the top of the notifications\n"
        "                // when in split shade mode (they are on the left side),\n"
        "                // so we should not add a padding for them\n"
        "                stackScrollerPadding = 0;\n"
        "            } else {"
    )
    new = (
        "            if (mSplitShadeEnabled || (mQsController.isEvoDualShadeSeparate()\n"
        "                    && mBarState == StatusBarState.SHADE)) {\n"
        "                // Quick settings are not stacked above notifications in split modes\n"
        "                stackScrollerPadding = 0;\n"
        "            } else {"
    )
    if old in text:
        text = text.replace(old, new, 1)
    old2 = (
        "            if (mSplitShadeEnabled) {\n"
        "                qsExpansionFraction = 1;\n"
        "            } else if (isKeyguardShowing()) {"
    )
    new2 = (
        "            if (mSplitShadeEnabled) {\n"
        "                qsExpansionFraction = 1;\n"
        "            } else if (mQsController.isEvoDualShadeSeparate()\n"
        "                    && mBarState == StatusBarState.SHADE) {\n"
        "                qsExpansionFraction = (mQsController.isExpandImmediate()\n"
        "                        || mQsController.getExpanded()) ? getExpandedFraction() : 0;\n"
        "            } else if (isKeyguardShowing()) {"
    )
    if old2 in text:
        text = text.replace(old2, new2, 1)
    old3 = (
        "        if (state == STATE_OPEN && mCurrentPanelState != state) {\n"
        "            mQsController.setExpandImmediate(false);\n"
    )
    new3 = (
        "        if (state == STATE_OPEN && mCurrentPanelState != state) {\n"
        "            if (!mQsController.isEvoDualShadeSeparate()) {\n"
        "                mQsController.setExpandImmediate(false);\n"
        "            }\n"
    )
    if old3 in text:
        text = text.replace(old3, new3, 1)
    fling_old = (
        "        // expandImmediate should be always reset at the end of animation\n"
        "        mQsController.setExpandImmediate(false);\n"
    )
    fling_new = (
        "        // expandImmediate should be always reset at the end of animation\n"
        "        if (!mQsController.isEvoDualShadeSeparate()) {\n"
        "            mQsController.setExpandImmediate(false);\n"
        "        }\n"
    )
    if fling_old in text:
        text = text.replace(fling_old, fling_new, 1)
    shelf_old = (
        "        setShowShelfOnly(false);\n"
        "        mQsController.setTwoFingerExpandPossible(false);\n"
    )
    shelf_new = (
        "        if (!mQsController.isEvoDualShadeShowingQs()) {\n"
        "            setShowShelfOnly(false);\n"
        "        }\n"
        "        mQsController.setTwoFingerExpandPossible(false);\n"
    )
    if shelf_old in text:
        text = text.replace(shelf_old, shelf_new, 1)
    old4 = (
        "        if (state == STATE_CLOSED) {\n"
        "            mQsController.setExpandImmediate(false);\n"
    )
    new4 = (
        "        if (state == STATE_CLOSED) {\n"
        "            mQsController.onEvoDualShadeClosed();\n"
        "            mQsController.setExpandImmediate(false);\n"
    )
    if old4 in text and "onEvoDualShadeClosed" not in text:
        text = text.replace(old4, new4, 1)
    if "applyEvoDualShadeFromDown" not in text:
        text = text.replace(
            "            mCollapsedOnDown = isFullyCollapsed();\n"
            "            mQsController.setCollapsedOnDown(mCollapsedOnDown);\n",
            "            mCollapsedOnDown = isFullyCollapsed();\n"
            "            mQsController.setCollapsedOnDown(mCollapsedOnDown);\n"
            "            if (mCollapsedOnDown && mView != null) {\n"
            "                mQsController.applyEvoDualShadeFromDown(\n"
            "                        mDownX, mView.getWidth(), mView.isLayoutRtl());\n"
            "            }\n",
            1,
        )
    avium_force_vis = (
        "            mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                    1f, \"Avium custom lockscreen shade open\");\n"
        "            nssl.setVisibility(View.VISIBLE);\n"
        "            if (nssl.getAlpha() == 0f) {\n"
        "                nssl.setAlpha(1f);\n"
        "            }\n"
    )
    avium_keep_xor = (
        "            mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                    1f, \"Avium custom lockscreen shade open\");\n"
        "            if (mQsController == null || !mQsController.isEvoDualShadeShowingQs()) {\n"
        "                nssl.setVisibility(View.VISIBLE);\n"
        "                if (nssl.getAlpha() == 0f) {\n"
        "                    nssl.setAlpha(1f);\n"
        "                }\n"
        "            }\n"
    )
    if avium_force_vis in text:
        text = text.replace(avium_force_vis, avium_keep_xor)
    if text != orig:
        path.write_text(text, encoding="utf-8")
        print(f"[evo-dual-shade] patched {path.name}")


def main() -> int:
    if len(sys.argv) < 2:
        print(f"usage: {sys.argv[0]} <SOURCE_DIR>", file=sys.stderr)
        return 2
    root = Path(sys.argv[1])
    qsci = (
        root
        / "frameworks/base/packages/SystemUI/src/com/android/systemui"
        / "shade/QuickSettingsControllerImpl.java"
    )
    npvc = (
        root
        / "frameworks/base/packages/SystemUI/src/com/android/systemui"
        / "shade/NotificationPanelViewController.java"
    )
    rc = patch(qsci)
    if rc != 0:
        return rc
    apply_evo_qsci_behavior(qsci)
    patch_npvc(npvc)
    return rc


if __name__ == "__main__":
    raise SystemExit(main())
