#!/usr/bin/env python3
"""Fix VolumeDialogControllerImpl NPE: mUserTracker must be set before SettingObserver.init()."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: adaptive playback user tracker init order"
TARGET = (
    "frameworks/base/packages/SystemUI/src/com/android/systemui/volume/"
    "VolumeDialogControllerImpl.java"
)

OLD = """        mRingerModeObservers.init();
        mBroadcastDispatcher = broadcastDispatcher;
        mObserver.init();
        mReceiver.init();
        mVibrator = vibrator;
        mHasVibrator = mVibrator.hasVibrator();
        mAudioService = iAudioService;
        mVolumeControllerAdapter = volumeControllerAdapter;
        mKeyguardManager = keyguardManager;
        mActivityManager = activityManager;
        mUserTracker = userTracker;
        mUserTracker.addCallback(mUserChangedCallback, new HandlerExecutor(mWorker));
        createCaptioningManagerServiceByUserContext(mUserTracker.getUserContext());"""

NEW = f"""        mRingerModeObservers.init();
        mBroadcastDispatcher = broadcastDispatcher;
        // {MARKER}
        mUserTracker = userTracker;
        mUserTracker.addCallback(mUserChangedCallback, new HandlerExecutor(mWorker));
        mObserver.init();
        mReceiver.init();
        mVibrator = vibrator;
        mHasVibrator = mVibrator.hasVibrator();
        mAudioService = iAudioService;
        mVolumeControllerAdapter = volumeControllerAdapter;
        mKeyguardManager = keyguardManager;
        mActivityManager = activityManager;
        createCaptioningManagerServiceByUserContext(mUserTracker.getUserContext());"""


def patch(source_dir: Path) -> None:
    path = source_dir / TARGET
    if not path.is_file():
        print(f"[artistos-adaptive-playback] skip missing {path}")
        return
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[artistos-adaptive-playback] already patched {path}")
        return
    if OLD not in text:
        if "mUserTracker = userTracker" in text and text.index("mUserTracker = userTracker") < text.index(
            "mObserver.init()"
        ):
            print(f"[artistos-adaptive-playback] init order already correct {path}")
            return
        print(f"[plasma-adaptive-playback] 跳过: unexpected content in {path}")
        return
    path.write_text(text.replace(OLD, NEW, 1), encoding="utf-8")
    print(f"[artistos-adaptive-playback] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    patch(Path(sys.argv[1]))
