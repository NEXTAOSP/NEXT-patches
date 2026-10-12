#!/usr/bin/env python3
"""Integrate uwuAOSP app jump prompt into clean Lunaris frameworks/base."""
from __future__ import annotations

import os
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SOURCE = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "source"
FB = SOURCE / "frameworks/base"
VENDOR = ROOT / "vendor/plasmaos/appjump"
UPSTREAM = VENDOR / "upstream/frameworks/base"
SNIPPETS = VENDOR / "snippets"
DIFFS = VENDOR / "diffs"


def remove_unused_symbols(root: Path) -> None:
    path = root / "core/res/res/values/uwu_symbols.xml"
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    cleaned = re.sub(
        r"\n\s*<java-symbol type=\"id\" name=\"freeform_popup_button\" />",
        "",
        text,
    )
    cleaned = re.sub(
        r"\n\s*<java-symbol type=\"string\" name=\"moment_launch_disabled\" />",
        "",
        cleaned,
    )
    if cleaned != text:
        path.write_text(cleaned, encoding="utf-8")
        print(f"[appjump] removed unused freeform_popup_button symbol from {path.relative_to(root)}")


def copy_tree() -> None:
    for src in UPSTREAM.rglob("*"):
        if not src.is_file():
            continue
        rel = src.relative_to(UPSTREAM)
        dst = FB / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        print(f"[appjump] -> {rel}")


def patch_file(path: Path, marker: str, insert: str, anchor: str) -> None:
    text = path.read_text(encoding="utf-8")
    if marker in text:
        print(f"[appjump] {path.name}: {marker} already present")
        return
    idx = text.find(anchor)
    if idx == -1:
        sys.exit(f"{path}: anchor not found: {anchor!r}")
    text = text[:idx] + insert + text[idx:]
    path.write_text(text, encoding="utf-8")
    print(f"[appjump] patched {path.name} ({marker})")


def patch_activity_task_manager() -> None:
    path = FB / "core/java/android/app/ActivityTaskManager.java"
    insert = """
    /** @hide */
    public static final int APP_JUMP_SOURCE_MODE_ASK = 0;

    /** @hide */
    public static final int APP_JUMP_SOURCE_MODE_ALLOW = 1;

    /** @hide */
    public static final int APP_JUMP_SOURCE_MODE_BLOCK = 2;

    /** @hide */
    public static final int APP_JUMP_PAIR_MODE_INHERIT = -1;

"""
    patch_file(path, "APP_JUMP_SOURCE_MODE_ASK", insert,
               "    private static int sMaxRecentTasks = -1;")


def patch_iactivity_task_manager() -> None:
    path = FB / "core/java/android/app/IActivityTaskManager.aidl"
    insert = """    void setAppJumpSourceMode(in String sourcePackage, int userId, int mode);
    int getAppJumpSourceMode(in String sourcePackage, int userId);
    void setAppJumpPairMode(in String sourcePackage, in String targetPackage, int userId, int mode);
    int getAppJumpPairMode(in String sourcePackage, in String targetPackage, int userId);
    void setAppJumpTargetMode(in String targetPackage, int userId, int mode);
    int getAppJumpTargetMode(in String targetPackage, int userId);
    void setAppJumpBlocked(in String sourcePackage, int userId, boolean blocked);
    boolean isAppJumpBlocked(in String sourcePackage, int userId);
    void setAppJumpTargetAllowed(in String targetPackage, int userId, boolean allowed);
    boolean isAppJumpTargetAllowed(in String targetPackage, int userId);
"""
    patch_file(path, "setAppJumpSourceMode", insert,
               "    void setActivityController(in IActivityController watcher, boolean imAMonkey);")


def patch_after(path: Path, marker: str, insert: str, anchor: str) -> None:
    text = path.read_text(encoding="utf-8")
    if marker in text:
        print(f"[appjump] {path.name}: {marker} already present")
        return
    idx = text.find(anchor)
    if idx == -1:
        sys.exit(f"{path}: anchor not found: {anchor!r}")
    end = idx + len(anchor)
    text = text[:end] + insert + text[end:]
    path.write_text(text, encoding="utf-8")
    print(f"[appjump] patched {path.name} after anchor ({marker})")


def patch_atms() -> None:
    path = FB / "services/core/java/com/android/server/wm/ActivityTaskManagerService.java"
    patch_file(path, "AppJumpBlockPolicy mAppJumpBlockPolicy",
               "    AppJumpBlockPolicy mAppJumpBlockPolicy;\n\n",
               "    AppWarnings mAppWarnings;")
    patch_after(
        path,
        "mAppJumpBlockPolicy = new AppJumpBlockPolicy();",
        "\n        mAppJumpBlockPolicy = new AppJumpBlockPolicy();",
        "        mAppWarnings = createAppWarnings(mUiContext, mH, mUiHandler, systemDir);",
    )

    methods = (SNIPPETS / "atms_appjump_methods.java.snippet").read_text(encoding="utf-8")
    patch_file(path, "enforceManageAppJumpCaller", methods,
               "    public boolean isControllerAMonkey() {")

    patch_file(path, "getAppJumpBlockPolicyLocked()",
               """
    AppJumpBlockPolicy getAppJumpBlockPolicyLocked() {
        return mAppJumpBlockPolicy;
    }

""",
               "    AppWarnings getAppWarningsLocked() {\n        return mAppWarnings;\n    }\n\n")


def patch_activity_starter() -> None:
    path = FB / "services/core/java/com/android/server/wm/ActivityStarter.java"
    text = path.read_text(encoding="utf-8")
    if "final boolean isResultExpected = resultRecord != null" in text:
        print("[appjump] ActivityStarter.java: isResultExpected already present")
    else:
        anchors = [
            (
                "        mInterceptor.setStates(userId, realCallingPid, realCallingUid, startFlags,\n"
                "                callingPackage,\n"
                "                callingFeatureId,\n"
                "                sourceDisplayId);"
            ),
            (
                "        mInterceptor.setStates(userId, realCallingPid, realCallingUid, startFlags,\n"
                "                callingPackage,\n"
                "                callingFeatureId);"
            ),
        ]
        inserted = False
        for anchor in anchors:
            if anchor in text:
                text = text.replace(
                    anchor,
                    "        final boolean isResultExpected = resultRecord != null;\n" + anchor,
                    1,
                )
                inserted = True
                break
        if not inserted:
            sys.exit("ActivityStarter.java: setStates anchor not found")
        path.write_text(text, encoding="utf-8")
        print("[appjump] patched ActivityStarter.java (isResultExpected)")

    text = path.read_text(encoding="utf-8")
    old_call = (
        "        if (mInterceptor.intercept(intent, rInfo, aInfo, resolvedType, inTask, inTaskFragment,\n"
        "                callingPid, callingUid, checkedOptions, suggestedLaunchDisplayArea,\n"
        "                request.componentSpecified)) {"
    )
    new_call = (
        "        if (mInterceptor.intercept(intent, rInfo, aInfo, resolvedType, inTask, inTaskFragment,\n"
        "                callingPid, callingUid, checkedOptions, suggestedLaunchDisplayArea,\n"
        "                isResultExpected,\n"
        "                request.componentSpecified)) {"
    )
    if old_call in text:
        text = text.replace(old_call, new_call, 1)
        path.write_text(text, encoding="utf-8")
        print("[appjump] patched ActivityStarter.java (intercept call)")
    elif "isResultExpected,\n                request.componentSpecified" in text:
        print("[appjump] ActivityStarter.java: intercept call already updated")
    else:
        sys.exit("ActivityStarter.java: intercept call anchor not found")


def apply_interceptor() -> None:
    target = FB / "services/core/java/com/android/server/wm/ActivityStartInterceptor.java"
    patch_script = VENDOR / "patches/patch_activity_start_interceptor_voltage.py"
    import subprocess
    subprocess.run(
        [sys.executable, str(patch_script), str(target)],
        check=True,
    )


def patch_activity_starter_blocked_toast() -> None:
    path = FB / "services/core/java/com/android/server/wm/ActivityStarter.java"
    text = path.read_text(encoding="utf-8")
    marker = "PlasmaOS: app jump blocked toast"
    if marker in text or "AuroraOS: app jump blocked toast" in text:
        print("[appjump] ActivityStarter.java: blocked toast already present")
        return
    anchor = (
        "            // The interception target shouldn't get any permission grants\n"
        "            // intended for the original destination\n"
        "            intentGrants = null;\n"
        "        }\n\n"
        "        if (abort) {"
    )
    if anchor not in text:
        # Voltage drift: toast is optional if intercept already sets abort.
        if "mAppJumpLaunchBlocked" in text or "mInterceptor.hasIntercepted()" in text:
            print(
                "[appjump] WARN: abort toast anchor missing; "
                "intercept already present — skip toast hook"
            )
            return
        sys.exit("ActivityStarter.java: abort anchor not found for app jump toast")
    insert = f"""            // The interception target shouldn't get any permission grants
            // intended for the original destination
            intentGrants = null;
        }}
        // {marker}
        if (mInterceptor.mAppJumpLaunchBlocked) {{
            abort = true;
            final String toastText = mInterceptor.mAppJumpBlockedMessage;
            if (toastText != null) {{
                UiThread.getHandler().post(() ->
                        Toast.makeText(mService.mContext, toastText, Toast.LENGTH_SHORT).show());
            }}
        }}

        if (abort) {{"""
    text = text.replace(anchor, insert, 1)
    if "import android.widget.Toast;" not in text:
        text = text.replace(
            "import android.util.Slog;",
            "import android.util.Slog;\nimport android.widget.Toast;",
            1,
        )
    path.write_text(text, encoding="utf-8")
    print("[appjump] patched ActivityStarter.java (blocked toast)")


def patch_manifest() -> None:
    path = FB / "core/res/AndroidManifest.xml"
    snippet = """
        <activity android:name="com.android.internal.app.AppJumpPromptActivity"
                  android:theme="@style/Theme.Dialog.Confirmation"
                  android:excludeFromRecents="true"
                  android:process=":ui"
                  android:exported="false">
        </activity>

"""
    patch_file(path, "com.android.internal.app.AppJumpPromptActivity", snippet,
               "        <activity android:name=\"com.android.internal.app.HarmfulAppWarningActivity\"")


def patch_settings_secure() -> None:
    path = FB / "core/java/android/provider/Settings.java"
    insert = """
        /**
         * Whether to show the app jump confirmation prompt when one app opens another.
         * @hide
         */
        public static final String APP_JUMP_PROMPT_ENABLED = "app_jump_prompt_enabled";

"""
    patch_file(path, "APP_JUMP_PROMPT_ENABLED", insert,
               '        /**\n         * Whether to show privacy indicator for media projection')


def main() -> None:
    if not FB.is_dir():
        sys.exit(f"frameworks/base not found: {FB}")
    remove_unused_symbols(UPSTREAM)
    copy_tree()
    remove_unused_symbols(FB)
    patch_settings_secure()
    patch_activity_task_manager()
    patch_iactivity_task_manager()
    patch_atms()
    patch_activity_starter()
    patch_activity_starter_blocked_toast()
    apply_interceptor()
    patch_manifest()
    print("[appjump] integrate complete")


if __name__ == "__main__":
    main()
