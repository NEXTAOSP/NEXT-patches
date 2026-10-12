#!/usr/bin/env python3
"""AuroraOS: Rising Compose power menu — wire GlobalActionsComposeDialog into A17 DialogLite."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: rising compose powermenu"

QS_BRIDGE_ARG = "                mQsBridge); // AuroraOS: rising compose qs bridge"


def upgrade_compose_ctor(text: str) -> str:
    """Pass mRestartItems; keep qsBridge as the last ctor arg if present."""
    old_with_qs = """        mComposeDialog = new GlobalActionsComposeDialog(
                context,
                mItems,
                mQsBridge, // AuroraOS: rising compose qs bridge
                action -> {"""
    old_plain = """        mComposeDialog = new GlobalActionsComposeDialog(
                context,
                mItems,
                action -> {"""
    old_restart_qs_mid = """        mComposeDialog = new GlobalActionsComposeDialog(
                context,
                mItems,
                mRestartItems,
                mQsBridge, // AuroraOS: rising compose qs bridge
                action -> {"""
    new_plain = """        mComposeDialog = new GlobalActionsComposeDialog(
                context,
                mItems,
                mRestartItems,
                action -> {"""
    had_qs = (
        "mQsBridge, // AuroraOS: rising compose qs bridge" in text
        and "new GlobalActionsComposeDialog" in text
    )
    if old_with_qs in text:
        text = text.replace(old_with_qs, new_plain, 1)
        had_qs = True
    elif old_restart_qs_mid in text:
        text = text.replace(old_restart_qs_mid, new_plain, 1)
        had_qs = True
    elif old_plain in text:
        text = text.replace(old_plain, new_plain, 1)
    closing_plain = "                mBlurUtils);"
    closing_qs = "                mBlurUtils,\n" + QS_BRIDGE_ARG
    if had_qs and closing_qs not in text and closing_plain in text:
        # Only rewrite the Compose dialog construction, not unrelated BlurUtils uses.
        text = text.replace(closing_plain, closing_qs, 1)
    return text


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        updated = upgrade_compose_ctor(text)
        if updated != text:
            path.write_text(updated, encoding="utf-8")
            print(f"[rising-compose] upgraded restartActions ctor {path}")
        else:
            print(f"[rising-compose] already patched {path}")
        return

    if "class GlobalActionsDialogLite" not in text:
        print(f"[rising-compose] skip: not GlobalActionsDialogLite {path}")
        return

    imports = [
        "import com.android.systemui.globalactions.compose.GlobalActionsComposeDialog;",
        "import com.android.systemui.statusbar.BlurUtils;",
        "import kotlin.Unit;",
    ]
    for imp in imports:
        if imp not in text:
            anchor = "import com.android.systemui.globalactions.GlobalActionsManager;"
            if anchor in text:
                text = text.replace(anchor, anchor + "\n" + imp, 1)
            else:
                pkg = "package com.android.systemui.globalactions;\n"
                text = text.replace(pkg, pkg + "\n" + imp + "\n", 1)

    # Voltage 17 dropped @Nullable on mActions; accept both.
    field_anchors = (
        "    @Nullable\n    private String[] mActions;",
        "    private String[] mActions;",
    )
    field_anchor = next((a for a in field_anchors if a in text), None)
    if field_anchor is None:
        print("[rising-compose] skip: mActions field anchor missing")
        return
    field_block = field_anchor + f"""

    // {MARKER}
    private static final String SETTINGS_KEY_USE_COMPOSE_DIALOG =
            "global_actions_use_compose_dialog";
    private boolean mUsingComposeDialog;
    private GlobalActionsComposeDialog mComposeDialog;
    @NonNull
    private final BlurUtils mBlurUtils;"""
    text = text.replace(field_anchor, field_block, 1)

    ctor_anchor = (
        "            @NonNull ActionsDialogLiteDelegate.Factory delegateFactory) {"
    )
    if ctor_anchor not in text:
        print("[rising-compose] skip: constructor anchor missing")
        return
    ctor_new = (
        "            @NonNull BlurUtils blurUtils,\n"
        "            @NonNull ActionsDialogLiteDelegate.Factory delegateFactory) {"
    )
    text = text.replace(ctor_anchor, ctor_new, 1)

    assign_anchor = "        mDelegateFactory = delegateFactory;"
    if assign_anchor not in text:
        print("[rising-compose] skip: delegateFactory assign missing")
        return
    text = text.replace(
        assign_anchor,
        "        mBlurUtils = blurUtils;\n        mDelegateFactory = delegateFactory;",
        1,
    )

    handler_anchor = (
        "                    case MESSAGE_DISMISS:\n"
        "                        if (mDelegate != null) {"
    )
    if handler_anchor not in text:
        print("[rising-compose] skip: MESSAGE_DISMISS anchor missing")
        return
    handler_new = (
        "                    case MESSAGE_DISMISS:\n"
        f"                        if (mUsingComposeDialog && mComposeDialog != null) {{\n"
        "                            if (SYSTEM_DIALOG_REASON_DREAM.equals(msg.obj)) {\n"
        "                                mComposeDialog.hide();\n"
        "                            } else {\n"
        "                                mComposeDialog.dismiss();\n"
        "                            }\n"
        "                        } else if (mDelegate != null) {"
    )
    text = text.replace(handler_anchor, handler_new, 1)

    show_anchor = (
        "    private void handleShow(@Nullable Expandable expandable, int displayId) {\n"
        "        SystemUIDialog dialog = createDialog(displayId);\n"
        "        prepareDialog();\n\n"
        "        mUserTracker.addCallback(mOnUserSwitched, mBackgroundExecutor);\n"
        "        mDelegate.show(expandable);\n"
        "        mWindowManagerFuncs.onGlobalActionsShown();\n\n"
        "        rescheduleBurnInTimeout(mGlobalActionDialogTimeout);\n"
        "    }"
    )
    if show_anchor not in text:
        print("[rising-compose] skip: handleShow anchor missing")
        return
    show_new = f"""
    private void handleShow(@Nullable Expandable expandable, int displayId) {{
        if (shouldUseComposeDialog()) {{
            initDialogItems();
            prepareDialog();
            mUsingComposeDialog = true;
            mUserTracker.addCallback(mOnUserSwitched, mBackgroundExecutor);
            showComposePowerMenu(displayId);
            mWindowManagerFuncs.onGlobalActionsShown();
            rescheduleBurnInTimeout(mGlobalActionDialogTimeout);
            return;
        }}
        mUsingComposeDialog = false;
        createDialog(displayId);
        prepareDialog();

        mUserTracker.addCallback(mOnUserSwitched, mBackgroundExecutor);
        mDelegate.show(expandable);
        mWindowManagerFuncs.onGlobalActionsShown();

        rescheduleBurnInTimeout(mGlobalActionDialogTimeout);
    }}"""
    text = text.replace(show_anchor, show_new, 1)

    ondismiss_anchor = (
        "    public void onDismiss(DialogInterface dialog) {\n"
        "        if (mDelegate != null && mDelegate.mCurrentDialog == dialog) {\n"
        "            mDelegate = null;\n"
        "        }"
    )
    if ondismiss_anchor not in text:
        print("[rising-compose] skip: onDismiss anchor missing")
        return
    ondismiss_new = (
        "    public void onDismiss(DialogInterface dialog) {\n"
        "        if (mUsingComposeDialog) {\n"
        "            mComposeDialog = null;\n"
        "            mUsingComposeDialog = false;\n"
        "        }\n"
        "        if (mDelegate != null && mDelegate.mCurrentDialog == dialog) {\n"
        "            mDelegate = null;\n"
        "        }"
    )
    text = text.replace(ondismiss_anchor, ondismiss_new, 1)

    insert_anchor = "    /**\n     * {@inheritDoc}\n     */\n    @Override\n    public void onShow(DialogInterface dialog) {"
    methods = f"""
    // {MARKER}
    private boolean shouldUseComposeDialog() {{
        return mSecureSettings.getIntForUser(SETTINGS_KEY_USE_COMPOSE_DIALOG, 1,
                UserHandle.USER_CURRENT) != 0;
    }}

    private void showComposePowerMenu(int displayId) {{
        final Context context = getContextForDisplay(displayId);
        if (mComposeDialog != null && mComposeDialog.isShowing()) {{
            return;
        }}
        mComposeDialog = new GlobalActionsComposeDialog(
                context,
                mItems,
                mRestartItems,
                action -> {{
                    handleComposeActionClick(action);
                    return Unit.INSTANCE;
                }},
                action -> handleComposeActionLongClick(action),
                () -> {{
                    rescheduleBurnInTimeout(mGlobalActionDialogTimeout);
                    return Unit.INSTANCE;
                }},
                () -> {{
                    onComposeDismissed();
                    return Unit.INSTANCE;
                }},
                mBlurUtils);
        mComposeDialog.show();
        onShow(null);
    }}

    private void onComposeDismissed() {{
        mComposeDialog = null;
        mUsingComposeDialog = false;
        onDismiss(null);
    }}

    private void handleComposeActionClick(Action action) {{
        if (action instanceof SilentModeTriStateAction) {{
            return;
        }}
        if (!(action instanceof PowerOptionsAction
                || (action instanceof RestartAction && shouldShowRestartSubmenu())
                || action instanceof UsersAction)) {{
            if (mComposeDialog != null && mComposeDialog.isShowing()) {{
                mComposeDialog.dismiss();
            }}
        }}
        action.onPress();
    }}

    private boolean handleComposeActionLongClick(Action action) {{
        if (action instanceof LongPressAction) {{
            if (mComposeDialog != null && mComposeDialog.isShowing()) {{
                mComposeDialog.dismiss();
            }}
            return ((LongPressAction) action).onLongPress();
        }}
        return false;
    }}

    private boolean isComposePowerMenuShowing() {{
        return mUsingComposeDialog && mComposeDialog != null && mComposeDialog.isShowing();
    }}

"""
    if insert_anchor not in text:
        print("[rising-compose] skip: onShow anchor missing")
        return
    text = text.replace(insert_anchor, methods + insert_anchor, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[rising-compose] patched {path}")


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: patch_global_actions_compose_dialoglite.py <GlobalActionsDialogLite.java>")
        return 1
    patch(Path(sys.argv[1]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
