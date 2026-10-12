#!/usr/bin/env python3
"""Wire AuroraNotificationBubbles: header sibling button + HUN app-bubble."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: force notification bubbles"


def patch_bubble_coordinator(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[notif-bubbles] already patched {path.name}")
        return
    if "import com.android.systemui.wmshell.BubblesManager;" not in text:
        raise SystemExit(f"{path.name}: BubblesManager import missing")
    text = text.replace(
        "import com.android.systemui.wmshell.BubblesManager;\n",
        "import com.android.systemui.wmshell.BubblesManager;\n"
        "import com.android.systemui.statusbar.notification.AuroraNotificationBubbles;\n",
        1,
    )
    old = """        mBubblesManagerOptional = bubblesManagerOptional;
"""
    new = f"""        mBubblesManagerOptional = bubblesManagerOptional;
        // {MARKER}
        AuroraNotificationBubbles.init(bubblesManagerOptional);
"""
    if old not in text:
        raise SystemExit(f"{path.name}: constructor assign not found")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[notif-bubbles] patched {path.name}")


def patch_heads_up(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[notif-bubbles] already patched {path.name}")
        return
    if "import com.android.systemui.statusbar.notification.AuroraNotificationBubbles;" not in text:
        text = text.replace(
            "import com.android.systemui.statusbar.notification.collection.NotificationEntry;\n",
            "import com.android.systemui.statusbar.notification.collection.NotificationEntry;\n"
            "import com.android.systemui.statusbar.notification.AuroraNotificationBubbles;\n",
            1,
        )
    old = """        if (hasMismatchedEntry(entry)) {
            mLogger.logNotifEntryMismatch("showNotification", entry);
        }

        HeadsUpEntry headsUpEntry = createHeadsUpEntry(entry);
"""
    new = f"""        if (hasMismatchedEntry(entry)) {{
            mLogger.logNotifEntryMismatch("showNotification", entry);
        }}

        // {MARKER}: open as launcher-style app bubble instead of heads-up.
        if (AuroraNotificationBubbles.maybePromoteHeadsUp(mContext, entry)) {{
            mLogger.logShowNotificationRequest(entry, isFromUserOpenAction);
            return;
        }}

        HeadsUpEntry headsUpEntry = createHeadsUpEntry(entry);
"""
    if old not in text:
        raise SystemExit(f"{path.name}: showNotification mismatch block not found")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[notif-bubbles] patched {path.name}")


def patch_header_wrapper(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[notif-bubbles] already patched {path.name}")
        return

    if "import com.android.systemui.res.R;" not in text:
        raise SystemExit(f"{path.name}: SystemUI R import missing")
    text = text.replace(
        "import com.android.systemui.res.R;\n",
        "import com.android.systemui.res.R;\n"
        "import com.android.systemui.statusbar.notification.AuroraNotificationBubbles;\n",
        1,
    )

    old_fields = "    private NotificationExpandButton mExpandButton;\n"
    new_fields = old_fields + "    private ImageView mPlasmaBubbleButton;\n"
    if old_fields not in text:
        raise SystemExit(f"{path.name}: mExpandButton field not found")
    text = text.replace(old_fields, new_fields, 1)

    old_resolve = """        mExpandButton = mView.findViewById(com.android.internal.R.id.expand_button);
"""
    new_resolve = f"""        mExpandButton = mView.findViewById(com.android.internal.R.id.expand_button);
        // {MARKER}
        bindPlasmaBubbleButton();
"""
    if old_resolve not in text:
        raise SystemExit(f"{path.name}: resolveHeaderViews expand_button not found")
    text = text.replace(old_resolve, new_resolve, 1)

    old_expanded = """    public void setExpanded(boolean expanded) {
        mExpandButton.setExpanded(expanded);
    }
"""
    new_expanded = """    public void setExpanded(boolean expanded) {
        if (mExpandButton != null) {
            mExpandButton.setExpanded(expanded);
        }
        updatePlasmaBubbleButton(expanded);
    }
"""
    if old_expanded not in text:
        raise SystemExit(f"{path.name}: setExpanded not found")
    text = text.replace(old_expanded, new_expanded, 1)

    helper = """
    private void bindPlasmaBubbleButton() {
        View existing = mView.findViewById(com.android.internal.R.id.aurora_header_bubble_button);
        mPlasmaBubbleButton = existing instanceof ImageView ? (ImageView) existing : null;
        if (mPlasmaBubbleButton == null) {
            return;
        }
        mPlasmaBubbleButton.setClickable(true);
        mPlasmaBubbleButton.setFocusable(true);
        try {
            mPlasmaBubbleButton.setContentDescription(
                    mView.getContext().getString(R.string.notification_conversation_bubble));
            mPlasmaBubbleButton.setImageDrawable(
                    mView.getContext().getDrawable(
                            com.android.wm.shell.R.drawable.bubble_ic_create_bubble));
        } catch (RuntimeException ignored) {
        }
        mPlasmaBubbleButton.setOnClickListener(v -> {
            if (mRow == null || mRow.getEntryAdapter() == null) {
                return;
            }
            AuroraNotificationBubbles.openAsAppBubble(
                    mView.getContext(), mRow.getEntryAdapter().getSbn());
        });
        updatePlasmaBubbleButton(false);
    }

    private void updatePlasmaBubbleButton(boolean expanded) {
        if (mPlasmaBubbleButton == null) {
            return;
        }
        boolean show = false;
        if (expanded && mRow != null && mRow.getEntryAdapter() != null) {
            android.service.notification.StatusBarNotification sbn =
                    mRow.getEntryAdapter().getSbn();
            show = AuroraNotificationBubbles.isEnabled(mView.getContext())
                    && AuroraNotificationBubbles.canOpenAsAppBubble(mView.getContext(), sbn);
        }
        mPlasmaBubbleButton.setVisibility(show ? VISIBLE : GONE);
    }

"""
    insert_at = """    @Override
    public NotificationHeaderView getNotificationHeader() {"""
    if insert_at not in text:
        raise SystemExit(f"{path.name}: getNotificationHeader not found")
    text = text.replace(insert_at, helper + insert_at, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[notif-bubbles] patched {path.name}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <frameworks/base>")
    fb = Path(sys.argv[1])
    sysui = fb / "packages/SystemUI/src"
    patch_bubble_coordinator(
        sysui / "com/android/systemui/statusbar/notification/collection/coordinator/BubbleCoordinator.java"
    )
    patch_heads_up(
        sysui / "com/android/systemui/statusbar/notification/headsup/HeadsUpManagerImpl.java"
    )
    patch_header_wrapper(
        sysui / "com/android/systemui/statusbar/notification/row/wrapper/NotificationHeaderViewWrapper.java"
    )


if __name__ == "__main__":
    main()
