/*
 * Copyright (C) 2026 AuroraOS
 *
 * Open notifications as launcher-style app bubbles (消息气泡),
 * not conversation FLAG_BUBBLE metadata.
 */
package com.android.systemui.statusbar.notification;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.UserHandle;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import com.android.systemui.statusbar.notification.collection.NotificationEntry;
import com.android.systemui.wmshell.BubblesManager;
import com.android.wm.shell.shared.bubbles.BubbleFlagHelper;

import java.util.Optional;

/** AuroraOS: Settings.Secure aurora_notif_bubbles helpers. */
public final class AuroraNotificationBubbles {
    public static final String TAG = "PlasmaNotifBubbles";
    public static final String SETTING_KEY = "aurora_notif_bubbles";

    private static Optional<BubblesManager> sBubbles = Optional.empty();

    private AuroraNotificationBubbles() {}

    public static void init(Optional<BubblesManager> bubbles) {
        sBubbles = bubbles != null ? bubbles : Optional.empty();
    }

    public static boolean isEnabled(Context context) {
        if (context == null) {
            return false;
        }
        return Settings.Secure.getIntForUser(
                context.getContentResolver(), SETTING_KEY, 0, UserHandle.USER_CURRENT) == 1;
    }

    public static Intent resolveLaunchIntent(Context context, StatusBarNotification sbn) {
        if (context == null || sbn == null || sbn.getNotification() == null) {
            return null;
        }
        final String pkg = sbn.getPackageName();
        Notification n = sbn.getNotification();
        PendingIntent pi = n.contentIntent != null ? n.contentIntent : n.fullScreenIntent;
        if (pi != null) {
            try {
                Intent fromPi = pi.getIntent();
                if (fromPi != null) {
                    Intent copy = new Intent(fromPi);
                    if (copy.getPackage() == null) {
                        copy.setPackage(pkg);
                    }
                    return copy;
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "PendingIntent.getIntent failed, falling back to launch intent", e);
            }
        }
        try {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch == null) {
                return null;
            }
            Intent copy = new Intent(launch);
            if (copy.getPackage() == null) {
                copy.setPackage(pkg);
            }
            return copy;
        } catch (RuntimeException e) {
            Log.w(TAG, "launch intent lookup failed", e);
            return null;
        }
    }

    public static boolean canOpenAsAppBubble(Context context, StatusBarNotification sbn) {
        return resolveLaunchIntent(context, sbn) != null;
    }

    public static boolean openAsAppBubble(Context context, NotificationEntry entry) {
        if (entry == null) {
            return false;
        }
        return openAsAppBubble(context, entry.getSbn());
    }

    public static boolean openAsAppBubble(Context context, StatusBarNotification sbn) {
        if (sBubbles == null || sBubbles.isEmpty() || sbn == null) {
            return false;
        }
        Intent intent = resolveLaunchIntent(context, sbn);
        if (intent == null) {
            return false;
        }
        try {
            sBubbles.get().showAppBubble(intent, sbn.getUser());
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "showAppBubble failed", e);
            return false;
        }
    }

    public static boolean maybePromoteHeadsUp(Context context, NotificationEntry entry) {
        if (!isEnabled(context)) {
            return false;
        }
        // WM Shell no-ops showAppBubble unless create-any-bubble is on (Avium enables
        // the aconfig flag). Returning true here would skip heads-up AND skip bubbles.
        if (!BubbleFlagHelper.enableCreateAnyBubble()) {
            return false;
        }
        return openAsAppBubble(context, entry);
    }
}
