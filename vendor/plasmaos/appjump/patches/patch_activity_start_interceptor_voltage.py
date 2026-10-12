#!/usr/bin/env python3
"""PlasmaOS: merge uwuaosp app-jump into Voltage A17 ActivityStartInterceptor (no full file replace)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: app jump interceptor"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text or "AuroraOS: app jump interceptor" in text:
        print(f"[appjump] {path.name}: already patched")
        return

    imports = [
        ("import android.app.ActivityTaskManager;", "import android.annotation.Nullable;"),
        ("import android.content.pm.ApplicationInfo;", "import android.content.pm.ActivityInfo;"),
        ("import android.content.pm.PackageManager;", "import android.content.pm.PackageManagerInternal;"),
        ("import android.content.pm.PackageItemInfo;", "import android.content.pm.PackageManager;"),
        ("import android.os.Process;", "import android.os.RemoteException;"),
        ("import com.android.internal.app.AppJumpPromptActivity;", "import com.android.internal.app.BlockedAppActivity;"),
        ("import android.provider.Settings;", "import android.os.UserManager;"),
    ]
    for imp, anchor in imports:
        if imp not in text:
            if anchor not in text:
                print(f"[appjump] skip import {imp}: anchor missing")
                continue
            text = text.replace(anchor, anchor + "\n" + imp, 1)

    const_block = f"""
    // {MARKER}
    private static final String EXTRA_APP_JUMP_BYPASS_TOKEN =
            "com.android.server.wm.extra.APP_JUMP_BYPASS_TOKEN";
    private static final String DOCUMENTS_UI_PACKAGE_NAME = "com.android.documentsui";
    private static final String GOOGLE_DOCUMENTS_UI_PACKAGE_NAME =
            "com.google.android.documentsui";
    private static final String DOCUMENTS_UI_PICKER_CLASS_PREFIX =
            "com.android.documentsui.picker.";
    private static final String MEDIA_PROVIDER_PACKAGE_NAME = "com.android.providers.media.module";
    private static final String PHOTO_PICKER_CLASS_PREFIX =
            "com.android.providers.media.photopicker.";
    private static final String INTENT_RESOLVER_PACKAGE_NAME = "com.android.intentresolver";
    private static final String PERMISSION_CONTROLLER_PACKAGE_NAME =
            "com.android.permissioncontroller";
    private static final String VPN_DIALOGS_PACKAGE_NAME = "com.android.vpndialogs";
    private static final String LAUNCHER3_PACKAGE_NAME = "com.android.launcher3";
"""
    if "EXTRA_APP_JUMP_BYPASS_TOKEN" not in text:
        text = text.replace(
            "    private static final String TAG = \"ActivityStartInterceptor\";",
            "    private static final String TAG = \"ActivityStartInterceptor\";" + const_block,
            1,
        )

    field_block = """
    boolean mAppJumpLaunchBlocked;
    String mAppJumpBlockedMessage;

    /**
     * Whether the original launch expects a result to be delivered back to the caller.
     */
    boolean mIsResultExpected;
"""
    if "mIsResultExpected" not in text:
        text = text.replace(
            "    boolean mComponentSpecified;\n",
            "    boolean mComponentSpecified;\n" + field_block,
            1,
        )

    text = text.replace(
        "                callingUid, activityOptions, presumableLaunchDisplayArea, false);",
        "                callingUid, activityOptions, presumableLaunchDisplayArea, false, false);",
        1,
    )

    old_sig = (
        "    boolean intercept(Intent intent, ResolveInfo rInfo, ActivityInfo aInfo, String resolvedType,\n"
        "            Task inTask, TaskFragment inTaskFragment, int callingPid, int callingUid,\n"
        "            ActivityOptions activityOptions, TaskDisplayArea presumableLaunchDisplayArea,\n"
        "            boolean componentSpecified) {"
    )
    new_sig = (
        "    boolean intercept(Intent intent, ResolveInfo rInfo, ActivityInfo aInfo, String resolvedType,\n"
        "            Task inTask, TaskFragment inTaskFragment, int callingPid, int callingUid,\n"
        "            ActivityOptions activityOptions, TaskDisplayArea presumableLaunchDisplayArea,\n"
        "            boolean isResultExpected, boolean componentSpecified) {"
    )
    if old_sig in text:
        text = text.replace(old_sig, new_sig, 1)
    elif "boolean isResultExpected, boolean componentSpecified)" not in text:
        raise SystemExit(f"{path}: intercept signature anchor missing")

    hook = (
        "        mPresumableLaunchDisplayArea = presumableLaunchDisplayArea;\n"
        "        mComponentSpecified = componentSpecified;\n\n"
        "        if (interceptQuietProfileIfNeeded()) {"
    )
    hook_insert = f"""        mPresumableLaunchDisplayArea = presumableLaunchDisplayArea;
        mComponentSpecified = componentSpecified;
        mIsResultExpected = isResultExpected;

        if (consumeAppJumpBypassTokenIfNeeded()) {{
            return false;
        }}

        if (interceptQuietProfileIfNeeded()) {{"""
    if hook in text:
        text = text.replace(hook, hook_insert, 1)

    auto_hook = (
        "        if (interceptAutomatedPackageIfNeeded()) {\n"
        "            // If the app is currently being automated, we should warn the user about it.\n"
        "            return true;\n"
        "        }\n\n"
        "        if (interceptDistractingPackageIfNeeded()) {"
    )
    auto_insert = """        if (interceptAutomatedPackageIfNeeded()) {
            // If the app is currently being automated, we should warn the user about it.
            return true;
        }

        if (interceptUserAppJumpIfNeeded()) {
            return true;
        }

        if (interceptDistractingPackageIfNeeded()) {"""
    if auto_hook in text:
        text = text.replace(auto_hook, auto_insert, 1)

    old_sender = (
        "    private IntentSender createIntentSenderForOriginalIntent(int callingUid, int flags,\n"
        "            int displayId) {\n"
        "        ActivityOptions activityOptions = deferCrossProfileAppsAnimationIfNecessary();"
    )
    new_sender = (
        "    private IntentSender createIntentSenderForOriginalIntent(int callingUid, int flags,\n"
        "            int displayId) {\n"
        "        return createIntentSenderForIntent(mIntent, callingUid, flags, displayId);\n"
        "    }\n\n"
        "    private IntentSender createIntentSenderForIntent(Intent intent, int callingUid, int flags,\n"
        "            int displayId) {\n"
        "        ActivityOptions activityOptions = deferCrossProfileAppsAnimationIfNecessary();"
    )
    if old_sender in text:
        text = text.replace(old_sender, new_sender, 1)
        text = text.replace(
            "                new Intent[] { mIntent }, new String[] { mResolvedType },",
            "                new Intent[] { intent }, new String[] { mResolvedType },",
            1,
        )

    methods = Path(__file__).resolve().parent / "appjump_interceptor_methods.java.snippet"
    if not methods.is_file():
        raise SystemExit(f"missing {methods}")
    snippet = methods.read_text(encoding="utf-8")
    anchor = "    private boolean hasCrossProfileAnimation() {"
    if anchor not in text:
        raise SystemExit(f"{path}: methods anchor missing")
    text = text.replace(anchor, snippet + "\n" + anchor, 1)

    should_needle = "    private boolean shouldInterceptUserAppJump() {\n        if (mCallingPackage == null"
    should_insert = """    private boolean shouldInterceptUserAppJump() {
        if (Settings.Secure.getIntForUser(mServiceContext.getContentResolver(),
                Settings.Secure.APP_JUMP_PROMPT_ENABLED, 1, mUserId) == 0) {
            return false;
        }
        if (mCallingPackage == null"""
    if should_needle in text:
        text = text.replace(should_needle, should_insert, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[appjump] patched {path} ({MARKER})")


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: patch_activity_start_interceptor_voltage.py <ActivityStartInterceptor.java>")
        return 1
    patch(Path(sys.argv[1]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
