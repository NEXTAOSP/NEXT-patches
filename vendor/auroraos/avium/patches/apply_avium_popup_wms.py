#!/usr/bin/env python3
"""Port Rising/Avium Pop-Up mini-window (modes 101/102) onto Voltage (idempotent)."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

MARKER = "AuroraOS: Avium PopUp WMS"
ROOT = Path(__file__).resolve().parents[4]
AVIUM_FB = ROOT / "vendor/aviumui/android_frameworks_base"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[popup-wms] patched {path.name}")


def warn(label: str, detail: str) -> None:
    print(f"[popup-wms] WARN {label}: {detail}")


def replace_once(text: str, old: str, new: str, label: str) -> str:
    if old not in text:
        if new.strip()[:40] in text:
            return text
        warn(label, "anchor missing")
        return text
    return text.replace(old, new, 1)


def copy_file(src: Path, dst: Path) -> None:
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)
    print(f"[popup-wms] copy {dst.name}")


def copy_popup_sources(source: Path) -> None:
    fb = source / "frameworks/base"
    copies = [
        ("core/java/org/rising/view/PopUpViewManager.java", "core/java/org/rising/view/PopUpViewManager.java"),
        ("core/java/org/rising/DebugConstants.java", "core/java/org/rising/DebugConstants.java"),
        ("core/java/com/android/internal/util/android/PopUpSettingsHelper.java",
         "core/java/com/android/internal/util/android/PopUpSettingsHelper.java"),
        ("core/java/android/view/animation/RadiusAnimation.java",
         "core/java/android/view/animation/RadiusAnimation.java"),
        ("core/java/android/view/animation/TranslateXAnimation.java",
         "core/java/android/view/animation/TranslateXAnimation.java"),
        ("core/java/android/view/animation/TranslateYAnimation.java",
         "core/java/android/view/animation/TranslateYAnimation.java"),
        ("core/java/android/view/WindowLayoutExt.java", "core/java/android/view/WindowLayoutExt.java"),
        ("core/java/android/content/res/ConfigurationExt.java",
         "core/java/android/content/res/ConfigurationExt.java"),
        ("core/java/android/app/ActivityOptionsExt.java",
         "core/java/android/app/ActivityOptionsExt.java"),
        ("libs/WindowManager/Shell/src/com/android/wm/shell/popupview/PopUpViewTransitionHandler.java",
         "libs/WindowManager/Shell/src/com/android/wm/shell/popupview/PopUpViewTransitionHandler.java"),
        ("libs/WindowManager/Shell/src/com/android/wm/shell/popupview/PopUpViewTransitionAnimationRunner.java",
         "libs/WindowManager/Shell/src/com/android/wm/shell/popupview/PopUpViewTransitionAnimationRunner.java"),
        ("libs/WindowManager/Shell/src/com/android/wm/shell/popupview/PopUpViewTransitionAnimationSpec.java",
         "libs/WindowManager/Shell/src/com/android/wm/shell/popupview/PopUpViewTransitionAnimationSpec.java"),
        ("libs/WindowManager/Shell/src/com/android/wm/shell/popupview/PopUpViewTransitionAnimationAdapter.java",
         "libs/WindowManager/Shell/src/com/android/wm/shell/popupview/PopUpViewTransitionAnimationAdapter.java"),
    ]
    wm_names = [
        "PopUpWindowController.java",
        "PopUpAppStarter.java",
        "PopUpBroadcastReceiver.java",
        "PopUpSettingsConfig.java",
        "PopUpAnimationController.java",
        "PinnedWindowOverlayController.java",
        "PinnedWindowOverlayView.java",
        "PinnedWindowDismissView.java",
        "DimmerWindow.java",
        "MiniWindowEdgeBarHelper.java",
        "TaskWindowSurfaceInfo.java",
        "WindowResizingAlgorithm.java",
        "TopActivityRecorder.java",
        "WindowContainerExt.java",
        "WindowChangeAnimationSpecExt.java",
        "TransitionInfoExt.java",
        "SurfaceAnimatorExt.java",
        "SurfaceFreezerExt.java",
    ]
    for name in wm_names:
        copies.append(
            (f"services/core/java/com/android/server/wm/{name}",
             f"services/core/java/com/android/server/wm/{name}")
        )
    for rel_src, rel_dst in copies:
        src = AVIUM_FB / rel_src
        if not src.is_file():
            warn("copy", f"missing {rel_src}")
            continue
        copy_file(src, fb / rel_dst)

    res_src = AVIUM_FB / "core/res/res"
    res_dst = fb / "core/res/res"
    for kind in ("layout", "drawable"):
        for p in (res_src / kind).glob("pinned_window*"):
            copy_file(p, res_dst / kind / p.name)


def adapt_copied(source: Path) -> None:
    radius = source / "frameworks/base/core/java/android/view/animation/RadiusAnimation.java"
    if radius.is_file():
        text = read(radius)
        if "obtainStyledAttributes" in text:
            text = text.replace(
                """    public RadiusAnimation(Context context, AttributeSet attrs) {
        super(context, attrs);

        TypedArray a = context.obtainStyledAttributes(attrs,
                com.android.internal.R.styleable.RadiusAnimation);

        mFromRadius = a.getFloat(
                com.android.internal.R.styleable.RadiusAnimation_fromRadius, 0.0f);
        mToRadius = a.getFloat(
                com.android.internal.R.styleable.RadiusAnimation_toRadius, 0.0f);

        a.recycle();
    }""",
                """    public RadiusAnimation(Context context, AttributeSet attrs) {
        super(context, attrs);
        mFromRadius = 0.0f;
        mToRadius = 0.0f;
    }""",
            )
            text = text.replace("import android.content.res.TypedArray;\n", "")
            write(radius, text)

    popup = source / "frameworks/base/services/core/java/com/android/server/wm/PopUpWindowController.java"
    if popup.is_file():
        text = read(popup)
        if "import android.content.om.IOverlayManager;" in text:
            text = text.replace("import android.content.om.IOverlayManager;\n", "")
            write(popup, text)

    wc_ext = source / "frameworks/base/services/core/java/com/android/server/wm/WindowContainerExt.java"
    if wc_ext.is_file():
        text = read(wc_ext)
        text = text.replace(
            "    @Override\n    public void onAnimationLeashDestroyed(Transaction t) {",
            "    public void onAnimationLeashDestroyed(Transaction t) {",
        )
        write(wc_ext, text)

    for rel in (
        "services/core/java/com/android/server/wm/PopUpWindowController.java",
        "services/core/java/com/android/server/wm/TaskWindowSurfaceInfo.java",
        "services/core/java/com/android/server/wm/PinnedWindowOverlayController.java",
    ):
        path = source / "frameworks/base" / rel
        if not path.is_file():
            continue
        text = read(path)
        orig = text
        text = text.replace(".getIWindow()", ".mClient")
        text = text.replace(
            "mService.windowForClientLocked(session, window, false)",
            "mService.windowForClient(session, window.asBinder())",
        )
        if text != orig:
            write(path, text)

    popup_ctl = source / "frameworks/base/services/core/java/com/android/server/wm/PopUpWindowController.java"
    if popup_ctl.is_file():
        text = read(popup_ctl)
        orig = text
        text = text.replace(
            "                if (existingPinnedTask != null && existingPinnedTask != taskOrRootTask) {\n"
            "                    TopActivityRecorder.getInstance().clearPinnedWindow();\n"
            "                    PinnedWindowOverlayController.getInstance().setTask(null);\n"
            "                    final Task existingRootTask = existingPinnedTask.getRootTask();\n"
            "                    if (existingRootTask != null) {\n"
            "                        existingPinnedTask.removeIfPossible(\"replace-pinned-window\");\n"
            "                    }\n"
            "                }",
            "                if (existingPinnedTask != null\n"
            "                        && existingPinnedTask != taskOrRootTask\n"
            "                        && existingPinnedTask.getRootTask() != rootTask) {\n"
            "                    TopActivityRecorder.getInstance().clearPinnedWindow();\n"
            "                    PinnedWindowOverlayController.getInstance().setTask(null);\n"
            "                    final TaskWindowSurfaceInfo existingInfo =\n"
            "                            existingPinnedTask.mWindowContainerExt.getTaskWindowSurfaceInfo();\n"
            "                    if (existingInfo != null) {\n"
            "                        existingInfo.cancelPopUpViewAnimation();\n"
            "                    }\n"
            "                    existingPinnedTask.removeIfPossible(\"replace-pinned-window\");\n"
            "                }",
        )
        text = text.replace(
            "                if (existingPinnedTask != null && existingPinnedTask != task) {\n"
            "                    TopActivityRecorder.getInstance().clearPinnedWindow();\n"
            "                    PinnedWindowOverlayController.getInstance().setTask(null);\n"
            "                    final Task existingRootTask = existingPinnedTask.getRootTask();\n"
            "                    if (existingRootTask != null) {\n"
            "                        existingPinnedTask.removeIfPossible(\"replace-pinned-window\");\n"
            "                    }\n"
            "                }",
            "                if (existingPinnedTask != null && existingPinnedTask != task\n"
            "                        && existingPinnedTask.getRootTask() != rootTask) {\n"
            "                    TopActivityRecorder.getInstance().clearPinnedWindow();\n"
            "                    PinnedWindowOverlayController.getInstance().setTask(null);\n"
            "                    final TaskWindowSurfaceInfo existingInfo =\n"
            "                            existingPinnedTask.mWindowContainerExt.getTaskWindowSurfaceInfo();\n"
            "                    if (existingInfo != null) {\n"
            "                        existingInfo.cancelPopUpViewAnimation();\n"
            "                    }\n"
            "                    existingPinnedTask.removeIfPossible(\"replace-pinned-window\");\n"
            "                }",
        )
        if text != orig:
            write(popup_ctl, text)

    edge = source / "frameworks/base/services/core/java/com/android/server/wm/MiniWindowEdgeBarHelper.java"
    if edge.is_file():
        text = read(edge)
        orig = text
        text = text.replace(
            "                PopUpWindowController.getInstance().enterPinnedWindowingMode(mTask);",
            "                final Task root = mTask.getRootTask();\n"
            "                PopUpWindowController.getInstance().enterPinnedWindowingModeFromDimmer(\n"
            "                        root != null ? root : mTask);",
        )
        if text != orig:
            write(edge, text)

    anim = source / "frameworks/base/services/core/java/com/android/server/wm/PopUpAnimationController.java"
    if anim.is_file():
        text = read(anim)
        orig = text
        text = text.replace(
            """    private void doWindowTransition(int x, int y, float scale, int boundWidth, int boundHeight) {
        final SurfaceControl leash = mTask.mSurfaceControl;
        if (leash != null && leash.isValid()) {
            final float cornerRadius = mTask.mWindowContainerExt.getTaskWindowSurfaceInfo().getCornerRadius();
            mTask.getSyncTransaction().setPosition(leash, x, y)
                    .setWindowCrop(leash, boundWidth, boundHeight)
                    .setScale(leash, scale, scale)
                    .setCornerRadius(leash, cornerRadius)
                    .show(leash).apply();
        }
    }""",
            """    private void doWindowTransition(int x, int y, float scale, int boundWidth, int boundHeight) {
        if (mTask == null) {
            return;
        }
        final SurfaceControl leash = mTask.mSurfaceControl;
        if (leash == null || !leash.isValid()) {
            return;
        }
        try {
            final float cornerRadius = mTask.mWindowContainerExt.getTaskWindowSurfaceInfo().getCornerRadius();
            mTask.getSyncTransaction().setPosition(leash, x, y)
                    .setWindowCrop(leash, boundWidth, boundHeight)
                    .setScale(leash, scale, scale)
                    .setCornerRadius(leash, cornerRadius)
                    .show(leash).apply();
        } catch (RuntimeException e) {
            Slog.w(TAG, "doWindowTransition skipped, surface gone", e);
        }
    }""",
        )
        if text != orig:
            write(anim, text)


def patch_window_configuration(source: Path) -> None:
    path = source / "frameworks/base/core/java/android/app/WindowConfiguration.java"
    text = read(path)
    if "WINDOWING_MODE_MINI_WINDOW_EXT" in text:
        print("[popup-wms] skip WindowConfiguration (already patched)")
        return
    text = replace_once(
        text,
        "    public static final int WINDOWING_MODE_MULTI_WINDOW = 6;\n\n    /** @hide */\n    @IntDef(prefix = { \"WINDOWING_MODE_\" }, value = {\n            WINDOWING_MODE_UNDEFINED,\n            WINDOWING_MODE_FULLSCREEN,\n            WINDOWING_MODE_MULTI_WINDOW,\n            WINDOWING_MODE_PINNED,\n            WINDOWING_MODE_FREEFORM,\n    })",
        "    public static final int WINDOWING_MODE_MULTI_WINDOW = 6;\n\n"
        f"    /** @hide {MARKER} */\n"
        "    public static final int WINDOWING_MODE_PINNED_WINDOW_EXT = 101;\n"
        f"    /** @hide {MARKER} */\n"
        "    public static final int WINDOWING_MODE_MINI_WINDOW_EXT = 102;\n\n"
        "    /** @hide */\n    @IntDef(prefix = { \"WINDOWING_MODE_\" }, value = {\n"
        "            WINDOWING_MODE_UNDEFINED,\n"
        "            WINDOWING_MODE_FULLSCREEN,\n"
        "            WINDOWING_MODE_MULTI_WINDOW,\n"
        "            WINDOWING_MODE_PINNED,\n"
        "            WINDOWING_MODE_FREEFORM,\n"
        "            WINDOWING_MODE_PINNED_WINDOW_EXT,\n"
        "            WINDOWING_MODE_MINI_WINDOW_EXT,\n"
        "    })",
        "wc-modes",
    )
    text = replace_once(
        text,
        "        return mWindowingMode == WINDOWING_MODE_FREEFORM\n"
        "                || mWindowingMode == WINDOWING_MODE_MULTI_WINDOW;\n    }",
        "        return mWindowingMode == WINDOWING_MODE_FREEFORM\n"
        "                || mWindowingMode == WINDOWING_MODE_MULTI_WINDOW\n"
        "                || isPopUpWindowMode();\n    }",
        "wc-resize",
    )
    text = replace_once(
        text,
        "        return windowingMode == WINDOWING_MODE_FREEFORM || windowingMode == WINDOWING_MODE_PINNED;\n    }",
        "        return windowingMode == WINDOWING_MODE_FREEFORM || windowingMode == WINDOWING_MODE_PINNED\n"
        "                || isPopUpWindowMode(windowingMode);\n    }",
        "wc-floating",
    )
    text = replace_once(
        text,
        "        return windowingMode != WINDOWING_MODE_FULLSCREEN\n"
        "                && windowingMode != WINDOWING_MODE_UNDEFINED;\n    }",
        "        return windowingMode != WINDOWING_MODE_FULLSCREEN\n"
        "                && windowingMode != WINDOWING_MODE_UNDEFINED\n"
        "                && !isPopUpWindowMode(windowingMode);\n    }",
        "wc-multi",
    )
    text = replace_once(
        text,
        "        return mWindowingMode != WINDOWING_MODE_PINNED;\n    }\n\n    /**\n     * Returns true if the container associated with this window configuration is always-on-top",
        "        return mWindowingMode != WINDOWING_MODE_PINNED\n                && !isPinnedExtWindowMode();\n    }\n\n    /**\n     * Returns true if the container associated with this window configuration is always-on-top",
        "wc-keys",
    )
    text = replace_once(
        text,
        "        return mWindowingMode == WINDOWING_MODE_FREEFORM\n                    || mWindowingMode == WINDOWING_MODE_MULTI_WINDOW;\n    }",
        "        return mWindowingMode == WINDOWING_MODE_FREEFORM\n                    || mWindowingMode == WINDOWING_MODE_MULTI_WINDOW\n                    || isPopUpWindowMode();\n    }",
        "wc-aot",
    )
    helpers = """
    /** @hide */
    public boolean isPinnedExtWindowMode() {
        return isPinnedExtWindowMode(mWindowingMode);
    }

    /** @hide */
    public boolean isMiniExtWindowMode() {
        return isMiniExtWindowMode(mWindowingMode);
    }

    /** @hide */
    public boolean isPopUpWindowMode() {
        return isPinnedExtWindowMode() || isMiniExtWindowMode();
    }

    /** @hide */
    public static boolean isPinnedExtWindowMode(@WindowingMode int windowingMode) {
        return windowingMode == WINDOWING_MODE_PINNED_WINDOW_EXT;
    }

    /** @hide */
    public static boolean isMiniExtWindowMode(@WindowingMode int windowingMode) {
        return windowingMode == WINDOWING_MODE_MINI_WINDOW_EXT;
    }

    /** @hide */
    public static boolean isPopUpWindowMode(@WindowingMode int windowingMode) {
        return isPinnedExtWindowMode(windowingMode) || isMiniExtWindowMode(windowingMode);
    }

"""
    if "isPopUpWindowMode(@WindowingMode" not in text:
        text = replace_once(
            text,
            "    /** @hide */\n"
            "    @NonNull\n"
            "    public static String windowingModeToString(@WindowingMode int windowingMode) {",
            helpers
            + "    /** @hide */\n"
            + "    @NonNull\n"
            + "    public static String windowingModeToString(@WindowingMode int windowingMode) {",
            "wc-helpers",
        )
    text = replace_once(
        text,
        "            case WINDOWING_MODE_FREEFORM: return \"freeform\";\n            default:",
        "            case WINDOWING_MODE_FREEFORM: return \"freeform\";\n"
        "            case WINDOWING_MODE_PINNED_WINDOW_EXT: return \"pinned-window-ext\";\n"
        "            case WINDOWING_MODE_MINI_WINDOW_EXT: return \"mini-window-ext\";\n"
        "            default:",
        "wc-tostring",
    )
    write(path, text)


def patch_window_manager_types(source: Path) -> None:
    path = source / "frameworks/base/core/java/android/view/WindowManager.java"
    text = read(path)
    if "TYPE_MINI_WINDOW_DIMMER" in text:
        print("[popup-wms] skip WindowManager types")
        return
    text = replace_once(
        text,
        "        public static final int TYPE_STATUS_BAR_ADDITIONAL = FIRST_SYSTEM_WINDOW + 41;\n\n"
        "        /**\n         * End of types of system windows.\n         */",
        "        public static final int TYPE_STATUS_BAR_ADDITIONAL = FIRST_SYSTEM_WINDOW + 41;\n\n"
        f"        /** @hide {MARKER} */\n"
        "        public static final int TYPE_MINI_WINDOW_DIMMER = FIRST_SYSTEM_WINDOW + 101;\n"
        f"        /** @hide {MARKER} */\n"
        "        public static final int TYPE_PINNED_WINDOW_DISMISS_HINT = FIRST_SYSTEM_WINDOW + 102;\n\n"
        "        /**\n         * End of types of system windows.\n         */",
        "wm-types",
    )
    text = replace_once(
        text,
        "                TYPE_STATUS_BAR_ADDITIONAL,\n                // TODO(b/398759994): Rename to TYPE_INVALID",
        "                TYPE_STATUS_BAR_ADDITIONAL,\n"
        "                TYPE_MINI_WINDOW_DIMMER,\n"
        "                TYPE_PINNED_WINDOW_DISMISS_HINT,\n"
        "                // TODO(b/398759994): Rename to TYPE_INVALID",
        "wm-intdef",
    )
    write(path, text)


def patch_transition_info(source: Path) -> None:
    path = source / "frameworks/base/core/java/android/window/TransitionInfo.java"
    text = read(path)
    if "FLAG_SCHEDULE_POP_UP_VIEW" in text:
        print("[popup-wms] skip TransitionInfo flags")
    else:
        text = replace_once(
            text,
            "    public static final int FLAG_FIRST_CUSTOM = 1 << 26;\n",
            "    public static final int FLAG_FIRST_CUSTOM = 1 << 26;\n\n"
            f"    /** @hide {MARKER} */\n"
            "    public static final int FLAG_SCHEDULE_POP_UP_VIEW = FLAG_FIRST_CUSTOM << 1;\n"
            "    /** @hide */\n"
            "    public static final int FLAG_LAUNCH_POP_UP_VIEW_FROM_RECENTS = FLAG_FIRST_CUSTOM << 2;\n"
            "    /** @hide */\n"
            "    public static final int FLAG_EXIT_POP_UP_VIEW_BY_DRAG = FLAG_FIRST_CUSTOM << 3;\n"
            "    /** @hide */\n"
            "    public static final int FLAG_EXIT_POP_UP_VIEW_DISPLAY_ROTATION = FLAG_FIRST_CUSTOM << 4;\n"
            "    /** @hide */\n"
            "    public static final int FLAG_POP_UP_VIEW = FLAG_SCHEDULE_POP_UP_VIEW |\n"
            "                                               FLAG_LAUNCH_POP_UP_VIEW_FROM_RECENTS |\n"
            "                                               FLAG_EXIT_POP_UP_VIEW_BY_DRAG;\n",
            "ti-flags",
        )
        text = replace_once(
            text,
            "            FLAG_CHANGED_INTERACTIVE,\n            FLAG_FIRST_CUSTOM\n    })",
            "            FLAG_CHANGED_INTERACTIVE,\n            FLAG_FIRST_CUSTOM,\n"
            "            FLAG_SCHEDULE_POP_UP_VIEW,\n"
            "            FLAG_LAUNCH_POP_UP_VIEW_FROM_RECENTS,\n"
            "            FLAG_EXIT_POP_UP_VIEW_BY_DRAG,\n"
            "            FLAG_EXIT_POP_UP_VIEW_DISPLAY_ROTATION,\n"
            "            FLAG_POP_UP_VIEW\n    })",
            "ti-intdef",
        )
    if "class PopUpView implements Parcelable" not in text:
        text = replace_once(
            text,
            "        private IBinder mTaskFragmentToken = null;\n",
            "        private IBinder mTaskFragmentToken = null;\n"
            f"        /** {MARKER} */\n"
            "        public PopUpView mPopUpView = new PopUpView();\n",
            "ti-field",
        )
        text = replace_once(
            text,
            "            mTaskFragmentToken = in.readStrongBinder();\n        }",
            "            mTaskFragmentToken = in.readStrongBinder();\n"
            "            mPopUpView = in.readTypedObject(PopUpView.CREATOR);\n"
            "            if (mPopUpView == null) {\n                mPopUpView = new PopUpView();\n            }\n"
            "        }",
            "ti-read",
        )
        text = replace_once(
            text,
            "            dest.writeStrongBinder(mTaskFragmentToken);\n        }",
            "            dest.writeStrongBinder(mTaskFragmentToken);\n"
            "            dest.writeTypedObject(mPopUpView, flags);\n"
            "        }",
            "ti-write",
        )
        if "out.mTaskFragmentToken = mTaskFragmentToken;" in text and "out.mPopUpView" not in text:
            text = replace_once(
                text,
                "            out.mTaskFragmentToken = mTaskFragmentToken;\n",
                "            out.mTaskFragmentToken = mTaskFragmentToken;\n"
                "            out.mPopUpView = mPopUpView;\n",
                "ti-copy",
            )
        setter = """
        /** Sets Pop-Up View info. */
        public void setPopUpViewInfo(
                android.graphics.Point startPos,
                android.graphics.Point endPos,
                float startScale,
                float endScale,
                float startCornerRadius,
                float endCornerRadius,
                android.graphics.Rect appBounds,
                android.graphics.Rect windowCrop,
                android.graphics.Rect startDragBounds) {
            mPopUpView.mStartPos = startPos;
            mPopUpView.mEndPos = endPos;
            mPopUpView.mStartScale = startScale;
            mPopUpView.mEndScale = endScale;
            mPopUpView.mStartCornerRadius = startCornerRadius;
            mPopUpView.mEndCornerRadius = endCornerRadius;
            mPopUpView.mAppBounds = appBounds;
            mPopUpView.mWindowCrop = windowCrop;
            mPopUpView.mStartDragBounds = startDragBounds;
        }

"""
        text = replace_once(
            text,
            "        public IBinder getTaskFragmentToken() {\n            return mTaskFragmentToken;\n        }\n",
            "        public IBinder getTaskFragmentToken() {\n            return mTaskFragmentToken;\n        }\n"
            + setter,
            "ti-setter",
        )
        popup_cls = r'''
        public static final class PopUpView implements Parcelable {
            public android.graphics.Point mStartPos = new android.graphics.Point();
            public android.graphics.Point mEndPos = new android.graphics.Point();
            public float mStartScale;
            public float mEndScale;
            public float mStartCornerRadius;
            public float mEndCornerRadius;
            public android.graphics.Rect mAppBounds = new android.graphics.Rect();
            public android.graphics.Rect mWindowCrop = new android.graphics.Rect();
            public android.graphics.Rect mStartDragBounds = new android.graphics.Rect();

            public PopUpView() {}

            private PopUpView(Parcel in) {
                mStartPos.readFromParcel(in);
                mEndPos.readFromParcel(in);
                mStartScale = in.readFloat();
                mEndScale = in.readFloat();
                mStartCornerRadius = in.readFloat();
                mEndCornerRadius = in.readFloat();
                mAppBounds.readFromParcel(in);
                mWindowCrop.readFromParcel(in);
                mStartDragBounds.readFromParcel(in);
            }

            @Override
            public void writeToParcel(Parcel dest, int flags) {
                mStartPos.writeToParcel(dest, flags);
                mEndPos.writeToParcel(dest, flags);
                dest.writeFloat(mStartScale);
                dest.writeFloat(mEndScale);
                dest.writeFloat(mStartCornerRadius);
                dest.writeFloat(mEndCornerRadius);
                mAppBounds.writeToParcel(dest, flags);
                mWindowCrop.writeToParcel(dest, flags);
                mStartDragBounds.writeToParcel(dest, flags);
            }

            @NonNull
            public static final Creator<PopUpView> CREATOR = new Creator<PopUpView>() {
                @Override
                public PopUpView createFromParcel(Parcel in) {
                    return new PopUpView(in);
                }
                @Override
                public PopUpView[] newArray(int size) {
                    return new PopUpView[size];
                }
            };

            @Override
            public int describeContents() {
                return 0;
            }
        }
'''
        # Insert PopUpView before closing of Change class (before AnimationOptions)
        text = replace_once(
            text,
            "        @NonNull\n        public static final Creator<Change> CREATOR =",
            popup_cls + "\n        @NonNull\n        public static final Creator<Change> CREATOR =",
            "ti-popupcls",
        )
    write(path, text)


def patch_transition_changeinfo(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/Transition.java"
    text = read(path)
    if "FLAG_CHANGE_SHOULD_SKIP_TRANSITIONS" not in text:
        text = replace_once(
            text,
            "        private static final int FLAG_CHANGE_FOCUS = 0x200;\n",
            "        private static final int FLAG_CHANGE_FOCUS = 0x200;\n\n"
            f"        /** {MARKER}: do not collide with FLAG_BACK_GESTURE_ANIMATION (0x80) */\n"
            "        static final int FLAG_CHANGE_SHOULD_SKIP_TRANSITIONS = 0x400;\n",
            "tr-flag",
        )
    if "static final class PopUpViewInfo" not in text:
        text = replace_once(
            text,
            "            if ((mFlags & FLAG_CHANGE_CONFIG_AT_END) != 0) {",
            "            if ((mFlags & FLAG_CHANGE_CONFIG_AT_END) != 0) {",
            "tr-skip-same",
        )
        # append inner class before ChangeInfo closing — find last method of ChangeInfo
        if "static final class PopUpViewInfo" not in text:
            # Insert before "    void deferTransitionReady()" which follows ChangeInfo in Avium;
            # Voltage has it after ChangeInfo as well.
            needle = "    void deferTransitionReady() {"
            insert = (
                "        static final class PopUpViewInfo {\n"
                "            android.graphics.Point mStartPos = new android.graphics.Point();\n"
                "            android.graphics.Point mEndPos = new android.graphics.Point();\n"
                "            float mStartScale;\n"
                "            float mEndScale;\n"
                "            float mStartCornerRadius;\n"
                "            float mEndCornerRadius;\n"
                "            android.graphics.Rect mAppBounds = new android.graphics.Rect();\n"
                "            android.graphics.Rect mWindowCrop = new android.graphics.Rect();\n"
                "            android.graphics.Rect mStartDragBounds = new android.graphics.Rect();\n"
                "        }\n"
                "    }\n\n"
                "    void deferTransitionReady() {"
            )
            # Voltage ChangeInfo already closed before deferTransitionReady. Only add inner class
            # inside ChangeInfo — look for FLAG_CHANGE_FOCUS intdef close then class end.
            if needle in text and "class PopUpViewInfo" not in text:
                # Don't double-close ChangeInfo. Insert PopUpViewInfo as a sibling is wrong.
                # Find "    static class ChangeInfo {" block end: the deferTransitionReady is
                # OUTSIDE ChangeInfo. Insert before the closing brace of ChangeInfo.
                idx = text.find("    void deferTransitionReady() {")
                if idx != -1:
                    before = text[:idx]
                    # last "    }\n\n" before defer is ChangeInfo close
                    close = before.rfind("    }\n\n")
                    if close != -1:
                        text = (
                            before[:close]
                            + "        static final class PopUpViewInfo {\n"
                            + "            android.graphics.Point mStartPos = new android.graphics.Point();\n"
                            + "            android.graphics.Point mEndPos = new android.graphics.Point();\n"
                            + "            float mStartScale;\n"
                            + "            float mEndScale;\n"
                            + "            float mStartCornerRadius;\n"
                            + "            float mEndCornerRadius;\n"
                            + "            android.graphics.Rect mAppBounds = new android.graphics.Rect();\n"
                            + "            android.graphics.Rect mWindowCrop = new android.graphics.Rect();\n"
                            + "            android.graphics.Rect mStartDragBounds = new android.graphics.Rect();\n"
                            + "        }\n"
                            + before[close:]
                            + text[idx:]
                        )
    write(path, text)


def patch_transformation(source: Path) -> None:
    path = source / "frameworks/base/core/java/android/view/animation/Transformation.java"
    text = read(path)
    if "setCornerRadius" in text:
        return
    text = replace_once(
        text,
        "    public Insets getInsets() {\n        return mInsets;\n    }\n",
        "    public Insets getInsets() {\n        return mInsets;\n    }\n\n"
        f"    // {MARKER}\n"
        "    private float mCornerRadius;\n"
        "    /** @hide */\n"
        "    public void setCornerRadius(float cornerRadius) {\n"
        "        mCornerRadius = cornerRadius;\n"
        "    }\n"
        "    /** @hide */\n"
        "    public float getCornerRadius() {\n"
        "        return mCornerRadius;\n"
        "    }\n",
        "xform-radius",
    )
    write(path, text)


def patch_wms_ext(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/WindowManagerServiceExt.java"
    text = read(path)
    if "PopUpWindowController.getInstance().init" in text:
        print("[popup-wms] skip WMS Ext popup init")
        return
    text = replace_once(
        text,
        "        DisplayResolutionController.getInstance().init(wms.mContext, wms);\n    }",
        "        DisplayResolutionController.getInstance().init(wms.mContext, wms);\n"
        f"        // {MARKER}\n"
        "        PopUpWindowController.getInstance().init(wms.mContext, wms);\n    }",
        "ext-init",
    )
    text = replace_once(
        text,
        "        DisplayResolutionController.getInstance().systemReady();\n    }",
        "        DisplayResolutionController.getInstance().systemReady();\n"
        f"        // {MARKER}\n"
        "        PopUpWindowController.getInstance().systemReady();\n    }",
        "ext-ready",
    )
    write(path, text)


def patch_window_container(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/WindowContainer.java"
    text = read(path)
    if "mWindowContainerExt" not in text:
        text = replace_once(
            text,
            "    protected TrustedOverlayHost mOverlayHost;\n\n    WindowContainer(WindowManagerService wms) {",
            "    protected TrustedOverlayHost mOverlayHost;\n\n"
            f"    // {MARKER}\n"
            "    WindowContainerExt mWindowContainerExt;\n\n"
            "    WindowContainer(WindowManagerService wms) {",
            "wc-field",
        )
        text = replace_once(
            text,
            "        mSurfaceAnimator = new SurfaceAnimator(this, this::onAnimationFinished, wms);\n    }",
            "        mSurfaceAnimator = new SurfaceAnimator(this, this::onAnimationFinished, wms);\n"
            f"        // {MARKER}\n"
            "        mWindowContainerExt = new WindowContainerExt(this);\n    }",
            "wc-ctor",
        )
    if "mWindowContainerExt.onConfigurationChanged" not in text:
        text = replace_once(
            text,
            "    public void onConfigurationChanged(Configuration newParentConfig) {\n"
            "        super.onConfigurationChanged(newParentConfig);\n",
            "    public void onConfigurationChanged(Configuration newParentConfig) {\n"
            "        super.onConfigurationChanged(newParentConfig);\n"
            f"        // {MARKER}\n"
            "        if (mWindowContainerExt != null) {\n"
            "            mWindowContainerExt.onConfigurationChanged();\n"
            "        }\n",
            "wc-config",
        )
    if "mWindowContainerExt.setOrientation" not in text:
        text = replace_once(
            text,
            "                && (inMultiWindowMode()\n"
            "                        || !handlesOrientationChangeFromDescendant(requestedOrientation))) {\n"
            "            // Resolve the requested orientation.\n"
            "            onConfigurationChanged(parent.getConfiguration());\n",
            "                && (inMultiWindowMode()\n"
            "                        || !handlesOrientationChangeFromDescendant(requestedOrientation))\n"
            "                && !mWindowContainerExt.setOrientation(parent)) {\n"
            "            // Resolve the requested orientation.\n"
            "            onConfigurationChanged(parent.getConfiguration());\n",
            "wc-orient",
        )
    write(path, text)


def patch_activity_starter(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/ActivityStarter.java"
    text = read(path)
    if "PopUpWindowController.getInstance().computeBeforeExecuteRequest" not in text:
        text = replace_once(
            text,
            "        try {\n            onExecutionStarted();",
            "        try {\n"
            f"            // {MARKER}\n"
            "            PopUpWindowController.getInstance().computeBeforeExecuteRequest(mRequest);\n"
            "            onExecutionStarted();",
            "as-before",
        )
    if "PopUpWindowController.getInstance().computeLaunchParams" not in text:
        text = replace_once(
            text,
            "        mSupervisor.getLaunchParamsController().calculate(targetTask, r.info.windowLayout, r,\n"
            "                sourceRecord, mOptions, mRequest, PHASE_BOUNDS, mLaunchParams);\n"
            "        mPreferredTaskDisplayArea = mLaunchParams.hasPreferredTaskDisplayArea()",
            "        mSupervisor.getLaunchParamsController().calculate(targetTask, r.info.windowLayout, r,\n"
            "                sourceRecord, mOptions, mRequest, PHASE_BOUNDS, mLaunchParams);\n"
            f"        // {MARKER}\n"
            "        PopUpWindowController.getInstance().computeLaunchParams(mLaunchParams, mOptions, targetTask);\n"
            "        mPreferredTaskDisplayArea = mLaunchParams.hasPreferredTaskDisplayArea()",
            "as-params",
        )
    write(path, text)


def patch_task(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/Task.java"
    text = read(path)
    if "mWindowContainerExt.initTask" not in text:
        text = replace_once(
            text,
            "        super(atmService, null /* fragmentToken */, createdByOrganizer, false /* isEmbedded */);\n",
            "        super(atmService, null /* fragmentToken */, createdByOrganizer, false /* isEmbedded */);\n"
            f"        // {MARKER}\n"
            "        mWindowContainerExt.initTask(this);\n",
            "task-init",
        )
    if "PopUpWindowController.getInstance().removeChild" not in text:
        text = replace_once(
            text,
            "        } else if (!mReuseTask && shouldRemoveSelfOnLastChildRemoval()) {\n"
            "            reason += \", last child = \" + r + \" in \" + this;\n"
            "            removeIfPossible(reason);\n",
            "        } else if (!mReuseTask && shouldRemoveSelfOnLastChildRemoval()) {\n"
            f"            // {MARKER}\n"
            "            PopUpWindowController.getInstance().removeChild(this);\n"
            "            reason += \", last child = \" + r + \" in \" + this;\n"
            "            removeIfPossible(reason);\n",
            "task-remove",
        )
    if "mWindowContainerExt.transitionFreeze" not in text:
        text = replace_once(
            text,
            "        if (shouldStartChangeTransition(prevWinMode, mTmpPrevBounds)) {\n"
            "            mTransitionController.collectVisibleChange(this);\n"
            "        }\n",
            f"        // {MARKER}\n"
            "        mWindowContainerExt.transitionFreeze(this);\n"
            "        if (shouldStartChangeTransition(prevWinMode, mTmpPrevBounds)) {\n"
            "            mTransitionController.collectVisibleChange(this);\n"
            "            PopUpWindowController.getInstance().shouldInitializeChangeTransition(this, prevWinMode);\n"
            "        }\n",
            "task-freeze",
        )
    if "mWindowContainerExt.onWindowingModeChanged" not in text:
        text = replace_once(
            text,
            "        if (prevWindowingMode != getWindowingMode()) {\n"
            "            taskDisplayArea.onRootTaskWindowingModeChanged(this);\n"
            "        }\n",
            "        if (prevWindowingMode != getWindowingMode()) {\n"
            "            taskDisplayArea.onRootTaskWindowingModeChanged(this);\n"
            f"            // {MARKER}\n"
            "            mWindowContainerExt.onWindowingModeChanged(prevWindowingMode);\n"
            "        }\n",
            "task-winmode",
        )
    if "PopUpWindowController.getInstance().onRotationChanged" not in text:
        text = replace_once(
            text,
            "            taskDisplayArea.positionChildAt(POSITION_TOP, this, false /* includingParents */);\n"
            "        }\n"
            "    }\n\n"
            "    void resolveLeafTaskOnlyOverrideConfigs",
            "            taskDisplayArea.positionChildAt(POSITION_TOP, this, false /* includingParents */);\n"
            "        }\n"
            f"        // {MARKER}\n"
            "        if (prevRotation != getWindowConfiguration().getRotation()) {\n"
            "            PopUpWindowController.getInstance().onRotationChanged(this);\n"
            "        }\n"
            "    }\n\n"
            "    void resolveLeafTaskOnlyOverrideConfigs",
            "task-rot",
        )
    if "PopUpWindowController.getInstance().resetBounds" not in text:
        text = replace_once(
            text,
            "            } else if (isPip2ExperimentEnabled) {\n"
            "                super.setWindowingMode(windowingMode);\n"
            "            }\n\n"
            "            if (creating) {",
            "            } else if (isPip2ExperimentEnabled) {\n"
            "                super.setWindowingMode(windowingMode);\n"
            "            }\n\n"
            f"            // {MARKER}\n"
            "            PopUpWindowController.getInstance().resetBounds(this, currentMode, preferredWindowingMode);\n\n"
            "            if (creating) {",
            "task-bounds",
        )
    if "PopUpWindowController.getInstance().onPrepareSurfaces" not in text:
        text = replace_once(
            text,
            "    @Override\n"
            "    void updateSurfaceVisibility(SurfaceControl.Transaction t) {\n"
            "        t.setVisibility(mSurfaceControl, isVisible());\n"
            "    }\n",
            "    @Override\n"
            "    void prepareSurfaces() {\n"
            "        super.prepareSurfaces();\n"
            f"        // {MARKER}\n"
            "        PopUpWindowController.getInstance().onPrepareSurfaces(this, getSyncTransaction());\n"
            "    }\n\n"
            "    @Override\n"
            "    void updateSurfaceVisibility(SurfaceControl.Transaction t) {\n"
            "        t.setVisibility(mSurfaceControl, isVisible());\n"
            "    }\n",
            "task-prep",
        )
    if "isPopUpWindowMode()" not in text or "isResizeable(boolean" in text:
        if "getWindowConfiguration().isPopUpWindowMode()\n                || (mSupportsPictureInPicture" not in text:
            text = replace_once(
                text,
                "        return mForceResizeOverride || ActivityInfo.isResizeableMode(mResizeMode)\n"
                "                || (mSupportsPictureInPicture && checkPictureInPictureSupport);\n",
                "        return mForceResizeOverride || ActivityInfo.isResizeableMode(mResizeMode)\n"
                "                || getWindowConfiguration().isPopUpWindowMode()\n"
                "                || (mSupportsPictureInPicture && checkPictureInPictureSupport);\n",
                "task-resize",
            )
    write(path, text)


def patch_task_display_area(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/TaskDisplayArea.java"
    text = read(path)
    if "isPopUpWindowMode(windowingMode)" not in text:
        text = replace_once(
            text,
            "        if (windowingMode == WINDOWING_MODE_UNDEFINED\n"
            "                || windowingMode == WINDOWING_MODE_FULLSCREEN) {\n"
            "            return true;\n"
            "        }",
            "        if (windowingMode == WINDOWING_MODE_UNDEFINED\n"
            "                || windowingMode == WINDOWING_MODE_FULLSCREEN\n"
            "                || WindowConfiguration.isPopUpWindowMode(windowingMode)) {\n"
            "            return true;\n"
            "        }",
            "tda-supported",
        )
    if "PopUpWindowController.getInstance().getOrCreateRootTask" not in text:
        text = replace_once(
            text,
            "            if (windowingMode != WINDOWING_MODE_UNDEFINED\n"
            "                    && candidateTask.getWindowingMode() != windowingMode) {\n"
            "                candidateTask.mTransitionController.collect(candidateTask);",
            "            if (windowingMode != WINDOWING_MODE_UNDEFINED\n"
            "                    && candidateTask.getWindowingMode() != windowingMode\n"
            "                    && !PopUpWindowController.getInstance().getOrCreateRootTask(\n"
            "                            candidateTask, mDisplayContent, windowingMode)) {\n"
            "                candidateTask.mTransitionController.collect(candidateTask);",
            "tda-getorcreate",
        )
    if "PopUpWindowController.getInstance().setUpRootTask" not in text:
        text = replace_once(
            text,
            "                .setLaunchFlags(launchFlags)\n",
            "                .setLaunchFlags(launchFlags)\n",
            "tda-builder-same",
        )
        # After builder.build() return
        if ".setLaunchFlags(launchFlags)" in text and "setUpRootTask" not in text:
            # Voltage: return new Task.Builder(...).build();
            old = "                .setLaunchFlags(launchFlags)\n"
            # find following lines
            idx = text.find(old)
            if idx != -1:
                chunk = text[idx:idx + 400]
                if "return origTask" not in chunk and "setUpRootTask" not in chunk:
                    # Look for ".build();\n" after this
                    build_idx = text.find(".build();", idx)
                    if build_idx != -1:
                        line_end = text.find("\n", build_idx)
                        # insert after build assignment
                        # Voltage: `return new Task.Builder(mAtmService)` ... `.build();`
                        pass
            old_ret = None
            # Avium assigns origTask then setUpRootTask. Voltage returns builder.build() directly.
            marker_build = "                .setLaunchFlags(launchFlags)\n"
            # Read more context from file around builder
    # Handle Voltage `return new Task.Builder` pattern
    if "setUpRootTask" not in text:
        old_builder = (
            "        return new Task.Builder(mAtmService)\n"
            "                .setWindowingMode(windowingMode)\n"
            "                .setActivityType(activityType)\n"
            "                .setOnTop(onTop)\n"
            "                .setParent(this)\n"
            "                .setSourceTask(sourceTask)\n"
            "                .setActivityOptions(options)\n"
            "                .setLaunchFlags(launchFlags)\n"
        )
        if old_builder in text:
            text = text.replace(
                old_builder,
                "        final Task origTask = new Task.Builder(mAtmService)\n"
                "                .setWindowingMode(windowingMode)\n"
                "                .setActivityType(activityType)\n"
                "                .setOnTop(onTop)\n"
                "                .setParent(this)\n"
                "                .setSourceTask(sourceTask)\n"
                "                .setActivityOptions(options)\n"
                "                .setLaunchFlags(launchFlags)\n",
                1,
            )
            # After .build(); add setUpRootTask. Voltage may have more builder calls.
            if ".build();" in text and "setUpRootTask" not in text:
                # replace first .build(); after origTask assignment
                idx = text.find("final Task origTask = new Task.Builder")
                if idx != -1:
                    bidx = text.find(".build();", idx)
                    if bidx != -1:
                        text = (
                            text[: bidx + len(".build();")]
                            + "\n"
                            f"        // {MARKER}\n"
                            "        PopUpWindowController.getInstance().setUpRootTask(\n"
                            "                origTask, mDisplayContent, windowingMode);\n"
                            "        return origTask;"
                            + text[bidx + len(".build();") :]
                        )
                        # If original was `return new Task.Builder...build();` we may now have
                        # `return origTask;` plus leftover. The leftover after build was empty
                        # or more chained calls. Check for double return.
    write(path, text)


def patch_shell_dagger(source: Path) -> None:
    mod = source / "frameworks/base/libs/WindowManager/Shell/src/com/android/wm/shell/dagger/WMShellModule.java"
    text = read(mod)
    if "PopUpViewTransitionHandler" not in text:
        if "import com.android.wm.shell.bubbles.BubbleController;" in text:
            text = text.replace(
                "import com.android.wm.shell.bubbles.BubbleController;\n",
                "import com.android.wm.shell.bubbles.BubbleController;\n"
                "import com.android.wm.shell.popupview.PopUpViewTransitionHandler;\n",
                1,
            )
        else:
            text = replace_once(
                text,
                "package com.android.wm.shell.dagger;\n",
                "package com.android.wm.shell.dagger;\n\n"
                "import com.android.wm.shell.popupview.PopUpViewTransitionHandler;\n",
                "shell-import",
            )
        text = replace_once(
            text,
            "    //\n    // Splitscreen\n    //",
            "    //\n    // Pop-Up View\n    //\n\n"
            "    @WMSingleton\n"
            "    @Provides\n"
            "    @DynamicOverride\n"
            "    static PopUpViewTransitionHandler providePopUpViewTransitionHandler(Context context,\n"
            "            ShellInit shellInit,\n"
            "            Transitions transitions) {\n"
            "        return new PopUpViewTransitionHandler(context, shellInit, transitions);\n"
            "    }\n\n"
            "    //\n    // Splitscreen\n    //",
            "shell-provide",
        )
        write(mod, text)

    base = source / "frameworks/base/libs/WindowManager/Shell/src/com/android/wm/shell/dagger/WMShellBaseModule.java"
    text = read(base)
    if "PopUpViewTransitionHandler" not in text:
        text = replace_once(
            text,
            "package com.android.wm.shell.dagger;\n",
            "package com.android.wm.shell.dagger;\n\n"
            "import com.android.wm.shell.popupview.PopUpViewTransitionHandler;\n",
            "base-import",
        )
        text = replace_once(
            text,
            "    @BindsOptionalOf\n    abstract BubbleController optionalBubblesController();\n",
            "    @BindsOptionalOf\n    abstract BubbleController optionalBubblesController();\n\n"
            "    @BindsOptionalOf\n    @DynamicOverride\n"
            "    abstract PopUpViewTransitionHandler optionalPopUpViewTransitionHandler();\n\n"
            "    @WMSingleton\n    @Provides\n"
            "    static Optional<PopUpViewTransitionHandler> providesPopUpViewTransitionHandler(\n"
            "            @DynamicOverride Optional<PopUpViewTransitionHandler> popUpViewTransitionHandler) {\n"
            "        return popUpViewTransitionHandler;\n"
            "    }\n",
            "base-opt",
        )
        text = replace_once(
            text,
            "            Optional<AppZoomOutController> appZoomOutControllerOptional,\n"
            "            Optional<AppHandles> appHandlesOptional,\n",
            "            Optional<AppZoomOutController> appZoomOutControllerOptional,\n"
            "            Optional<PopUpViewTransitionHandler> popUpViewTransitionHandlerOptional,\n"
            "            Optional<AppHandles> appHandlesOptional,\n",
            "base-trigger",
        )
        write(base, text)


def patch_resources(source: Path) -> None:
    symbols = source / "frameworks/base/core/res/res/values/symbols.xml"
    text = read(symbols)
    if "mini_window_bar_width" not in text:
        text = replace_once(
            text,
            "  <!-- Disable the Video Capability over IWLAN when Wi-Fi Calling is turned off  -->\n"
            "  <java-symbol type=\"bool\" name=\"config_disable_video_capability_when_wfc_off\" />\n"
            "  </resources>\n",
            "  <!-- Disable the Video Capability over IWLAN when Wi-Fi Calling is turned off  -->\n"
            "  <java-symbol type=\"bool\" name=\"config_disable_video_capability_when_wfc_off\" />\n"
            f"  <!-- {MARKER} -->\n"
            "  <java-symbol type=\"dimen\" name=\"mini_window_bar_width\" />\n"
            "  <java-symbol type=\"dimen\" name=\"mini_window_bar_height\" />\n"
            "  <java-symbol type=\"dimen\" name=\"mini_window_bar_radius\" />\n"
            "  <java-symbol type=\"dimen\" name=\"mini_window_bar_margin\" />\n"
            "  <java-symbol type=\"dimen\" name=\"mini_window_corner_radius\" />\n"
            "  <java-symbol type=\"dimen\" name=\"pinned_window_corner_radius\" />\n"
            "  <java-symbol type=\"dimen\" name=\"pinned_window_dismiss_gradient_bg_height\" />\n"
            "  <java-symbol type=\"drawable\" name=\"pinned_window_mute\" />\n"
            "  <java-symbol type=\"drawable\" name=\"pinned_window_unmute\" />\n"
            "  <java-symbol type=\"drawable\" name=\"pinned_window_close_button\" />\n"
            "  <java-symbol type=\"drawable\" name=\"pinned_window_dismiss_button_bg\" />\n"
            "  <java-symbol type=\"layout\" name=\"pinned_window_overlay\" />\n"
            "  <java-symbol type=\"layout\" name=\"pinned_window_dismiss\" />\n"
            "  <java-symbol type=\"id\" name=\"pinned_window_menu_mute_button\" />\n"
            "  <java-symbol type=\"id\" name=\"pinned_window_menu_scale_button\" />\n"
            "  <java-symbol type=\"id\" name=\"pinned_window_menu_container\" />\n"
            "  <java-symbol type=\"id\" name=\"pinned_window_dismiss_button\" />\n"
            "  <java-symbol type=\"id\" name=\"pinned_window_dismiss_root\" />\n"
            "  <java-symbol type=\"string\" name=\"pinned_window_dismiss_text\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultKeepMuteInMini\" />\n"
            "  <java-symbol type=\"integer\" name=\"config_popUpView_defaultSingleTapAction\" />\n"
            "  <java-symbol type=\"integer\" name=\"config_popUpView_defaultDoubleTapAction\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultNotificationPortJump\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultNotificationLandJump\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultSettingsJump\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultShareJump\" />\n"
            "  <java-symbol type=\"array\" name=\"config_popUpView_forceUpdateDpiPackages\" />\n"
            "  </resources>\n",
            "res-symbols",
        )
        write(symbols, text)
    dimens = source / "frameworks/base/core/res/res/values/dimens.xml"
    dtext = read(dimens)
    if "mini_window_bar_width" not in dtext:
        dtext = dtext.replace(
            "</resources>",
            f"    <!-- {MARKER} -->\n"
            "    <dimen name=\"mini_window_bar_width\">114dp</dimen>\n"
            "    <dimen name=\"mini_window_bar_height\">4.8dp</dimen>\n"
            "    <dimen name=\"mini_window_bar_radius\">2.4dp</dimen>\n"
            "    <dimen name=\"mini_window_bar_margin\">16dp</dimen>\n"
            "    <dimen name=\"mini_window_corner_radius\">28dp</dimen>\n"
            "    <dimen name=\"pinned_window_corner_radius\">28dp</dimen>\n"
            "    <dimen name=\"pinned_window_dismiss_gradient_bg_height\">80dp</dimen>\n"
            "    <dimen name=\"pinned_window_menu_corner_radius_large\">8dp</dimen>\n"
            "    <dimen name=\"pinned_window_menu_corner_radius_small\">8dp</dimen>\n"
            "</resources>\n",
            1,
        )
        write(dimens, dtext)
    if "pinned_window_menu_corner_radius_large" not in dtext:
        dtext = read(dimens)
        if "pinned_window_menu_corner_radius_large" not in dtext:
            dtext = dtext.replace(
                "    <dimen name=\"pinned_window_dismiss_gradient_bg_height\">80dp</dimen>\n",
                "    <dimen name=\"pinned_window_dismiss_gradient_bg_height\">80dp</dimen>\n"
                "    <dimen name=\"pinned_window_menu_corner_radius_large\">8dp</dimen>\n"
                "    <dimen name=\"pinned_window_menu_corner_radius_small\">8dp</dimen>\n",
                1,
            )
            write(dimens, dtext)
    colors = source / "frameworks/base/core/res/res/values/colors.xml"
    ctext = read(colors)
    if "pinned_window_button_background_color" not in ctext:
        ctext = ctext.replace(
            "</resources>",
            f"    <!-- {MARKER} -->\n"
            "    <color name=\"pinned_window_button_background_color\">#F2F0F2F2</color>\n"
            "    <color name=\"pinned_window_button_color\">#CC06080A</color>\n"
            "    <color name=\"pinned_window_dim_color\">#3306080A</color>\n"
            "</resources>\n",
            1,
        )
        write(colors, ctext)
    strings = source / "frameworks/base/core/res/res/values/strings.xml"
    stext = read(strings)
    if "pinned_window_dismiss_text" not in stext:
        stext = stext.replace(
            "</resources>",
            f"    <!-- {MARKER} -->\n"
            "    <string name=\"pinned_window_dismiss_text\">Release to close</string>\n"
            "</resources>\n",
            1,
        )
        write(strings, stext)
    zh = source / "frameworks/base/core/res/res/values-zh-rCN/strings.xml"
    if zh.is_file():
        ztext = read(zh)
        if "pinned_window_dismiss_text" not in ztext:
            ztext = ztext.replace(
                "</resources>",
                "    <string name=\"pinned_window_dismiss_text\">松手关闭</string>\n"
                "</resources>\n",
                1,
            )
            write(zh, ztext)

    cfg = source / "frameworks/base/core/res/res/values/config.xml"
    ctext = read(cfg)
    if "config_popUpView_defaultSingleTapAction" not in ctext:
        ctext = ctext.replace(
            "</resources>",
            f"    <!-- {MARKER} -->\n"
            "    <bool name=\"config_popUpView_defaultNotificationPortJump\">false</bool>\n"
            "    <bool name=\"config_popUpView_defaultNotificationLandJump\">false</bool>\n"
            "    <string-array name=\"config_popUpView_forceUpdateDpiPackages\" translatable=\"false\">\n"
            "    </string-array>\n"
            "    <bool name=\"config_popUpView_defaultKeepMuteInMini\">true</bool>\n"
            "    <integer name=\"config_popUpView_defaultSingleTapAction\">1</integer>\n"
            "    <integer name=\"config_popUpView_defaultDoubleTapAction\">2</integer>\n"
            "    <bool name=\"config_popUpView_defaultSettingsJump\">true</bool>\n"
            "    <bool name=\"config_popUpView_defaultShareJump\">true</bool>\n"
            "</resources>\n",
            1,
        )
        write(cfg, ctext)
    symbols = source / "frameworks/base/core/res/res/values/symbols.xml"
    stext = read(symbols)
    if "config_popUpView_defaultSingleTapAction" not in stext:
        stext = stext.replace(
            "  <java-symbol type=\"string\" name=\"pinned_window_dismiss_text\" />\n",
            "  <java-symbol type=\"string\" name=\"pinned_window_dismiss_text\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultKeepMuteInMini\" />\n"
            "  <java-symbol type=\"integer\" name=\"config_popUpView_defaultSingleTapAction\" />\n"
            "  <java-symbol type=\"integer\" name=\"config_popUpView_defaultDoubleTapAction\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultNotificationPortJump\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultNotificationLandJump\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultSettingsJump\" />\n"
            "  <java-symbol type=\"bool\" name=\"config_popUpView_defaultShareJump\" />\n"
            "  <java-symbol type=\"array\" name=\"config_popUpView_forceUpdateDpiPackages\" />\n",
            1,
        )
        write(symbols, stext)


def patch_runtime_hooks(source: Path) -> None:
    wm = source / "frameworks"
    # DisplayContent: create a dedicated root task for 101/102 + focus tracking
    dc = wm / "base/services/core/java/com/android/server/wm/DisplayContent.java"
    text = read(dc)
    if "WindowConfiguration.isPopUpWindowMode(windowingMode)" not in text:
        text = replace_once(
            text,
            "                || windowingMode == WINDOWING_MODE_MULTI_WINDOW);\n",
            "                || windowingMode == WINDOWING_MODE_MULTI_WINDOW\n"
            "                || WindowConfiguration.isPopUpWindowMode(windowingMode));\n",
            "dc-always",
        )
    if "PopUpWindowController.getInstance().onAppFocusChanged" not in text:
        text = replace_once(
            text,
            "        final Task oldTask = mFocusedApp != null ? mFocusedApp.getTask() : null;\n"
            "        final Task newTask = newFocus != null ? newFocus.getTask() : null;\n"
            "        mFocusedApp = newFocus;\n",
            "        final Task oldTask = mFocusedApp != null ? mFocusedApp.getTask() : null;\n"
            "        final Task newTask = newFocus != null ? newFocus.getTask() : null;\n"
            f"        // {MARKER}\n"
            "        TopActivityRecorder.getInstance().onAppFocusChanged(newFocus, newTask);\n"
            "        if (PopUpWindowController.getInstance().shouldSkipAppFocusChanged(newTask)) {\n"
            "            return false;\n"
            "        }\n"
            "        mFocusedApp = newFocus;\n",
            "dc-focus-pre",
        )
        text = replace_once(
            text,
            "            if (newTask != null) newTask.onAppFocusChanged(true);\n"
            "        }\n\n"
            "        getInputMonitor().setFocusedAppLw(newFocus);\n",
            "            if (newTask != null) newTask.onAppFocusChanged(true);\n"
            "        }\n"
            f"        // {MARKER}\n"
            "        PopUpWindowController.getInstance().onAppFocusChanged(mFocusedApp, newTask);\n\n"
            "        getInputMonitor().setFocusedAppLw(newFocus);\n",
            "dc-focus-post",
        )
    write(dc, text)

    tda = wm / "base/services/core/java/com/android/server/wm/TaskDisplayArea.java"
    text = read(tda)
    if "getNonPopUpViewTopRootTask" not in text:
        text = replace_once(
            text,
            "    Task getTopRootTask() {\n        return getRootTask(alwaysTruePredicate());\n    }\n",
            "    Task getTopRootTask() {\n        return getRootTask(alwaysTruePredicate());\n    }\n\n"
            f"    // {MARKER}\n"
            "    Task getNonPopUpViewTopRootTask() {\n"
            "        return getRootTask(rootTask -> !rootTask.getWindowConfiguration().isPopUpWindowMode());\n"
            "    }\n",
            "tda-nonpopup",
        )
    write(tda, text)

    ws = wm / "base/services/core/java/com/android/server/wm/WindowState.java"
    text = read(ws)
    if "PopUpWindowController.getInstance().onWindowAdd" not in text:
        text = replace_once(
            text,
            "        getDisplayContent().reapplyMagnificationSpec();\n"
            "    }\n",
            "        getDisplayContent().reapplyMagnificationSpec();\n"
            f"        // {MARKER}\n"
            "        PopUpWindowController.getInstance().onWindowAdd(newParent, this);\n"
            "    }\n",
            "ws-add",
        )
    if "PopUpWindowController.getInstance().onWindowRemove" not in text:
        text = replace_once(
            text,
            "        super.removeImmediately();\n\n"
            "        final DisplayContent dc = getDisplayContent();\n"
            "        if (isImeLayeringTarget()) {",
            "        super.removeImmediately();\n\n"
            "        final DisplayContent dc = getDisplayContent();\n"
            f"        // {MARKER}\n"
            "        PopUpWindowController.getInstance().onWindowRemove(this);\n"
            "        if (isImeLayeringTarget()) {",
            "ws-remove",
        )
    write(ws, text)

    wt = wm / "base/services/core/java/com/android/server/wm/WindowToken.java"
    text = read(wt)
    if "onWindowTokenAssignLayer" not in text:
        text = replace_once(
            text,
            "    void assignLayer(SurfaceControl.Transaction t, int layer) {\n"
            "        if (mRoundedCornerOverlay) {",
            "    void assignLayer(SurfaceControl.Transaction t, int layer) {\n"
            f"        // {MARKER}\n"
            "        if (PopUpWindowController.getInstance().onWindowTokenAssignLayer(this, t, layer)) {\n"
            "            return;\n"
            "        }\n"
            "        if (mRoundedCornerOverlay) {",
            "wt-layer",
        )
    write(wt, text)

    ins = wm / "base/services/core/java/com/android/server/wm/InsetsPolicy.java"
    text = read(ins)
    if "PopUpWindowController.getInstance().adjustInsetsForWindow" not in text:
        text = replace_once(
            text,
            "        return adjustInsetsForRoundedCorners(target.mToken, state, state == originalState);\n"
            "    }\n",
            "        state = adjustInsetsForRoundedCorners(target.mToken, state, state == originalState);\n"
            f"        // {MARKER}\n"
            "        state = PopUpWindowController.getInstance().adjustInsetsForWindow(target, state);\n"
            "        return state;\n"
            "    }\n",
            "insets",
        )
    write(ins, text)

    tc = wm / "base/services/core/java/com/android/server/wm/TransitionController.java"
    text = read(tc)
    if "notifyFinishTransition" not in text:
        text = replace_once(
            text,
            "        ProtoLog.v(WmProtoLogGroups.WM_DEBUG_WINDOW_TRANSITIONS, \"Finish Transition: %s\", record);\n"
            "        mPlayingTransitions.remove(record);\n",
            "        ProtoLog.v(WmProtoLogGroups.WM_DEBUG_WINDOW_TRANSITIONS, \"Finish Transition: %s\", record);\n"
            f"        // {MARKER}\n"
            "        PopUpWindowController.getInstance().notifyFinishTransition();\n"
            "        mPlayingTransitions.remove(record);\n",
            "tc-finish",
        )
    write(tc, text)

    tr = wm / "base/services/core/java/com/android/server/wm/Transition.java"
    text = read(tr)
    if "mPopUpViewInfo =" not in text and "getPopUpViewInfo()" not in text:
        text = replace_once(
            text,
            "            if (info.mSnapshot != null) {\n"
            "                change.setSnapshot(info.mSnapshot, info.mSnapshotLuma);\n"
            "            }\n\n"
            "            out.addChange(change);\n"
            "        }\n"
            "        return out;\n",
            "            if (info.mSnapshot != null) {\n"
            "                change.setSnapshot(info.mSnapshot, info.mSnapshotLuma);\n"
            "            }\n\n"
            f"            // {MARKER}\n"
            "            info.mPopUpViewInfo = target.mWindowContainerExt.getPopUpViewInfo();\n"
            "            if (info.mPopUpViewInfo != null) {\n"
            "                change.setPopUpViewInfo(\n"
            "                        info.mPopUpViewInfo.mStartPos,\n"
            "                        info.mPopUpViewInfo.mEndPos,\n"
            "                        info.mPopUpViewInfo.mStartScale,\n"
            "                        info.mPopUpViewInfo.mEndScale,\n"
            "                        info.mPopUpViewInfo.mStartCornerRadius,\n"
            "                        info.mPopUpViewInfo.mEndCornerRadius,\n"
            "                        info.mPopUpViewInfo.mAppBounds,\n"
            "                        info.mPopUpViewInfo.mWindowCrop,\n"
            "                        info.mPopUpViewInfo.mStartDragBounds);\n"
            "            }\n"
            "            if ((info.mFlags & ChangeInfo.FLAG_CHANGE_SHOULD_SKIP_TRANSITIONS) != 0) {\n"
            "                // skip addChange\n"
            "            } else {\n"
            "                out.addChange(change);\n"
            "            }\n"
            "        }\n"
            "        PopUpWindowController.getInstance().calculateTransitionInfo(sortedTargets, out);\n"
            "        return out;\n",
            "tr-calc",
        )
    if "PopUpWindowController.getInstance().getChangeFlags" not in text:
        text = replace_once(
            text,
            "            if ((mFlags & FLAG_CHANGE_CONFIG_AT_END) != 0) {\n"
            "                flags |= FLAG_CONFIG_AT_END;\n"
            "            }\n"
            "            return flags;\n",
            "            if ((mFlags & FLAG_CHANGE_CONFIG_AT_END) != 0) {\n"
            "                flags |= FLAG_CONFIG_AT_END;\n"
            "            }\n"
            f"            // {MARKER}\n"
            "            return PopUpWindowController.getInstance().getChangeFlags(this, flags);\n",
            "tr-flags",
        )
    if "isLaunchPopUpViewFromRecents" not in text:
        text = replace_once(
            text,
            "            if (nowVisible == mVisible) {\n"
            "                return TRANSIT_CHANGE;\n"
            "            }\n",
            "            if (nowVisible == mVisible\n"
            "                    || PopUpWindowController.getInstance().isLaunchPopUpViewFromRecents()) {\n"
            "                return TRANSIT_CHANGE;\n"
            "            }\n",
            "tr-mode",
        )
    if "PopUpViewInfo mPopUpViewInfo" not in text:
        text = replace_once(
            text,
            "        static final class PopUpViewInfo {",
            "        PopUpViewInfo mPopUpViewInfo;\n"
            "        boolean mIsKeyguardGoingAway;\n"
            "        boolean mIsMoveTaskToBack;\n\n"
            "        static final class PopUpViewInfo {",
            "tr-field",
        )
    elif "boolean mIsKeyguardGoingAway" not in text:
        text = replace_once(
            text,
            "        PopUpViewInfo mPopUpViewInfo;\n",
            "        PopUpViewInfo mPopUpViewInfo;\n"
            "        boolean mIsKeyguardGoingAway;\n"
            "        boolean mIsMoveTaskToBack;\n",
            "tr-kg",
        )
    if "info.mIsKeyguardGoingAway = true" not in text:
        text = replace_once(
            text,
            "            change.setStartAbsBounds(info.mAbsoluteBounds);\n"
            "            change.setFlags(info.getChangeFlags(target));\n",
            "            change.setStartAbsBounds(info.mAbsoluteBounds);\n"
            f"            // {MARKER}\n"
            "            if ((flags & android.view.WindowManager.TRANSIT_FLAG_KEYGUARD_GOING_AWAY) != 0) {\n"
            "                info.mIsKeyguardGoingAway = true;\n"
            "            }\n"
            "            change.setFlags(info.getChangeFlags(target));\n",
            "tr-kg-set",
        )
    write(tr, text)

    sao = wm / "base/services/core/java/com/android/server/wm/SafeActivityOptions.java"
    text = read(sao)
    if "boolean isPopUpWindowMode()" not in text:
        if "import android.app.WindowConfiguration;" not in text:
            text = text.replace(
                "import android.app.ActivityOptions;\n",
                "import android.app.ActivityOptions;\n"
                "import android.app.WindowConfiguration;\n",
                1,
            )
        if "TYPE_NOTIFICATION" not in text:
            text = text.replace(
                "import android.app.ActivityTaskManager.INVALID_TASK_ID;\n"
                if "import android.app.ActivityTaskManager.INVALID_TASK_ID;\n" in text
                else "import android.app.ActivityOptions;\n",
                (
                    "import static android.app.ActivityOptions.SourceInfo.TYPE_NOTIFICATION;\n"
                    "import android.app.ActivityTaskManager.INVALID_TASK_ID;\n"
                    if "import android.app.ActivityTaskManager.INVALID_TASK_ID;\n" in text
                    else "import static android.app.ActivityOptions.SourceInfo.TYPE_NOTIFICATION;\n"
                    "import android.app.ActivityOptions;\n"
                ),
                1,
            )
        # simpler: add static import after package imports if missing
        if "SourceInfo.TYPE_NOTIFICATION" not in text:
            text = text.replace(
                "import static android.app.ActivityTaskManager.INVALID_TASK_ID;\n",
                "import static android.app.ActivityOptions.SourceInfo.TYPE_NOTIFICATION;\n"
                "import static android.app.ActivityTaskManager.INVALID_TASK_ID;\n",
                1,
            )
        text = replace_once(
            text,
            "    ActivityOptions getOriginalOptions() {\n"
            "        return mOriginalOptions;\n"
            "    }\n",
            "    ActivityOptions getOriginalOptions() {\n"
            "        return mOriginalOptions;\n"
            "    }\n\n"
            f"    // {MARKER}\n"
            "    void setLaunchWindowingMode(int mode) {\n"
            "        if (mOriginalOptions != null) {\n"
            "            mOriginalOptions.setLaunchWindowingMode(mode);\n"
            "        }\n"
            "    }\n\n"
            "    boolean isMiniWindowingMode() {\n"
            "        return mOriginalOptions != null\n"
            "                && WindowConfiguration.isMiniExtWindowMode(\n"
            "                        mOriginalOptions.getLaunchWindowingMode());\n"
            "    }\n\n"
            "    boolean isPopUpWindowMode() {\n"
            "        return mOriginalOptions != null\n"
            "                && WindowConfiguration.isPopUpWindowMode(\n"
            "                        mOriginalOptions.getLaunchWindowingMode());\n"
            "    }\n\n"
            "    boolean isFromNotification() {\n"
            "        return mOriginalOptions != null && mOriginalOptions.getSourceInfo() != null\n"
            "                && mOriginalOptions.getSourceInfo().type == TYPE_NOTIFICATION;\n"
            "    }\n",
            "sao",
        )
    write(sao, text)

    ats = wm / "base/services/core/java/com/android/server/wm/ActivityTaskSupervisor.java"
    text = read(ats)
    if "import android.app.WindowConfiguration;" not in text:
        text = text.replace(
            "import android.app.ActivityOptions;\n",
            "import android.app.ActivityOptions;\nimport android.app.WindowConfiguration;\n",
            1,
        )
    if "WindowConfiguration.isPopUpWindowMode(windowingMode)" not in text and "isPopUpWindowMode(options.getLaunchWindowingMode())" not in text:
        text = replace_once(
            text,
            "        if (options == null || options.getLaunchBounds() == null) {\n"
            "            return false;\n"
            "        }\n",
            "        if (options == null) {\n"
            "            return false;\n"
            "        }\n"
            f"        // {MARKER}\n"
            "        if (WindowConfiguration.isPopUpWindowMode(options.getLaunchWindowingMode())) {\n"
            "            return true;\n"
            "        }\n"
            "        if (options.getLaunchBounds() == null) {\n"
            "            return false;\n"
            "        }\n",
            "ats-bounds",
        )
    if "PopUpWindowController.getInstance().startActivityFromRecents" not in text:
        text = replace_once(
            text,
            "                if (moveHomeTaskForward) {\n"
            "                    // We always want to return to the home activity instead of the recents\n"
            "                    // activity from whatever is started from the recents activity, so move\n"
            "                    // the home root task forward.\n",
            f"                // {MARKER}\n"
            "                if (PopUpWindowController.getInstance().startActivityFromRecents(task, activityOptions)) {\n"
            "                    moveHomeTaskForward = false;\n"
            "                }\n"
            "                if (moveHomeTaskForward) {\n"
            "                    // We always want to return to the home activity instead of the recents\n"
            "                    // activity from whatever is started from the recents activity, so move\n"
            "                    // the home root task forward.\n",
            "ats-recents",
        )
    write(ats, text)

    wmp = wm / "base/services/core/java/com/android/server/policy/WindowManagerPolicy.java"
    text = read(wmp)
    if "TYPE_MINI_WINDOW_DIMMER" not in text:
        text = replace_once(
            text,
            "import static android.view.WindowManager.LayoutParams.TYPE_PHONE;\n",
            "import static android.view.WindowManager.LayoutParams.TYPE_MINI_WINDOW_DIMMER;\n"
            "import static android.view.WindowManager.LayoutParams.TYPE_PHONE;\n"
            "import static android.view.WindowManager.LayoutParams.TYPE_PINNED_WINDOW_DISMISS_HINT;\n",
            "wmp-import",
        )
        text = replace_once(
            text,
            "            case TYPE_PHONE:\n"
            "                return  3;\n",
            "            case TYPE_PHONE:\n"
            "            case TYPE_MINI_WINDOW_DIMMER:\n"
            "            case TYPE_PINNED_WINDOW_DISMISS_HINT:\n"
            "                return  3;\n",
            "wmp-layer",
        )
    write(wmp, text)

    wl = wm / "base/core/java/android/view/WindowLayout.java"
    text = read(wl)
    if "WindowLayoutExt.computeCutoutMode" not in text:
        text = replace_once(
            text,
            "        final int cutoutMode = attrs.layoutInDisplayCutoutMode;\n",
            "        final int cutoutMode = WindowLayoutExt.computeCutoutMode(windowingMode, attrs.layoutInDisplayCutoutMode);\n",
            "wl-cutout",
        )
        text = replace_once(
            text,
            "            outDisplayFrame.bottom = MAX_Y;\n"
            "        }\n\n"
            "        final boolean hasCompatScale = compatScale != 1f;\n",
            "            outDisplayFrame.bottom = MAX_Y;\n"
            "        }\n\n"
            f"        // {MARKER}\n"
            "        WindowLayoutExt.computeFrame(windowingMode, attrs,\n"
            "                outDisplayFrame, outParentFrame, windowBounds);\n\n"
            "        final boolean hasCompatScale = compatScale != 1f;\n",
            "wl-frame",
        )
    write(wl, text)

    cfg = wm / "base/core/java/android/content/res/Configuration.java"
    text = read(cfg)
    if "ConfigurationExt.diffWindowConfiguration" not in text:
        text = replace_once(
            text,
            "                && windowConfiguration.diff(delta.windowConfiguration, compareUndefined) != 0) {\n"
            "            changed |= ActivityInfo.CONFIG_WINDOW_CONFIGURATION;\n"
            "        }\n",
            "                && windowConfiguration.diff(delta.windowConfiguration, compareUndefined) != 0) {\n"
            "            changed |= ActivityInfo.CONFIG_WINDOW_CONFIGURATION;\n"
            "        }\n"
            f"        // {MARKER}\n"
            "        if (ConfigurationExt.diffWindowConfiguration(delta, windowConfiguration, publicOnly)) {\n"
            "            changed |= ActivityInfo.CONFIG_WINDOW_CONFIGURATION;\n"
            "        }\n",
            "cfg-ext",
        )
    write(cfg, text)

    wsp = wm / "base/services/core/java/com/android/server/wm/WindowSurfacePlacer.java"
    text = read(wsp)
    if "setTryExitWindowingMode" not in text:
        text = replace_once(
            text,
            "            performSurfacePlacement();\n"
            "            mDeferredRequests = 0;\n"
            "        } else if (DEBUG) {",
            "            performSurfacePlacement();\n"
            "            mDeferredRequests = 0;\n"
            f"            // {MARKER}\n"
            "            PopUpWindowController.getInstance().setTryExitWindowingMode(false);\n"
            "        } else if (DEBUG) {",
            "wsp",
        )
    write(wsp, text)

    ar = wm / "base/services/core/java/com/android/server/wm/ActivityRecord.java"
    text = read(ar)
    if "boolean isPopUpView()" not in text:
        text = replace_once(
            text,
            "    boolean isFocusable() {\n"
            "        return super.isFocusable() && (canReceiveKeys() || isAlwaysFocusable());\n"
            "    }\n",
            "    boolean isFocusable() {\n"
            "        return super.isFocusable() && (canReceiveKeys() || isAlwaysFocusable());\n"
            "    }\n\n"
            f"    // {MARKER}\n"
            "    boolean isPopUpView() {\n"
            "        return getWindowConfiguration().isPopUpWindowMode()\n"
            "                || (getRootTask() != null\n"
            "                        && getRootTask().getWindowConfiguration().isPopUpWindowMode());\n"
            "    }\n",
            "ar-popup",
        )
    if "getWindowConfiguration().isPopUpWindowMode()" not in text or "canForceResizeNonResizable" in text:
        if "if (getWindowConfiguration().isPopUpWindowMode()) {\n            return false;\n        }\n        if (windowingMode == WINDOWING_MODE_PINNED" not in text:
            text = replace_once(
                text,
                "    boolean canForceResizeNonResizable(int windowingMode) {\n"
                "        if (windowingMode == WINDOWING_MODE_PINNED && info.supportsPictureInPicture()) {\n",
                "    boolean canForceResizeNonResizable(int windowingMode) {\n"
                f"        // {MARKER}\n"
                "        if (getWindowConfiguration().isPopUpWindowMode()) {\n"
                "            return false;\n"
                "        }\n"
                "        if (windowingMode == WINDOWING_MODE_PINNED && info.supportsPictureInPicture()) {\n",
                "ar-force-resize",
            )
    write(ar, text)

    atm = wm / "base/services/core/java/com/android/server/wm/ActivityTaskManagerService.java"
    text = read(atm)
    if "PopUpWindowController.getInstance().startLockTaskMode" not in text:
        text = replace_once(
            text,
            "        if (task == null || task.mLockTaskAuth == LOCK_TASK_AUTH_DONT_LOCK) {\n"
            "            return;\n"
            "        }\n\n"
            "        final Task rootTask = mRootWindowContainer.getTopDisplayFocusedRootTask();",
            "        if (task == null || task.mLockTaskAuth == LOCK_TASK_AUTH_DONT_LOCK) {\n"
            "            return;\n"
            "        }\n\n"
            f"        // {MARKER}\n"
            "        PopUpWindowController.getInstance().startLockTaskMode(task);\n\n"
            "        final Task rootTask = mRootWindowContainer.getTopDisplayFocusedRootTask();",
            "atm-lock",
        )
    write(atm, text)

    dp = wm / "base/services/core/java/com/android/server/wm/DisplayPolicy.java"
    text = read(dp)
    if "int getLeftGestureInset()" not in text:
        text = replace_once(
            text,
            "    boolean hasSideGestures() {\n"
            "        return mHasNavigationBar && (mLeftGestureInset > 0 || mRightGestureInset > 0);\n"
            "    }\n",
            "    boolean hasSideGestures() {\n"
            "        return mHasNavigationBar && (mLeftGestureInset > 0 || mRightGestureInset > 0);\n"
            "    }\n\n"
            f"    // {MARKER}\n"
            "    int getLeftGestureInset() {\n"
            "        return mLeftGestureInset;\n"
            "    }\n\n"
            "    int getRightGestureInset() {\n"
            "        return mRightGestureInset;\n"
            "    }\n",
            "dp-inset",
        )
    write(dp, text)

    ext = wm / "base/services/core/java/com/android/server/wm/WindowManagerServiceExt.java"
    text = read(ext)
    if "PopUpWindowController.getInstance().onUserSwitched" not in text:
        text = replace_once(
            text,
            "    void onUserSwitched() {\n"
            "        loadSettings();\n"
            "    }\n",
            "    void onUserSwitched() {\n"
            "        loadSettings();\n"
            f"        // {MARKER}\n"
            "        PopUpWindowController.getInstance().onUserSwitched();\n"
            "    }\n",
            "ext-user",
        )
    write(ext, text)


def patch_visibility_helper(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/WindowContainerVisibilityHelperImpl.java"
    text = read(path)
    if "import android.app.WindowConfiguration;" not in text:
        text = text.replace(
            "import android.annotation.Nullable;\n",
            "import android.annotation.Nullable;\n"
            "import android.app.WindowConfiguration;\n",
            1,
        )
    if "WindowConfiguration.isPopUpWindowMode(other.getWindowingMode())" not in text:
        text = replace_once(
            text,
            "            affectsSiblingVisibility &= other.hasFillingContent();\n"
            "            if (affectsSiblingVisibility) {\n",
            "            affectsSiblingVisibility &= other.hasFillingContent();\n"
            f"            // {MARKER}\n"
            "            if (WindowConfiguration.isPopUpWindowMode(other.getWindowingMode())) {\n"
            "                affectsSiblingVisibility =\n"
            "                        current.getWindowingMode() == other.getWindowingMode();\n"
            "            }\n"
            "            if (affectsSiblingVisibility) {\n",
            "vis-sibling",
        )
    if "WindowConfiguration.isPopUpWindowMode(child.getWindowingMode())" not in text:
        text = replace_once(
            text,
            "                if (child.fillsParent() && isOpaqueInner(child)) {\n"
            "                    return true;\n"
            "                }\n",
            f"                // {MARKER}\n"
            "                if (WindowConfiguration.isPopUpWindowMode(child.getWindowingMode())) {\n"
            "                    continue;\n"
            "                }\n"
            "                if (child.fillsParent() && isOpaqueInner(child)) {\n"
            "                    return true;\n"
            "                }\n",
            "vis-opaque",
        )
    write(path, text)


def patch_boot_jar_allowlist(source: Path) -> None:
    path = source / "build/soong/scripts/check_boot_jars/package_allowed_list.txt"
    text = read(path)
    if r"org\.rising" in text:
        return
    needle = "# LMODroid adds\ncom\\.libremobileos.*\n\n###################################################\n# ONEPLUS"
    insert = (
        "# LMODroid adds\n"
        "com\\.libremobileos.*\n\n"
        "###################################################\n"
        f"# {MARKER}\n"
        "org\\.rising(\\..*)?\n\n"
        "###################################################\n"
        "# ONEPLUS"
    )
    if needle in text:
        text = text.replace(needle, insert, 1)
    else:
        text = text.rstrip() + f"\n\n# {MARKER}\norg\\.rising(\\..*)?\n"
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1]).resolve()
    if not AVIUM_FB.is_dir():
        raise SystemExit(f"missing Avium frameworks_base at {AVIUM_FB}")
    copy_popup_sources(source)
    adapt_copied(source)
    patch_window_configuration(source)
    patch_window_manager_types(source)
    patch_transition_info(source)
    patch_transition_changeinfo(source)
    patch_transformation(source)
    patch_wms_ext(source)
    patch_window_container(source)
    patch_activity_starter(source)
    patch_task(source)
    patch_task_display_area(source)
    patch_shell_dagger(source)
    patch_resources(source)
    patch_runtime_hooks(source)
    patch_visibility_helper(source)
    patch_boot_jar_allowlist(source)
    print("[popup-wms] done")


if __name__ == "__main__":
    main()
