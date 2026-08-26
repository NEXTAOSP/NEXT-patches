#!/usr/bin/env python3
"""PlasmaOS: Rising Compose power menu — wire GlobalActionsComposeDialog into A17 DialogLite."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: rising compose powermenu"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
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

    field_anchor = "    @Nullable\n    private String[] mActions;"
    if field_anchor not in text:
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
