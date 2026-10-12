#!/usr/bin/env python3
"""Wire Nothing-style interruptible folder animation into AuroraNothingLauncher Folder.java."""
from __future__ import annotations

import pathlib
import sys

MARKER = "// AuroraOS: Nothing interruptible folder animation"

FOLDER_FIELD = """
    // AuroraOS: Nothing interruptible folder animation
    private NothingInterruptibleFolderController mNothingInterrupt;
"""

INIT_SNIPPET = """
        // AuroraOS: Nothing interruptible folder animation
        mNothingInterrupt = new NothingInterruptibleFolderController(this);
"""

PATCH_GET_MANAGER = '''
    private FolderAnimationCreator getFolderAnimationManager() {
        // AuroraOS: Nothing interruptible folder animation — prefer spring motion
        // (Nothing OS 5.0-style interruptible folder expansion).
        boolean shouldUseSpringMotion = true;
        if (shouldUseSpringMotion) {
            ShapeDelegate shapeDelegate =
                    ThemeManager.INSTANCE.get(mActivityContext.asContext()).getFolderShape();
            return new FolderAnimationSpringBuilderManager(
                    this, shapeDelegate, mLauncherDelegate
            );
        } else {
            return new FolderAnimationManager(this);
        }
    }
'''


def patch_folder(path: pathlib.Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text and "mNothingInterrupt" in text:
        print(f"[nothing-interrupt] Folder.java already patched: {path}")
        return

    if "private AnimatorSet mCurrentAnimator;" not in text:
        raise SystemExit("anchor mCurrentAnimator missing")

    text = text.replace(
        "private AnimatorSet mCurrentAnimator;",
        "private AnimatorSet mCurrentAnimator;" + FOLDER_FIELD,
        1,
    )

    # Init after mActivityContext assignment in constructor — use onFinishInflate-ish
    # Folder has multiple constructors; hook first occurrence of mContent = ...
    anchor = "mContent = findViewById(R.id.folder_content);"
    if anchor not in text:
        # try alternate
        anchor = "mFolderIcon = null;"
    if anchor in text and "mNothingInterrupt = new" not in text:
        text = text.replace(anchor, anchor + INIT_SNIPPET, 1)

    # Replace getFolderAnimationManager body to force spring
    import re

    text2, n = re.subn(
        r"    private FolderAnimationCreator getFolderAnimationManager\(\) \{.*?\n    \}",
        PATCH_GET_MANAGER.strip("\n"),
        text,
        count=1,
        flags=re.S,
    )
    if n != 1:
        raise SystemExit(f"getFolderAnimationManager replace failed ({n})")
    text = text2

    # Replace animatorSet.start() at end of animateOpen with interruptible play
    old_start = """        Log.d("b/311077782", "Folder.animateOpen");
        animatorSet.setCurrentPlayTime(Math.min(
                getSingleFrameMs(getContext()), animatorSet.getTotalDuration()));
        animatorSet.start();"""

    new_start = """        Log.d("b/311077782", "Folder.animateOpen");
        // AuroraOS: Nothing interruptible folder animation
        addAnimationStartListeners(animatorSet);
        long dur = Math.max(1L, animatorSet.getTotalDuration());
        mNothingInterrupt.play(animatorSet, true /* opening */, dur, null);"""

    if old_start not in text:
        # Already may have addAnimationStartListeners before start
        old_start = """        addAnimationStartListeners(animatorSet);
        // Because t=0 has the folder match the folder icon, we can skip the
        // first frame and have the same movement one frame earlier.
        Log.d("b/311077782", "Folder.animateOpen");
        animatorSet.setCurrentPlayTime(Math.min(
                getSingleFrameMs(getContext()), animatorSet.getTotalDuration()));
        animatorSet.start();"""
        new_start = """        // AuroraOS: Nothing interruptible folder animation
        addAnimationStartListeners(animatorSet);
        Log.d("b/311077782", "Folder.animateOpen");
        long dur = Math.max(1L, animatorSet.getTotalDuration());
        mNothingInterrupt.play(animatorSet, true /* opening */, dur, null);"""

    if old_start not in text:
        raise SystemExit("animateOpen start block not found")
    text = text.replace(old_start, new_start, 1)

    # animateClosed: interrupt mid-open instead of cancel+restart when possible
    old_close_cancel = """        cancelRunningAnimations();
        AnimatorSet animatorSet = getFolderAnimationManager()
                .createAnimatorSet(/* isOpening */ false);"""

    new_close_cancel = """        // AuroraOS: Nothing interruptible folder animation
        if (mNothingInterrupt != null && mNothingInterrupt.isAnimating()
                && mNothingInterrupt.isOpening()) {
            mNothingInterrupt.interruptToClose(() -> {
                closeComplete(true);
                announceAccessibilityChanges();
                mIsAnimatingClosed = false;
            });
            mIsAnimatingClosed = true;
            return;
        }
        cancelRunningAnimations();
        AnimatorSet animatorSet = getFolderAnimationManager()
                .createAnimatorSet(/* isOpening */ false);"""

    if old_close_cancel not in text:
        raise SystemExit("animateClosed cancel block not found")
    text = text.replace(old_close_cancel, new_close_cancel, 1)

    # Use interruptible play for close start as well
    old_close_start = """        addAnimationStartListeners(animatorSet);
        animatorSet.start();
    }

    @Override
    protected Pair<View, String> getAccessibilityTarget() {"""

    new_close_start = """        addAnimationStartListeners(animatorSet);
        // AuroraOS: Nothing interruptible folder animation
        long closeDur = Math.max(1L, animatorSet.getTotalDuration());
        mNothingInterrupt.play(animatorSet, false /* opening */, closeDur, null);
    }

    @Override
    protected Pair<View, String> getAccessibilityTarget() {"""

    if old_close_start not in text:
        raise SystemExit("animateClosed start block not found")
    text = text.replace(old_close_start, new_close_start, 1)

    # cancelRunningAnimations also cancels interrupt controller
    old_cancel = """    private void cancelRunningAnimations() {
        if (mCurrentAnimator != null && mCurrentAnimator.isRunning()) {
            mCurrentAnimator.cancel();
        }
    }"""
    new_cancel = """    private void cancelRunningAnimations() {
        if (mCurrentAnimator != null && mCurrentAnimator.isRunning()) {
            mCurrentAnimator.cancel();
        }
        // AuroraOS: Nothing interruptible folder animation
        if (mNothingInterrupt != null) {
            mNothingInterrupt.cancel();
        }
    }"""
    if old_cancel not in text:
        raise SystemExit("cancelRunningAnimations not found")
    text = text.replace(old_cancel, new_cancel, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[nothing-interrupt] patched {path}")


def main() -> int:
    if len(sys.argv) != 2:
        print(f"usage: {sys.argv[0]} <AuroraNothingLauncher_root>", file=sys.stderr)
        return 2
    root = pathlib.Path(sys.argv[1])
    folder = root / "src/com/android/launcher3/folder/Folder.java"
    if not folder.is_file():
        print(f"missing {folder}", file=sys.stderr)
        return 1
    patch_folder(folder)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
