// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.RemoteException;
import android.os.UserManager;
import android.provider.Settings;
import android.view.Display;
import android.view.DisplayInfo;
import android.view.Surface;
import android.view.WindowManagerGlobal;

import java.util.ArrayList;
import java.util.List;

/** Selects a trusted desktop target under the same conditions as PenguinDex. */
final class OinkDisplaySelection {
    record Target(int displayId, String uniqueId, String name, int widthPx, int heightPx,
            int rotationDegrees) {}

    static List<Target> available(Context context) {
        if (!desktopAvailable(context)) return List.of();
        final var displayManager = context.getSystemService(DisplayManager.class);
        if (displayManager == null) return List.of();
        final var targets = new ArrayList<Target>();
        for (Display display : displayManager.getDisplays()) {
            final Target target = describe(display);
            if (target != null) targets.add(target);
        }
        return List.copyOf(targets);
    }

    static Target current(Context context, Target selected) {
        if (!desktopAvailable(context) || selected == null) return null;
        final var displayManager = context.getSystemService(DisplayManager.class);
        if (displayManager == null) return null;
        final var current = describe(displayManager.getDisplay(selected.displayId()));
        return current != null && current.uniqueId().equals(selected.uniqueId()) ? current : null;
    }

    private static boolean desktopAvailable(Context context) {
        final var users = context.getSystemService(UserManager.class);
        final var keyguard = context.getSystemService(KeyguardManager.class);
        return users != null && keyguard != null
                && context.getUserId() == ActivityManager.getCurrentUser()
                && users.isUserUnlocked() && !keyguard.isKeyguardLocked()
                && Settings.Secure.getInt(context.getContentResolver(),
                        Settings.Secure.UWU_EXTERNAL_DESKTOP_ENABLED, 0) != 0
                && Settings.Secure.getInt(context.getContentResolver(),
                        Settings.Secure.MIRROR_BUILT_IN_DISPLAY, 0) == 0;
    }

    private static Target describe(Display display) {
        if (display == null || display.getDisplayId() == Display.DEFAULT_DISPLAY
                || (display.getFlags() & (Display.FLAG_PRIVATE | Display.FLAG_TRUSTED))
                        != Display.FLAG_TRUSTED
                || !display.canHostTasks() || display.getState() != Display.STATE_ON) return null;
        final var wm = WindowManagerGlobal.getWindowManagerService();
        try {
            if (wm == null || !wm.isEligibleForDesktopMode(display.getDisplayId())) return null;
        } catch (RemoteException unavailable) {
            return null;
        }
        final var info = new DisplayInfo();
        if (!display.getDisplayInfo(info) || info.uniqueId == null || info.uniqueId.isEmpty()
                || info.logicalWidth <= 0 || info.logicalHeight <= 0) return null;
        final int degrees = switch (info.rotation) {
            case Surface.ROTATION_90 -> 90;
            case Surface.ROTATION_180 -> 180;
            case Surface.ROTATION_270 -> 270;
            default -> 0;
        };
        return new Target(display.getDisplayId(), info.uniqueId, display.getName(),
                info.logicalWidth, info.logicalHeight, degrees);
    }
}
