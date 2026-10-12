#!/usr/bin/env python3
"""AuroraOS: landscape camera-side cutout reserve for ALL windows.

Settings.System aurora_sb_land_cutout_reserve (0=off default, 1=on).
When on, DisplayFrames injects ~93px display-cutout inset on the UDC short
edge in landscape (ROTATION_90 left, ROTATION_270 right) so apps that
layout against the camera still get padding. Status-bar padding remains
in patch_status_bar_insets_settings.py.

MARKER: AuroraOS: landscape app cutout reserve
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: landscape app cutout reserve"

DISPLAY_FRAMES_HELPER = '''
    private boolean mPlasmaLandReserve; // ''' + MARKER + '''

    private static boolean plasmaLandCutoutReserveOn() {
        try {
            android.content.Context ctx =
                    android.app.ActivityThread.currentActivityThread().getSystemContext();
            return android.provider.Settings.System.getInt(
                    ctx.getContentResolver(), "aurora_sb_land_cutout_reserve", 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    private void applyPlasmaLandCutoutReserve(boolean on, InsetsState state, Rect u, Rect safe) {
        if (!on) {
            return;
        }
        if (mRotation != android.view.Surface.ROTATION_90
                && mRotation != android.view.Surface.ROTATION_270) {
            return;
        }
        int reserve = Math.round(93f * Math.min(mWidth, mHeight) / 1116f);
        if (reserve <= 0) {
            return;
        }
        if (mRotation == android.view.Surface.ROTATION_90) {
            if (safe.left < reserve) {
                safe.left = reserve;
            }
            state.getOrCreateSource(ID_DISPLAY_CUTOUT_LEFT, displayCutout())
                    .setFrame(u.left, u.top, safe.left, u.bottom)
                    .updateSideHint(u);
        } else {
            int right = u.right - reserve;
            if (safe.right > right) {
                safe.right = right;
            }
            state.getOrCreateSource(ID_DISPLAY_CUTOUT_RIGHT, displayCutout())
                    .setFrame(safe.right, u.top, u.right, u.bottom)
                    .updateSideHint(u);
        }
    }

'''

DISPLAY_POLICY_OBSERVER = '''
        // ''' + MARKER + '''
        try {
            mContext.getContentResolver().registerContentObserver(
                    android.provider.Settings.System.getUriFor("aurora_sb_land_cutout_reserve"),
                    false,
                    new android.database.ContentObserver(mHandler) {
                        @Override
                        public void onChange(boolean selfChange) {
                            synchronized (mLock) {
                                mDisplayContent.updateDisplayFrames(true);
                                mDisplayContent.setLayoutNeeded();
                                mService.requestTraversal();
                            }
                        }
                    });
        } catch (Throwable ignored) {
        }
'''


def patch_display_frames(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma-land-cutout] already patched {path.name}")
        return
    old_eq = """        if (mRotation == rotation && mWidth == w && mHeight == h
                && mInsetsState.getDisplayCutout().equals(displayCutout)
                && state.getRoundedCorners().equals(roundedCorners)
                && state.getPrivacyIndicatorBounds().equals(indicatorBounds)) {
            return false;
        }"""
    new_eq = """        boolean plasmaLand = plasmaLandCutoutReserveOn(); // """ + MARKER + """
        if (mRotation == rotation && mWidth == w && mHeight == h
                && mInsetsState.getDisplayCutout().equals(displayCutout)
                && state.getRoundedCorners().equals(roundedCorners)
                && state.getPrivacyIndicatorBounds().equals(indicatorBounds)
                && mPlasmaLandReserve == plasmaLand) {
            return false;
        }"""
    if old_eq not in text:
        raise SystemExit(f"[plasma-land-cutout] DisplayFrames equality anchor missing: {path}")
    text = text.replace(old_eq, new_eq, 1)

    old_end = """        if (safe.bottom < u.bottom) {
            state.getOrCreateSource(ID_DISPLAY_CUTOUT_BOTTOM, displayCutout())
                    .setFrame(u.left, safe.bottom, u.right, u.bottom)
                    .updateSideHint(u);
        } else {
            state.removeSource(ID_DISPLAY_CUTOUT_BOTTOM);
        }
        return true;
    }"""
    new_end = """        if (safe.bottom < u.bottom) {
            state.getOrCreateSource(ID_DISPLAY_CUTOUT_BOTTOM, displayCutout())
                    .setFrame(u.left, safe.bottom, u.right, u.bottom)
                    .updateSideHint(u);
        } else {
            state.removeSource(ID_DISPLAY_CUTOUT_BOTTOM);
        }
        applyPlasmaLandCutoutReserve(plasmaLand, state, u, safe);
        mPlasmaLandReserve = plasmaLand;
        return true;
    }"""
    if old_end not in text:
        raise SystemExit(f"[plasma-land-cutout] DisplayFrames end anchor missing: {path}")
    text = text.replace(old_end, new_end, 1)

    dump_anchor = "    public void dumpDebug(ProtoOutputStream proto, long fieldId) {"
    if dump_anchor not in text:
        raise SystemExit(f"[plasma-land-cutout] dumpDebug anchor missing: {path}")
    text = text.replace(dump_anchor, DISPLAY_FRAMES_HELPER + dump_anchor, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-land-cutout] patched {path.name}")


def patch_display_content(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma-land-cutout] already patched {path.name}")
        return
    old = "    private void updateDisplayFrames(boolean notifyInsetsChange) {"
    new = "    void updateDisplayFrames(boolean notifyInsetsChange) { // " + MARKER
    if old not in text:
        raise SystemExit(f"[plasma-land-cutout] updateDisplayFrames anchor missing: {path}")
    text = text.replace(old, new, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-land-cutout] patched {path.name}")


def patch_display_policy(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma-land-cutout] already patched {path.name}")
        return
    old = """    void systemReady() {
        if (!com.android.window.flags.Flags.enableTransientGestureInSystemUi()) {
            mSystemGestures.systemReady();
        }
        if (mService.mPointerLocationEnabled) {
            setPointerLocationEnabled(true);
        }
    }"""
    new = """    void systemReady() {
        if (!com.android.window.flags.Flags.enableTransientGestureInSystemUi()) {
            mSystemGestures.systemReady();
        }
        if (mService.mPointerLocationEnabled) {
            setPointerLocationEnabled(true);
        }
""" + DISPLAY_POLICY_OBSERVER + """    }"""
    if old not in text:
        raise SystemExit(f"[plasma-land-cutout] DisplayPolicy.systemReady anchor missing: {path}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[plasma-land-cutout] patched {path.name}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SOURCE_DIR>")
    root = Path(sys.argv[1])
    wm = root / "frameworks/base/services/core/java/com/android/server/wm"
    patch_display_frames(wm / "DisplayFrames.java")
    patch_display_content(wm / "DisplayContent.java")
    patch_display_policy(wm / "DisplayPolicy.java")


if __name__ == "__main__":
    main()
