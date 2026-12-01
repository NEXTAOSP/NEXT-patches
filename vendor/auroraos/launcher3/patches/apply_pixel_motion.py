#!/usr/bin/env python3
"""Install Pixel Motion Suite desktop animation helpers into Launcher3.

Copies vendor truth-source under launcher3/pixelmotion into
packages/apps/Launcher3/src/com/android/launcher3/pixelmotion/ and applies
idempotent MARKER patches for call sites. Checklist:
docs/features/20261122-pixel-motion-suite-motion-checklist.md

Mutual exclusion: when LAUNCHER_PIXEL_MOTION=1, ColorOS app-transition spring
must be off (enforced by apply-plasma-avium-large-folders.sh / toggles docs).
"""
from __future__ import annotations

import re
import shutil
import sys
from pathlib import Path

MARKER = "AuroraOS: PixelMotionSuite motion"
VENDOR_REL = Path("vendor/auroraos/launcher3/pixelmotion/src/com/android/launcher3/pixelmotion")


def copy_sources(repo: Path, launcher: Path) -> None:
    src = repo / VENDOR_REL
    if not src.is_dir():
        raise SystemExit(f"missing vendor sources: {src}")
    dst = launcher / "src/com/android/launcher3/pixelmotion"
    dst.mkdir(parents=True, exist_ok=True)
    for path in sorted(src.glob("*.java")):
        target = dst / path.name
        data = path.read_text(encoding="utf-8")
        if target.is_file() and target.read_text(encoding="utf-8") == data:
            print(f"[pixel-motion] up-to-date {path.name}")
            continue
        target.write_text(data, encoding="utf-8")
        print(f"[pixel-motion] installed {path.name}")


def ensure_once(path: Path, marker: str, anchor: str, insert: str, *, after: bool = True) -> None:
    text = path.read_text(encoding="utf-8")
    if marker in text:
        print(f"[pixel-motion] already patched {path.name} ({marker.split()[-1]})")
        return
    if anchor not in text:
        raise SystemExit(f"{path}: anchor not found for {marker}")
    if after:
        text = text.replace(anchor, anchor + insert, 1)
    else:
        text = text.replace(anchor, insert + anchor, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[pixel-motion] patched {path.name}")


def patch_strings(launcher: Path) -> None:
    path = launcher / "res/values/strings.xml"
    text = path.read_text(encoding="utf-8")
    if "pixel_motion_icon_title" in text:
        print("[pixel-motion] strings already present")
        return
    anchor = "</resources>"
    if anchor not in text:
        raise SystemExit(f"{path}: </resources> missing")
    block = f"""
    <!-- {MARKER} settings labels -->
    <string name="pixel_motion_section_title">Pixel Motion</string>
    <string name="pixel_motion_icon_title">App open/close animation</string>
    <string name="pixel_motion_icon_summary">Android 10-style icon motion, fling, and layered icons</string>
    <string name="pixel_motion_workspace_title">Workspace rise and sink</string>
    <string name="pixel_motion_workspace_summary">Desktop icons shift when opening or returning home</string>
    <string name="pixel_motion_page_title">Page overshoot</string>
    <string name="pixel_motion_page_summary">Home screens gently overshoot then settle when paging</string>
"""
    path.write_text(text.replace(anchor, block + anchor, 1), encoding="utf-8")
    print("[pixel-motion] patched strings.xml")


def patch_abs_swipe(launcher: Path) -> None:
    path = launcher / "quickstep/src/com/android/quickstep/AbsSwipeUpHandler.java"
    text = path.read_text(encoding="utf-8")
    if MARKER in text and "HomeFling.diagonalSwitch" in text:
        print("[pixel-motion] AbsSwipeUpHandler already patched")
        return
    if "import com.android.launcher3.pixelmotion.HomeFling;" not in text:
        anchor = "import com.android.launcher3.Utilities;\n"
        if anchor not in text:
            raise SystemExit(f"{path}: Utilities import anchor missing")
        text = text.replace(
            anchor,
            anchor + f"import com.android.launcher3.pixelmotion.HomeFling; // {MARKER}\n"
            f"import com.android.launcher3.pixelmotion.PixelMotionPrefs; // {MARKER}\n",
            1,
        )
    # After willGoToNewTask ? NEW_TASK : getHomeTarget() in fling-Y path
    old = "        return willGoToNewTask ? NEW_TASK : getHomeTarget();\n    }\n\n    private GestureEndTarget calculateEndTargetForNonFling("
    if old not in text:
        raise SystemExit(f"{path}: calculateEndTargetForFlingY return anchor missing")
    new = f"""        GestureEndTarget endTarget = willGoToNewTask ? NEW_TASK : getHomeTarget();
        // {MARKER} 15° diagonal NEW_TASK -> HOME (checklist §1.5)
        if (PixelMotionPrefs.iconEnabled(mContext)
                && HomeFling.diagonalSwitch(endTarget, true /* fling */, false /* cancelled */,
                        velocity.x, velocity.y, endVelocity)
                && mContext.getResources().getConfiguration().orientation
                        == android.content.res.Configuration.ORIENTATION_PORTRAIT
                && mGestureState.getDisplayId() == 0
                && !mGestureState.isHandlingAtomicEvent()
                && !mGestureState.isTrackpadGesture()
                && mDeviceState.isFullyGesturalNavMode()
                && !mDeviceState.isHomeDisabled()) {{
            GestureEndTarget allowed = getHomeTarget();
            if (allowed == HOME) {{
                return allowed;
            }}
        }}
        return endTarget;
    }}

    private GestureEndTarget calculateEndTargetForNonFling("""
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print("[pixel-motion] patched AbsSwipeUpHandler diagonal switch")


def patch_rect_spring_tracking(launcher: Path) -> None:
    """Make tracking mutable so home-icon landings can force TOP (checklist §1.3)."""
    path = launcher / "quickstep/src/com/android/quickstep/util/RectFSpringAnim.java"
    text = path.read_text(encoding="utf-8")
    if "public final int mTracking" in text:
        text = text.replace("public final int mTracking;", "public int mTracking;", 1)
    if "setTrackingForPixelMotion" not in text:
        anchor = "    public RectF getTargetRect() {\n        return mTargetRect;\n    }\n"
        if anchor not in text:
            raise SystemExit(f"{path}: getTargetRect anchor missing")
        insert = f"""
    /** {MARKER} force TOP tracking for home icon landings. */
    public void setTrackingForPixelMotion(@Tracking int tracking) {{
        mTracking = tracking;
        mCurrentY = getTrackedYFromRect(mStartRect);
    }}

    public RectF getStartRectForPixelMotion() {{
        return mStartRect;
    }}

    public float getCurrentYForPixelMotion() {{
        return mCurrentY;
    }}

    public SpringAnimation getRectXSpringForPixelMotion() {{
        return mRectXSpring;
    }}

    public SpringAnimation getRectYSpringForPixelMotion() {{
        return mRectYSpring;
    }}

"""
        text = text.replace(anchor, anchor + insert, 1)
        print("[pixel-motion] patched RectFSpringAnim tracking helpers")
    else:
        if "getStartRectForPixelMotion" not in text:
            anchor = "    public float getCurrentYForPixelMotion() {\n        return mCurrentY;\n    }\n"
            if anchor in text:
                text = text.replace(
                    "    public void setTrackingForPixelMotion(@Tracking int tracking) {\n"
                    "        mTracking = tracking;\n"
                    "        mCurrentY = getTrackedYFromRect(mStartRect);\n"
                    "    }\n",
                    "    public void setTrackingForPixelMotion(@Tracking int tracking) {\n"
                    "        mTracking = tracking;\n"
                    "        mCurrentY = getTrackedYFromRect(mStartRect);\n"
                    "    }\n\n"
                    "    public RectF getStartRectForPixelMotion() {\n"
                    "        return mStartRect;\n"
                    "    }\n",
                    1,
                )
                print("[pixel-motion] added getStartRectForPixelMotion")
            else:
                print("[pixel-motion] RectFSpringAnim tracking API already present")
        else:
            print("[pixel-motion] RectFSpringAnim tracking API already present")

    if "PixelHomeSpringController.afterSpringsBuilt" not in text:
        if "import com.android.launcher3.pixelmotion.PixelHomeSpringController;" not in text:
            text = text.replace(
                "package com.android.quickstep.util;\n",
                "package com.android.quickstep.util;\n\n"
                f"import com.android.launcher3.pixelmotion.PixelHomeSpringController; // {MARKER}\n"
                f"import com.android.launcher3.pixelmotion.PixelMotionPrefs; // {MARKER}\n",
                1,
            )
        start_anchor = (
            "    public void start(Context context, @Nullable DeviceProfile profile,"
            " PointF velocityPxPerMs) {\n"
            "        // Only tell caller that we ended if both x and y animations have ended.\n"
        )
        if start_anchor not in text:
            raise SystemExit(f"{path}: start() anchor missing")
        text = text.replace(
            start_anchor,
            "    public void start(Context context, @Nullable DeviceProfile profile,"
            " PointF velocityPxPerMs) {\n"
            f"        // {MARKER} prepare home-icon landing (tracking / state)\n"
            "        if (PixelMotionPrefs.iconEnabled(context)) {\n"
            "            float density = context.getResources().getDisplayMetrics().density;\n"
            "            PixelHomeSpringController.beforeStart(context, this, mStartRect,"
            " mTargetRect,\n"
            "                    velocityPxPerMs, /* dragFraction */\n"
            "                    PixelHomeSpringController.takeNextDragFraction(), density,\n"
            "                    /* redirectFling */ false);\n"
            "        }\n"
            "        // Only tell caller that we ended if both x and y animations have ended.\n",
            1,
        )
        after_anchor = (
            "                        .setStartValue(startY)\n"
            "                        .setStartVelocity(yVelocityPxPerS)\n"
            "                        .addEndListener(onYEndListener);\n\n"
            "        float dampingZ = rp.getFloat(R.dimen.swipe_up_rect_scale_damping_ratio_v2);\n"
        )
        if after_anchor not in text:
            raise SystemExit(f"{path}: after Y spring anchor missing")
        text = text.replace(
            after_anchor,
            "                        .setStartValue(startY)\n"
            "                        .setStartVelocity(yVelocityPxPerS)\n"
            "                        .addEndListener(onYEndListener);\n\n"
            f"        // {MARKER} retune springs / fling redirect before start\n"
            "        if (PixelMotionPrefs.iconEnabled(context)) {\n"
            "            PixelHomeSpringController.afterSpringsBuilt(this, velocityPxPerMs);\n"
            "        }\n\n"
            "        float dampingZ = rp.getFloat(R.dimen.swipe_up_rect_scale_damping_ratio_v2);\n",
            1,
        )
        # cancel cleanup
        if "    public void cancel() {\n        if (mAnimsStarted) {\n" in text:
            text = text.replace(
                "    public void cancel() {\n"
                "        if (mAnimsStarted) {\n",
                "    public void cancel() {\n"
                f"        PixelHomeSpringController.detach(this); // {MARKER}\n"
                "        if (mAnimsStarted) {\n",
                1,
            )
        print("[pixel-motion] patched RectFSpringAnim.start landing hooks")

    # Detach landing state when the spring ends normally (not only on cancel).
    end_anchor = (
        "    private void maybeOnEnd() {\n"
        "        if (mAnimsStarted && isEnded()) {\n"
        "            mAnimsStarted = false;\n"
        "            setCanRelease(true);\n"
    )
    if end_anchor in text:
        text = text.replace(
            end_anchor,
            "    private void maybeOnEnd() {\n"
            "        if (mAnimsStarted && isEnded()) {\n"
            "            mAnimsStarted = false;\n"
            f"            PixelHomeSpringController.detach(this); // {MARKER}\n"
            "            setCanRelease(true);\n",
            1,
        )
        print("[pixel-motion] RectFSpringAnim.maybeOnEnd now detaches landing state")

    # Earlier revisions injected a constant 0f drag fraction; consume the pending value instead
    # (AbsSwipeUpHandler publishes it right before start(), see patch_fling_bind).
    legacy_drag = (
        "                    velocityPxPerMs, /* dragFraction */ 0f, density,\n"
    )
    if legacy_drag in text:
        text = text.replace(
            legacy_drag,
            "                    velocityPxPerMs, /* dragFraction */\n"
            "                    PixelHomeSpringController.takeNextDragFraction(), density,\n",
            1,
        )
        print("[pixel-motion] RectFSpringAnim dragFraction now consumes pending value")
    path.write_text(text, encoding="utf-8")


def resolve_paths(arg: Path) -> tuple[Path, Path]:
    arg = arg.resolve()
    if (arg / "packages/apps/Launcher3").is_dir():
        # SOURCE_DIR (…/source)
        launcher = arg / "packages/apps/Launcher3"
        repo = arg.parent
        if not (repo / "vendor/auroraos/launcher3/pixelmotion").is_dir():
            repo = arg
        return repo, launcher
    if (arg / "source/packages/apps/Launcher3").is_dir():
        return arg, arg / "source/packages/apps/Launcher3"
    if (arg / "src/com/android/launcher3").is_dir():
        launcher = arg
        for parent in arg.parents:
            if (parent / "vendor/auroraos/launcher3/pixelmotion").is_dir():
                return parent, launcher
        return arg, launcher
    raise SystemExit(f"cannot locate Launcher3 under {arg}")


# ---------------------------------------------------------------------------
# Generic patch helpers (anchor-checked, idempotent per edit)
# ---------------------------------------------------------------------------

PM_PKG = "com.android.launcher3.pixelmotion"


def tpl(text: str) -> str:
    """Expand the @M@ placeholder to MARKER (keeps Java/Kotlin braces untouched)."""
    return text.replace("@M@", MARKER)


class FilePatch:
    """Several anchor-checked edits on one file; each edit is skipped once its token exists."""

    def __init__(self, path: Path, imports: tuple[str, ...] = (), kotlin: bool = False) -> None:
        if not path.is_file():
            raise SystemExit(f"missing source file: {path}")
        self.path = path
        self.imports = imports
        self.kotlin = kotlin
        self.original = path.read_text(encoding="utf-8")
        self.text = self.original
        self.applied: list[str] = []
        self.skipped: list[str] = []

    def edit(self, token: str, old: str, new: str, label: str, count: int = 1) -> None:
        expanded = tpl(new)
        if token not in expanded:
            # Programming error: a token that the patch never writes would re-apply forever.
            raise SystemExit(f"{self.path}: idempotence token for '{label}' not in inserted text")
        if token in self.text:
            self.skipped.append(label)
            return
        found = self.text.count(old)
        if found != count:
            raise SystemExit(
                f"{self.path}: anchor for '{label}' matched {found} time(s), expected {count}"
            )
        self.text = self.text.replace(old, expanded)
        self.applied.append(label)

    def _ensure_imports(self) -> None:
        missing = []
        for fq in self.imports:
            if not re.search(rf"^import {re.escape(fq)}\b", self.text, re.MULTILINE):
                missing.append(fq)
        if not missing:
            return
        end = "" if self.kotlin else ";"
        block = "".join(f"import {fq}{end} // {MARKER}\n" for fq in missing)
        match = re.search(r"^import (?!static )", self.text, re.MULTILINE)
        if not match:
            raise SystemExit(f"{self.path}: no import anchor for pixelmotion imports")
        self.text = self.text[: match.start()] + block + self.text[match.start():]

    def commit(self) -> None:
        if MARKER in self.text:
            self._ensure_imports()
        if self.text != self.original:
            self.path.write_text(self.text, encoding="utf-8")
            print(f"[pixel-motion] patched {self.path.name}: "
                  + (", ".join(self.applied) if self.applied else "imports"))
        else:
            print(f"[pixel-motion] already patched {self.path.name}")


def pm(*names: str) -> tuple[str, ...]:
    return tuple(f"{PM_PKG}.{name}" for name in names)


# ---------------------------------------------------------------------------
# 1. Opening curves (QuickstepTransitionManager) + workspace rise + hotseat memory
# ---------------------------------------------------------------------------

def patch_opening_curves(launcher: Path) -> None:
    path = launcher / "quickstep/src/com/android/launcher3/QuickstepTransitionManager.java"
    fp = FilePatch(path, pm("OpeningTiming", "PixelIconLayers", "PixelMotionPrefs",
                            "PixelOpening", "PixelWorkspaceShift"))

    fp.edit(
        "PixelOpening.curveFor",
        """        final SurfaceControl scrimLayer = addScrimLayer(surfaceApplier, openingSurfaces);
        final float scrimAlpha = getScrimAlpha();

        AnimatorSet animatorSet = new AnimatorSet();
        ValueAnimator appAnimator = ValueAnimator.ofFloat(0, 1);
        appAnimator.setDuration(APP_LAUNCH_DURATION);
        appAnimator.setInterpolator(LINEAR);
        appAnimator.addListener(floatingView);
        appAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(Animator animation) {
                if (shouldShowEduOnAppLaunch()) {
""",
        """        final SurfaceControl scrimLayer = addScrimLayer(surfaceApplier, openingSurfaces);
        final float scrimAlpha = getScrimAlpha();

        // @M@ opening curve (checklist 1.1-1.2): pixelTiming is non-null only for A10-eligible
        // icon launches; pixelCurve is non-null whenever the icon toggle is on.
        final OpeningTiming pixelTiming;
        final PixelOpening.Curve pixelCurve;
        if (PixelMotionPrefs.iconEnabled(mLauncher)) {
            int pixelCellHeight =
                    mLauncher.getDeviceProfile().getWorkspaceProfile().getCellHeightPx();
            pixelTiming = PixelOpening.selectIfEligible(v, windowTargetBounds,
                    launcherIconBounds, pixelCellHeight);
            pixelCurve = PixelOpening.curveFor(pixelTiming);
            // Keep the stock icon alpha curve; layered drawing only changes fg/bg composition.
            PixelIconLayers.setOpeningFade(floatingView, true);
        } else {
            pixelTiming = null;
            pixelCurve = null;
        }
        // Per-property clocks. Disabled => identical to the stock listener defaults.
        final Interpolator openDx = pixelCurve != null ? pixelCurve.dx : mOpeningXInterpolator;
        final Interpolator openDy = pixelCurve != null ? pixelCurve.dy : mOpeningInterpolator;
        final Interpolator openScale =
                pixelCurve != null ? pixelCurve.scale : mOpeningInterpolator;
        final Interpolator openCrop = pixelCurve != null ? pixelCurve.crop : mOpeningInterpolator;
        final Interpolator openRadius =
                pixelCurve != null ? pixelCurve.windowRadius : mOpeningInterpolator;

        AnimatorSet animatorSet = new AnimatorSet();
        ValueAnimator appAnimator = ValueAnimator.ofFloat(0, 1);
        if (pixelCurve != null) {
            appAnimator.setDuration(PixelOpening.durationMs(pixelTiming));
            PixelOpening.rememberIconAnimator(appAnimator, pixelTiming != null);
        } else {
            appAnimator.setDuration(APP_LAUNCH_DURATION);
        }
        appAnimator.setInterpolator(LINEAR);
        appAnimator.addListener(floatingView);
        appAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(Animator animation) {
                if (shouldShowEduOnAppLaunch()) {
""",
        "duration/curve setup",
    )

    fp.edit(
        "FloatProp mDx = new FloatProp(0, prop.dX, openDx)",
        """            FloatProp mDx = new FloatProp(0, prop.dX, mOpeningXInterpolator);
            FloatProp mDy = new FloatProp(0, prop.dY);

            FloatProp mIconScaleToFitScreen = new FloatProp(prop.initialAppIconScale,
                    prop.finalAppIconScale);
            FloatProp mIconAlpha = new FloatProp(prop.iconAlphaStart, 0f,
                    clampToDuration(LINEAR, APP_LAUNCH_ALPHA_START_DELAY, APP_LAUNCH_ALPHA_DURATION,
                            APP_LAUNCH_DURATION));

            FloatProp mWindowRadius =
                    new FloatProp(initialWindowRadius, getWindowCornerRadius(mLauncher));
""",
        """            // @M@ per-property opening interpolators
            FloatProp mDx = new FloatProp(0, prop.dX, openDx);
            FloatProp mDy = new FloatProp(0, prop.dY, openDy);

            FloatProp mIconScaleToFitScreen = new FloatProp(prop.initialAppIconScale,
                    prop.finalAppIconScale, openScale);
            FloatProp mIconAlpha = new FloatProp(prop.iconAlphaStart, 0f,
                    pixelCurve != null && pixelCurve.iconFade != null
                            ? pixelCurve.iconFade
                            : clampToDuration(LINEAR, APP_LAUNCH_ALPHA_START_DELAY,
                                    APP_LAUNCH_ALPHA_DURATION, APP_LAUNCH_DURATION));

            FloatProp mWindowRadius = new FloatProp(initialWindowRadius,
                    getWindowCornerRadius(mLauncher), openRadius);
""",
        "FloatProp interpolators",
    )

    fp.edit(
        "new FloatProp(prop.cropCenterXStart, prop.cropCenterXEnd, openCrop)",
        """            FloatProp mCropRectCenterX = new FloatProp(prop.cropCenterXStart, prop.cropCenterXEnd);
            FloatProp mCropRectCenterY = new FloatProp(prop.cropCenterYStart, prop.cropCenterYEnd);
            FloatProp mCropRectWidth = new FloatProp(prop.cropWidthStart, prop.cropWidthEnd);
            FloatProp mCropRectHeight = new FloatProp(prop.cropHeightStart, prop.cropHeightEnd);
""",
        """            FloatProp mCropRectCenterX =
                    new FloatProp(prop.cropCenterXStart, prop.cropCenterXEnd, openCrop);
            FloatProp mCropRectCenterY =
                    new FloatProp(prop.cropCenterYStart, prop.cropCenterYEnd, openCrop);
            FloatProp mCropRectWidth =
                    new FloatProp(prop.cropWidthStart, prop.cropWidthEnd, openCrop);
            FloatProp mCropRectHeight =
                    new FloatProp(prop.cropHeightStart, prop.cropHeightEnd, openCrop);
""",
        "crop interpolators",
    )

    fp.edit(
        "mCropRectCenterY = new FloatProp(prop.cropCenterYStart, prop.cropCenterYEnd, openCrop);",
        """                    mCropRectCenterY = new FloatProp(prop.cropCenterYStart, prop.cropCenterYEnd);
                    mCropRectHeight = new FloatProp(prop.cropHeightStart, prop.cropHeightEnd);
                    mDy = new FloatProp(0, prop.dY);
                    mIconScaleToFitScreen = new FloatProp(prop.initialAppIconScale,
                            prop.finalAppIconScale);
                    float interpolatedPercent = getDefaultInterpolator().getInterpolation(percent);
                    mCropRectHeight.value = Utilities.mapRange(interpolatedPercent,
                            prop.cropHeightStart, prop.cropHeightEnd);
                    mCropRectCenterY.value = Utilities.mapRange(interpolatedPercent,
                            prop.cropCenterYStart, prop.cropCenterYEnd);
                    mDy.value = Utilities.mapRange(interpolatedPercent, 0, prop.dY);
                    mIconScaleToFitScreen.value = Utilities.mapRange(interpolatedPercent,
                            prop.initialAppIconScale, prop.finalAppIconScale);
""",
        """                    // @M@ keep pixel interpolators when the inset recreates the props
                    mCropRectCenterY = new FloatProp(prop.cropCenterYStart, prop.cropCenterYEnd, openCrop);
                    mCropRectHeight = new FloatProp(prop.cropHeightStart, prop.cropHeightEnd, openCrop);
                    mDy = new FloatProp(0, prop.dY, openDy);
                    mIconScaleToFitScreen = new FloatProp(prop.initialAppIconScale,
                            prop.finalAppIconScale, openScale);
                    float cropPercent = openCrop.getInterpolation(percent);
                    float dyPercent = openDy.getInterpolation(percent);
                    float scalePercent = openScale.getInterpolation(percent);
                    mCropRectHeight.value = Utilities.mapRange(cropPercent,
                            prop.cropHeightStart, prop.cropHeightEnd);
                    mCropRectCenterY.value = Utilities.mapRange(cropPercent,
                            prop.cropCenterYStart, prop.cropCenterYEnd);
                    mDy.value = Utilities.mapRange(dyPercent, 0, prop.dY);
                    mIconScaleToFitScreen.value = Utilities.mapRange(scalePercent,
                            prop.initialAppIconScale, prop.finalAppIconScale);
""",
        "cropToInset recreation",
    )

    fp.edit(
        "lift page/dock while the launcher is closing",
        """        appAnimator.addUpdateListener(listener);
""",
        """        appAnimator.addUpdateListener(listener);
        // @M@ workspace rise (checklist 2.1): lift page/dock while the launcher is closing
        if (launcherClosing && PixelMotionPrefs.workspaceEnabled(mLauncher)) {
            PixelWorkspaceShift.shift(mLauncher, PixelWorkspaceShift.WORKSPACE_SHIFT_VELOCITY,
                    true /* rising */);
        }
""",
        "workspace rise",
    )

    fp.edit(
        "PixelWorkspaceShift.noteLaunchFromHotseat",
        """    public ActivityOptionsWrapper getActivityLaunchOptions(View v, ItemInfo itemInfo) {
""",
        """    public ActivityOptionsWrapper getActivityLaunchOptions(View v, ItemInfo itemInfo) {
        // @M@ remember whether this launch came from the hotseat (dock rises 1.45x, checklist 2.3)
        if (PixelMotionPrefs.workspaceEnabled(mLauncher)) {
            boolean fromDock = false;
            if (v != null && mLauncher.getHotseat() != null) {
                android.view.ViewParent p = v.getParent();
                while (p instanceof android.view.View) {
                    if (p == mLauncher.getHotseat()) {
                        fromDock = true;
                        break;
                    }
                    p = p.getParent();
                }
            }
            PixelWorkspaceShift.noteLaunchFromHotseat(fromDock);
        }
""",
        "hotseat launch memory",
    )
    fp.commit()


# ---------------------------------------------------------------------------
# 2. Opening start (LauncherAnimationRunner)
# ---------------------------------------------------------------------------

def patch_opening_start(launcher: Path) -> None:
    path = launcher / "quickstep/src/com/android/launcher3/LauncherAnimationRunner.java"
    fp = FilePatch(path, pm("PixelOpening"))
    fp.edit(
        "PixelOpening.maybeAdvanceStart",
        """                    animation.setCurrentPlayTime(
                            Math.min(getSingleFrameMs(context), animation.getTotalDuration()));
                }
                animation.start();
""",
        """                    animation.setCurrentPlayTime(
                            Math.min(getSingleFrameMs(context), animation.getTotalDuration()));
                }
                animation.start();
                // @M@ opening start: align the root clock with the delayed icon group
                if (!skipFirstFrame) {
                    PixelOpening.maybeAdvanceStart(animation);
                }
""",
        "opening start advance",
    )
    fp.commit()


# ---------------------------------------------------------------------------
# 3. Workspace shift call sites (sink on return home / back / resume)
# ---------------------------------------------------------------------------

def patch_workspace_shift_sites(launcher: Path) -> None:
    base = launcher / "quickstep/src/com/android/quickstep"

    swipe = FilePatch(base / "LauncherSwipeHandlerV2.java",
                      pm("PixelMotionPrefs", "PixelWorkspaceShift"))
    swipe.edit(
        "PixelWorkspaceShift.shift(mContainer, velocity, false /* rising */)",
        """        @Override
        protected void playScalingRevealAnimation() {
            if (mContainer != null) {
                new ScalingWorkspaceRevealAnim(mContainer, mSiblingAnimation,
                        getWindowTargetRect(), true /* playAlphaReveal */,
                        true /* playBlur */).start();
            }
        }
""",
        """        @Override
        protected void playScalingRevealAnimation() {
            if (mContainer != null) {
                new ScalingWorkspaceRevealAnim(mContainer, mSiblingAnimation,
                        getWindowTargetRect(), true /* playAlphaReveal */,
                        true /* playBlur */).start();
            }
        }

        @Override
        public void playAtomicAnimation(float velocity) {
            super.playAtomicAnimation(velocity);
            // @M@ workspace sink after the icon return animation is armed (checklist 2.1)
            if (mContainer != null && PixelMotionPrefs.workspaceEnabled(mContainer)) {
                PixelWorkspaceShift.shift(mContainer, velocity, false /* rising */);
            }
        }
""",
        "swipe-home sink",
    )
    swipe.commit()

    back = FilePatch(base / "LauncherBackAnimationController.java",
                     pm("PixelMotionPrefs", "PixelWorkspaceShift"))
    back.edit(
        "workspace sink on predictive-back commit",
        """        startTransitionAnimations(backAnim);
    }

    private void finishAnimation() {
""",
        """        startTransitionAnimations(backAnim);
        // @M@ workspace sink on predictive-back commit (fixed strength, checklist 2.1)
        if (PixelMotionPrefs.workspaceEnabled(mLauncher)) {
            PixelWorkspaceShift.shift(mLauncher, PixelWorkspaceShift.WORKSPACE_SHIFT_VELOCITY,
                    false /* rising */);
        }
    }

    private void finishAnimation() {
""",
        "back-home sink",
    )
    back.commit()

    res = FilePatch(launcher / "src/com/android/launcher3/Launcher.java",
                    pm("PixelWorkspaceShift"))
    res.edit(
        "PixelWorkspaceShift.settleIfRaised",
        """        mLauncherUiState.setIsResumedActivity(true);
        DragView.removeAllViews(this);
        TraceHelper.INSTANCE.endSection();
""",
        """        mLauncherUiState.setIsResumedActivity(true);
        DragView.removeAllViews(this);
        PixelWorkspaceShift.settleIfRaised(this); // @M@ settle a lifted workspace on resume
        TraceHelper.INSTANCE.endSection();
""",
        "resume settle",
    )
    res.commit()


# ---------------------------------------------------------------------------
# 4. Page recoil (Workspace scroller + PagedView snap/touch hooks)
# ---------------------------------------------------------------------------

def patch_page_recoil(launcher: Path) -> None:
    src = launcher / "src/com/android/launcher3"

    ws = FilePatch(src / "Workspace.java", pm("PixelMotionPrefs", "PixelPageRecoil"))
    ws.edit(
        "PixelPageRecoil.wrap",
        """        initWorkspace();

        // Disable multitouch across the workspace/all apps/customize tray
""",
        """        initWorkspace();
        // @M@ page recoil: swap in the overshoot scroller (checklist 3)
        if (PixelMotionPrefs.pageEnabled(context)) {
            mScroller = PixelPageRecoil.wrap(context,
                    com.android.app.animation.Interpolators.SCROLL);
        }

        // Disable multitouch across the workspace/all apps/customize tray
""",
        "scroller wrap",
    )
    ws.edit(
        "isModalStateForPixelMotion",
        """    public boolean isSwitchingState() {
        return mIsSwitchingState;
    }
""",
        """    public boolean isSwitchingState() {
        return mIsSwitchingState;
    }

    /** @M@ exposes the private modal check to PagedView's page-recoil hook. */
    public boolean isModalStateForPixelMotion() {
        return workspaceInModalState();
    }
""",
        "modal accessor",
    )
    ws.commit()

    pv = FilePatch(src / "PagedView.java", pm("PixelMotionPrefs", "PixelPageRecoil"))
    pv.edit(
        "mPixelMotionReleasePxPerSec;",
        """    protected int mMaxScroll;
    protected int mMinScroll;
""",
        """    protected int mMaxScroll;
    protected int mMinScroll;
    // @M@ release speed (px/s) of the last finger-up, consumed by the Workspace snap hook
    private float mPixelMotionReleasePxPerSec;
""",
        "release speed field",
    )
    pv.edit(
        "PixelPageRecoil.widenEdgeBound",
        """        if (mScroller.computeScrollOffset()) {
            // Don't bother scrolling if the page does not need to be moved
""",
        """        if (mScroller.computeScrollOffset()) {
            // @M@ edge peek: briefly widen min/max so scrollTo() can draw the overshoot
            final int pixelSavedMinScroll = mMinScroll;
            final int pixelSavedMaxScroll = mMaxScroll;
            if (this instanceof Workspace) {
                mMinScroll = PixelPageRecoil.widenEdgeBound(mScroller, mMinScroll, false);
                mMaxScroll = PixelPageRecoil.widenEdgeBound(mScroller, mMaxScroll, true);
            }
            // Don't bother scrolling if the page does not need to be moved
""",
        "edge widen",
    )
    pv.edit(
        "PixelPageRecoil.restoreEdgeBound",
        """            invalidate();
            return true;
        } else if (mNextPage != INVALID_PAGE) {
""",
        """            if (this instanceof Workspace) {
                // @M@ restore the real scroll bounds after the frame
                mMinScroll = pixelSavedMinScroll;
                mMaxScroll = pixelSavedMaxScroll;
                PixelPageRecoil.restoreEdgeBound(mScroller);
            }
            invalidate();
            return true;
        } else if (mNextPage != INVALID_PAGE) {
""",
        "edge restore",
    )
    pv.edit(
        "PixelPageRecoil.markReleasing",
        """                float delta = primaryDirection - mDownMotionPrimary;

                View current = getPageAt(mCurrentPage);
""",
        """                float delta = primaryDirection - mDownMotionPrimary;
                // @M@ finger up while dragging: the next snapToPage may add recoil
                if (this instanceof Workspace) {
                    mPixelMotionReleasePxPerSec = Math.abs(velocity);
                    PixelPageRecoil.markReleasing(mScroller);
                }

                View current = getPageAt(mCurrentPage);
""",
        "mark releasing",
    )
    pv.edit(
        "one release, one snap",
        """                mEdgeGlowLeft.onFlingVelocity(velocity);
                mEdgeGlowRight.onFlingVelocity(velocity);
            }
""",
        """                mEdgeGlowLeft.onFlingVelocity(velocity);
                mEdgeGlowRight.onFlingVelocity(velocity);
                if (this instanceof Workspace) {
                    PixelPageRecoil.clearReleasing(mScroller); // @M@ one release, one snap
                }
            }
""",
        "clear releasing",
    )
    pv.edit(
        "PixelPageRecoil.beforeSnapToPage",
        """        mScroller.startScroll(mOrientationHandler.getPrimaryScroll(this), 0, delta, 0, duration);
        updatePageIndicator();
""",
        """        // @M@ page recoil: ask the helper for an overshoot duration (Workspace only)
        final boolean pixelWorkspace = this instanceof Workspace;
        if (pixelWorkspace && !immediate && PixelMotionPrefs.pageEnabled(getContext())
                && !((Workspace) this).isSwitchingState()
                && !((Workspace) this).isModalStateForPixelMotion()
                && getChildCount() >= 2) {
            final int pixelStart = mOrientationHandler.getPrimaryScroll(this);
            final PixelPageRecoil.SnapRequest pixelRequest = new PixelPageRecoil.SnapRequest();
            pixelRequest.eligible = true;
            pixelRequest.sourcePage = mCurrentPage;
            pixelRequest.targetPage = whichPage;
            pixelRequest.delta = delta;
            pixelRequest.direction = Integer.signum(delta);
            pixelRequest.endScroll = pixelStart + delta;
            pixelRequest.pageWidth = mOrientationHandler.getMeasuredSize(this);
            pixelRequest.spaceBeyond = pixelMotionSpaceBeyond(
                    whichPage, pixelRequest.direction, pixelRequest.endScroll);
            pixelRequest.edge = pixelRequest.spaceBeyond <= 0;
            pixelRequest.releasePxPerSec = mPixelMotionReleasePxPerSec;
            int pixelDuration = PixelPageRecoil.beforeSnapToPage(mScroller, pixelRequest);
            if (pixelDuration > 0) {
                duration = pixelDuration;
            }
        }
        mScroller.startScroll(mOrientationHandler.getPrimaryScroll(this), 0, delta, 0, duration);
        if (pixelWorkspace) {
            PixelPageRecoil.clearPendingSnap(mScroller);
            PixelPageRecoil.clearReleasing(mScroller);
        }
        updatePageIndicator();
""",
        "snapToPage hook",
    )
    pv.edit(
        "pixelMotionSpaceBeyond(int page",
        """    public boolean scrollLeft() {
""",
        """    /** @M@ distance from {@code endScroll} to the next page beyond it, or 0 at an edge. */
    private int pixelMotionSpaceBeyond(int page, int direction, int endScroll) {
        if (direction == 0) {
            return 0;
        }
        for (int neighbor = page - 1; neighbor <= page + 1; neighbor += 2) {
            if (neighbor < 0 || neighbor >= getChildCount()) {
                continue;
            }
            int diff = getScrollForPage(neighbor) - endScroll;
            if (diff != 0 && Integer.signum(diff) == direction) {
                return Math.abs(diff);
            }
        }
        return 0;
    }

    public boolean scrollLeft() {
""",
        "space-beyond helper",
    )
    pv.commit()


# ---------------------------------------------------------------------------
# 5. Fling bind (AbsSwipeUpHandler)
# ---------------------------------------------------------------------------

def patch_fling_bind(launcher: Path) -> None:
    path = launcher / "quickstep/src/com/android/quickstep/AbsSwipeUpHandler.java"
    fp = FilePatch(path, pm("PixelHomeSpringController", "PixelMotionPrefs"))
    fp.edit(
        "flings().decide",
        """        final GestureEndTarget endTarget = calculateEndTarget(
                velocityPxPerMs, endVelocityPxPerMs, isFling, isCancel, horizontalTouchSlopPassed);
""",
        """        final GestureEndTarget endTarget = calculateEndTarget(
                velocityPxPerMs, endVelocityPxPerMs, isFling, isCancel, horizontalTouchSlopPassed);
        // @M@ remember quick-home flings so the matching springs get the release direction
        if (PixelMotionPrefs.iconEnabled(mContext)) {
            PixelHomeSpringController.flings().decide(this, endTarget, isFling, isCancel);
        }
""",
        "fling decide",
    )
    fp.edit(
        "flings().bind",
        """                windowAnim = createWindowAnimationToHome(start, homeAnimFactory);
""",
        """                windowAnim = createWindowAnimationToHome(start, homeAnimFactory);
                // @M@ bind the springs created for the remembered quick-home fling
                PixelHomeSpringController.flings().bind(this, windowAnim);
""",
        "fling bind",
    )
    fp.edit(
        "PixelHomeSpringController.setNextDragFraction",
        """                windowAnimation.start(mContext, dp, velocityPxPerMs);
""",
        """                // @M@ publish drag progress for RectFSpringAnim.start (consumed once)
                if (PixelMotionPrefs.iconEnabled(mContext)) {
                    float pixelDragFraction = mTransitionDragLength > 0
                            ? Math.min(1f, Math.abs(mCurrentDisplacement) / mTransitionDragLength)
                            : 0f;
                    PixelHomeSpringController.setNextDragFraction(pixelDragFraction);
                }
                windowAnimation.start(mContext, dp, velocityPxPerMs);
""",
        "drag fraction",
    )
    fp.commit()


# ---------------------------------------------------------------------------
# 6. Reveal (ScalingWorkspaceRevealAnim.kt)
# ---------------------------------------------------------------------------

def patch_reveal(launcher: Path) -> None:
    path = launcher / "quickstep/src/com/android/quickstep/util/ScalingWorkspaceRevealAnim.kt"
    fp = FilePatch(path, ("android.view.animation.DecelerateInterpolator",)
                   + pm("PixelHomeSpringController", "PixelMotionPrefs"), kotlin=True)
    # Property used by init (scale/retarget) and start() (100ms duration).
    fp.edit(
        "fixedHomeIcon",
        """    private val animation = PendingAnimation(SCALE_DURATION_MS)
    private var blurLayer: SurfaceControl? = null
    private var surfaceTransactionApplier: SurfaceTransactionApplier =
        SurfaceTransactionApplier(launcher.dragLayer)

    init {
""",
        """    private val animation = PendingAnimation(SCALE_DURATION_MS)
    private var blurLayer: SurfaceControl? = null
    private var surfaceTransactionApplier: SurfaceTransactionApplier =
        SurfaceTransactionApplier(launcher.dragLayer)
    // @M@ checklist §1.6 paired home-icon spring
    private val fixedHomeIcon: Boolean =
        siblingAnimation != null &&
            PixelMotionPrefs.iconEnabled(launcher) &&
            PixelHomeSpringController.isFixedHomeTarget(siblingAnimation)

    init {
""",
        "fixedHomeIcon field",
    )
    fp.edit(
        "if (fixedHomeIcon) DecelerateInterpolator",
        """        // Scale the Workspace and Hotseat around the same pivot.
        workspace.setPivotToScaleWithSelf(hotseat)
""",
        """        // @M@ fixed home-icon landing (checklist 1.6): decelerate scale, no retarget
        val scaleInterp: android.view.animation.Interpolator =
            if (fixedHomeIcon) DecelerateInterpolator(1.35f) else SCALE_INTERPOLATOR

        // Scale the Workspace and Hotseat around the same pivot.
        workspace.setPivotToScaleWithSelf(hotseat)
""",
        "scaleInterp",
    )
    fp.edit(
        "            scaleInterp,\n        )",
        """            fromSize,
            MAX_SIZE,
            SCALE_INTERPOLATOR,
        )
""",
        """            fromSize,
            MAX_SIZE,
            scaleInterp,
        )
""",
        "scale interpolators",
        count=2,
    )

    # Wrap the retarget frame listener in `if (!fixedHomeIcon) { ... }`.
    start_marker = "        animation.addOnFrameListener {\n            val transformed = RectF(originalTarget)\n"
    end_marker = "\n\n        // Needed to avoid text artefacts during the scale animation.\n"
    if "if (!fixedHomeIcon) {" not in fp.text and "if (!fixedHome) {" not in fp.text:
        s = fp.text.find(start_marker)
        e = fp.text.find(end_marker, s)
        if fp.text.count(start_marker) != 1 or s < 0 or e < 0:
            raise SystemExit(f"{path}: retarget frame listener anchor missing")
        block = fp.text[s:e]
        indented = "".join(
            ("    " + line if line.strip() else line) for line in block.splitlines(keepends=True)
        )
        wrapped = (f"        // {MARKER} skip retarget for the fixed home-icon spring\n"
                   "        if (!fixedHomeIcon) {\n" + indented + "\n        }")
        fp.text = fp.text[:s] + wrapped + fp.text[e:]
        fp.applied.append("retarget guard")
    elif "if (!fixedHome) {" in fp.text and "if (!fixedHomeIcon) {" not in fp.text:
        fp.text = fp.text.replace("if (!fixedHome) {", "if (!fixedHomeIcon) {", 1)
        fp.applied.append("retarget guard rename")

    fp.edit(
        "child.duration = 100L",
        """    fun start() {
        val animators = getAnimators()
        // Make sure to cache the current animation, so it can be properly interrupted.
""",
        """    fun start() {
        val animators = getAnimators()
        // @M@ 100ms scale when paired with a fixed home-icon spring
        if (fixedHomeIcon) {
            for (child in animators.childAnimations) {
                if (child is android.animation.ObjectAnimator) {
                    val target = child.target
                    if (
                        (target === launcher.workspace || target === launcher.hotseat) &&
                            child.interpolator is DecelerateInterpolator
                    ) {
                        child.duration = 100L
                    }
                }
            }
        }
        // Make sure to cache the current animation, so it can be properly interrupted.
""",
        "100ms scale duration",
    )
    fp.commit()


# ---------------------------------------------------------------------------
# 7. Settings UI (LauncherSettingsScreen.kt)
# ---------------------------------------------------------------------------

def patch_settings(launcher: Path) -> None:
    path = launcher / "src/com/android/launcher3/settings/LauncherSettingsScreen.kt"
    fp = FilePatch(path, pm("PixelMotionPrefs"), kotlin=True)
    fp.edit(
        "PixelMotionSwitchPreference(",
        """            Category(title = context.getString(R.string.settings_icons_section)) {
""",
        """            // @M@ Pixel Motion toggles (restart Launcher to apply)
            Category(title = context.getString(R.string.pixel_motion_section_title)) {
                PixelMotionSwitchPreference(
                    context,
                    PixelMotionPrefs.PREF_PIXEL_MOTION_ICON,
                    R.string.pixel_motion_icon_title,
                    R.string.pixel_motion_icon_summary,
                    Icons.Outlined.AutoAwesome,
                    SettingsIconTone.Tertiary,
                )
                PixelMotionSwitchPreference(
                    context,
                    PixelMotionPrefs.PREF_PIXEL_MOTION_WORKSPACE,
                    R.string.pixel_motion_workspace_title,
                    R.string.pixel_motion_workspace_summary,
                    Icons.Outlined.GridView,
                    SettingsIconTone.Primary,
                )
                PixelMotionSwitchPreference(
                    context,
                    PixelMotionPrefs.PREF_PIXEL_MOTION_PAGE,
                    R.string.pixel_motion_page_title,
                    R.string.pixel_motion_page_summary,
                    Icons.Outlined.Gesture,
                    SettingsIconTone.Secondary,
                )
            }
            Category(title = context.getString(R.string.settings_icons_section)) {
""",
        "Pixel Motion category",
    )
    fp.edit(
        "private fun PixelMotionSwitchPreference(",
        """@Composable
private fun AddIconsToHomePreference(context: Context) {
""",
        """// @M@ default-on switch backed by the launcher shared preferences (see PixelMotionPrefs).
@Composable
private fun PixelMotionSwitchPreference(
    context: Context,
    key: String,
    titleRes: Int,
    summaryRes: Int,
    imageVector: ImageVector,
    tone: SettingsIconTone,
) {
    val sharedPrefs =
        remember {
            context.getSharedPreferences(LauncherFiles.SHARED_PREFERENCES_KEY, Context.MODE_PRIVATE)
        }
    var enabled by remember(key) { mutableStateOf(sharedPrefs.getBoolean(key, true)) }

    SwitchPreference(
        model =
            object : SwitchPreferenceModel {
                override val title = context.getString(titleRes)
                override val icon = settingsPreferenceIcon(imageVector, tone)
                override val summary = { context.getString(summaryRes) }
                override val checked = { enabled }
                override val onCheckedChange = { newChecked: Boolean ->
                    enabled = newChecked
                    sharedPrefs.edit().putBoolean(key, newChecked).apply()
                }
            }
    )
}

@Composable
private fun AddIconsToHomePreference(context: Context) {
""",
        "switch composable",
    )
    fp.commit()


# ---------------------------------------------------------------------------
# 8. Icon layers (FloatingIconView / ClipIconView / FloatingIconViewHelper)
# ---------------------------------------------------------------------------

def patch_icon_layers(launcher: Path) -> None:
    views = launcher / "src/com/android/launcher3/views"

    clip = FilePatch(views / "ClipIconView.java", pm("PixelIconLayers"))
    clip.edit(
        "isAdaptiveIconForPixelMotion",
        """    @Override
    public void setClipPath(PathWrapper clipPath) {
        mClipPath = clipPath;
        invalidate();
    }
""",
        """    @Override
    public void setClipPath(PathWrapper clipPath) {
        mClipPath = clipPath;
        invalidate();
    }

    // @M@ accessors for PixelIconLayers (same package as FloatingIconView).
    boolean isAdaptiveIconForPixelMotion() {
        return mIsAdaptiveIcon;
    }

    boolean isFolderIconForPixelMotion() {
        return mIsFolderIcon;
    }

    @Nullable
    Drawable getForegroundForPixelMotion() {
        return mForeground;
    }

    @Nullable
    Drawable getBackgroundForPixelMotion() {
        return mBackground;
    }

    void setForegroundForPixelMotion(@Nullable Drawable foreground) {
        mForeground = foreground;
    }

    void setBackgroundForPixelMotion(@Nullable Drawable background) {
        mBackground = background;
    }

    Rect getFinalDrawableBoundsForPixelMotion() {
        return mFinalDrawableBounds;
    }

    @Nullable
    PathWrapper getClipPathForPixelMotion() {
        return mClipPath;
    }
""",
        "ClipIconView accessors",
    )
    clip.edit(
        "PixelIconLayers.beforeDraw",
        """        int count2 = canvas.save();
        if (mBackground != null) {
            mBackground.draw(canvas);
        }
        if (mForeground != null) {
            mForeground.draw(canvas);
        }
        canvas.restoreToCount(count2);
        super.draw(canvas);
""",
        """        // @M@ layered fg/bg composite owns the draw when a PixelIconLayers frame is ready
        final boolean pixelLayered = PixelIconLayers.beforeDraw(
                this, mForeground, mBackground, mFinalDrawableBounds);
        int count2 = canvas.save();
        if (!pixelLayered) {
            if (mBackground != null) {
                mBackground.draw(canvas);
            }
            if (mForeground != null) {
                mForeground.draw(canvas);
            }
        }
        canvas.restoreToCount(count2);
        super.draw(canvas);
""",
        "layered draw skip stock fg/bg",
    )
    clip.edit(
        "Composite adaptive layers after task content",
        """        if (mTaskViewArtist != null) {
            canvas.saveLayerAlpha(
                    0,
                    0,
                    mTaskViewArtist.taskViewDrawWidth,
                    mTaskViewArtist.taskViewDrawHeight,
                    mTaskViewArtist.taskViewDrawAlpha);
            float drawScale = mTaskViewArtist.taskViewDrawScale;
            canvas.translate(drawScale * mTaskViewArtist.taskViewTranslationX,
                    drawScale * mTaskViewArtist.taskViewTranslationY);
            canvas.scale(drawScale, drawScale);
            mTaskViewArtist.taskViewDrawCallback.accept(canvas);
        }
        canvas.restoreToCount(count1);
""",
        """        if (mTaskViewArtist != null) {
            canvas.saveLayerAlpha(
                    0,
                    0,
                    mTaskViewArtist.taskViewDrawWidth,
                    mTaskViewArtist.taskViewDrawHeight,
                    mTaskViewArtist.taskViewDrawAlpha);
            float drawScale = mTaskViewArtist.taskViewDrawScale;
            canvas.translate(drawScale * mTaskViewArtist.taskViewTranslationX,
                    drawScale * mTaskViewArtist.taskViewTranslationY);
            canvas.scale(drawScale, drawScale);
            mTaskViewArtist.taskViewDrawCallback.accept(canvas);
        }
        // Composite adaptive layers after task content (checklist §1.7).
        if (pixelLayered) {
            PixelIconLayers.afterDraw(this, canvas, mClipPath, mFinalDrawableBounds);
        }
        canvas.restoreToCount(count1);
""",
        "layered draw after task",
    )
    clip.commit()

    fiv = FilePatch(views / "FloatingIconView.java",
                    pm("PixelIconLayers", "PixelMotionPrefs"))
    fiv.edit(
        "mPixelShapeOut",
        """    private float mIconOffsetY;

    public FloatingIconView(Context context) {
""",
        """    private float mIconOffsetY;

    // @M@ scratch/state for PixelIconLayers
    private final float[] mPixelShapeOut = new float[1];
    private boolean mPixelMotionFinishing;

    public FloatingIconView(Context context) {
""",
        "FloatingIconView fields",
    )
    fiv.edit(
        "PixelIconLayers.onFloatingUpdate",
        """        setAlpha(isLaidOut() || taskViewDrawAlpha < 255 ? alpha : 0f);
        mClipIconView.update(rect, progress, shapeProgressStart, cornerRadius, isOpening, this,
                mLauncher.getDeviceProfile(), taskViewDrawAlpha);
""",
        """        // @M@ layered icon: may force alpha/shape start so the fg/bg composite drives the reveal
        if (PixelMotionPrefs.iconEnabled(mLauncher)) {
            mPixelShapeOut[0] = shapeProgressStart;
            alpha = PixelIconLayers.onFloatingUpdate(this, mClipIconView, alpha, rect, progress,
                    shapeProgressStart, isOpening,
                    mClipIconView.isAdaptiveIconForPixelMotion(),
                    mClipIconView.isFolderIconForPixelMotion(),
                    mClipIconView.getForegroundForPixelMotion(),
                    mClipIconView.getBackgroundForPixelMotion(),
                    mPixelShapeOut);
            shapeProgressStart = mPixelShapeOut[0];
        }
        setAlpha(isLaidOut() || taskViewDrawAlpha < 255 ? alpha : 0f);
        mClipIconView.update(rect, progress, shapeProgressStart, cornerRadius, isOpening, this,
                mLauncher.getDeviceProfile(), taskViewDrawAlpha);
""",
        "update hook",
    )
    fiv.edit(
        "PixelIconLayers.shouldDeferAnimationEnd",
        """    @Override
    public void onAnimationEnd(Animator animator) {
        if (mLoadIconSignal != null) {
""",
        """    @Override
    public void onAnimationEnd(Animator animator) {
        // @M@ wait (bounded) for the landing foreground spring before really finishing
        if (!mPixelMotionFinishing
                && PixelIconLayers.shouldDeferAnimationEnd(this, mClipIconView, animator)) {
            return;
        }
        if (mLoadIconSignal != null) {
""",
        "deferred animation end",
    )
    fiv.edit(
        "onAnimationEndForPixelMotion",
        """    public void setOnTargetChangeListener(Runnable onTargetChangeListener) {
        mOnTargetChangeRunnable = onTargetChangeListener;
    }
""",
        """    public void setOnTargetChangeListener(Runnable onTargetChangeListener) {
        mOnTargetChangeRunnable = onTargetChangeListener;
    }

    /** @M@ target rect of the original icon (read by PixelIconLayers). */
    public RectF getPositionOutForPixelMotion() {
        return mPositionOut;
    }

    /** @M@ the clip child that PixelIconLayers registers frames against. */
    public ClipIconView getClipIconViewForPixelMotion() {
        return mClipIconView;
    }

    /** @M@ completes a deferred end without re-entering the landing wait. */
    public void onAnimationEndForPixelMotion(Animator animator) {
        mPixelMotionFinishing = true;
        try {
            onAnimationEnd(animator);
        } finally {
            mPixelMotionFinishing = false;
        }
    }
""",
        "FloatingIconView accessors",
    )
    fiv.edit(
        "PixelIconLayers.markFastFinish",
        """    public void fastFinish() {
        if (mFastFinishRunnable != null) {
""",
        """    public void fastFinish() {
        PixelIconLayers.markFastFinish(mClipIconView); // @M@ cancel landing tail
        if (mFastFinishRunnable != null) {
""",
        "fastFinish hook",
    )
    fiv.edit(
        "PixelIconLayers.clear(mClipIconView)",
        """        mClipIconView.recycle();
        mBtvDrawable.setBackground(null);
""",
        """        PixelIconLayers.clear(mClipIconView); // @M@ drop frame state, bump generation
        PixelIconLayers.clearOpeningFade(this);
        mClipIconView.recycle();
        mBtvDrawable.setBackground(null);
""",
        "recycle hook",
    )
    fiv.commit()

    helper = FilePatch(
        launcher / "quickstep/src/com/android/quickstep/util/FloatingIconViewHelper.kt",
        pm("PixelIconLayers"), kotlin=True)
    helper.edit(
        "PixelIconLayers.register",
        """        if (!isOpening) {
            launcher.offsetBoundsXToHotseatIfApplicable(positionOut, originalView)
""",
        """        // @M@ establish the opening/closing layered-icon frame for this floating view
        PixelIconLayers.register(floatingIconView.clipIconViewForPixelMotion, isOpening)
        if (!isOpening) {
            launcher.offsetBoundsXToHotseatIfApplicable(positionOut, originalView)
""",
        "register frame",
    )
    helper.commit()


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SOURCE_DIR or Launcher3 root>")
    repo, launcher = resolve_paths(Path(sys.argv[1]))
    if not launcher.is_dir():
        raise SystemExit(f"Launcher3 missing: {launcher}")
    if not (repo / VENDOR_REL).is_dir():
        raise SystemExit(f"vendor sources missing under {repo}")

    copy_sources(repo, launcher)
    patch_strings(launcher)
    patch_rect_spring_tracking(launcher)
    patch_abs_swipe(launcher)
    patch_opening_curves(launcher)
    patch_opening_start(launcher)
    patch_workspace_shift_sites(launcher)
    patch_page_recoil(launcher)
    patch_fling_bind(launcher)
    patch_reveal(launcher)
    patch_settings(launcher)
    patch_icon_layers(launcher)

    print("[pixel-motion] apply complete:")
    print("[pixel-motion]   done: helpers, strings, RectFSpringAnim landing, 15deg diagonal HOME,")
    print("[pixel-motion]         opening curves + start, workspace shift sites, page recoil,")
    print("[pixel-motion]         fling bind + drag fraction, reveal (fixed home + 100ms),")
    print("[pixel-motion]         settings UI, icon layers (floating/clip/helper)")
    print("[pixel-motion]   gate: LAUNCHER_PIXEL_MOTION vs ColorOS spring in apply-aurora-pixel-motion.sh")
    print("[pixel-motion]   remaining: compile Launcher3QuickStep + on-device checklist section 6")


if __name__ == "__main__":
    main()
