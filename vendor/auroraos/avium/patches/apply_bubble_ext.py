#!/usr/bin/env python3
"""Copy BubbleExt and hook Voltage BubbleController (idempotent)."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MARKER = "AuroraOS: AviumBubbleExt"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-avium-bubble] patched {path}")


def copy_bubble_ext(source: Path) -> None:
    src = ROOT / "snippets" / "BubbleExt.java"
    dst = (
        source
        / "frameworks/base/libs/WindowManager/Shell/src/com/android/wm/shell/bubbles"
        / "BubbleExt.java"
    )
    if not src.is_file():
        raise SystemExit(f"missing {src}")
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)
    print(f"[artistos-avium-bubble] -> {dst}")


def patch_bubble_controller(source: Path) -> None:
    path = (
        source
        / "frameworks/base/libs/WindowManager/Shell/src/com/android/wm/shell/bubbles"
        / "BubbleController.java"
    )
    text = read(path)
    if MARKER in text and "showOrUpdateAppBubble(String packageName)" in text:
        print(f"[artistos-avium-bubble] skip {path.name} (already patched)")
        return

    field_anchor = "    private final BubbleShellCommandHandler mBubbleShellCommandHandler;\n"
    field = (
        "    private final BubbleShellCommandHandler mBubbleShellCommandHandler;\n"
        f"    private BubbleExt mAviumBubbleExt; // {MARKER}\n"
    )
    if field_anchor not in text:
        raise SystemExit(f"{path}: BubbleShellCommandHandler field missing")
    if "mAviumBubbleExt" not in text:
        text = text.replace(field_anchor, field, 1)

    init_anchor = "        mBubbleData.setCurrentUserId(mCurrentUserId);\n"
    init = (
        "        mBubbleData.setCurrentUserId(mCurrentUserId);\n"
        f"        // {MARKER}\n"
        "        if (mAviumBubbleExt == null) {\n"
        "            mAviumBubbleExt = new BubbleExt(mContext, this);\n"
        "            mAviumBubbleExt.onInit();\n"
        "        }\n"
    )
    if init_anchor not in text:
        raise SystemExit(f"{path}: onInit setCurrentUserId anchor missing")
    if "mAviumBubbleExt = new BubbleExt" not in text:
        text = text.replace(init_anchor, init, 1)

    method = f"""
    /** AviumSystemUIEX broadcasts org.avium.LAUNCH_BUBBLE with package_name. {MARKER} */
    public void showOrUpdateAppBubble(String packageName) {{
        mMainExecutor.execute(() -> {{
            UserHandle user = UserHandle.of(ActivityManager.getCurrentUser());
            Intent launchIntent = mContext.getPackageManager()
                    .getLaunchIntentForPackage(packageName);
            if (launchIntent == null) {{
                return;
            }}
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                    | Intent.FLAG_ACTIVITY_NEW_DOCUMENT);
            PendingIntent pi = PendingIntent.getActivityAsUser(
                    mContext,
                    packageName.hashCode(),
                    launchIntent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT,
                    null,
                    user);
            String key = Bubble.getAppBubbleKeyForApp(packageName, user);
            Bubble existing = mBubbleData.getBubbleInStackWithKey(key);
            if (existing != null) {{
                if (isStackExpanded()) {{
                    mBubbleData.setSelectedBubble(existing);
                }} else {{
                    mBubbleData.setSelectedBubbleAndExpandStack(existing);
                }}
                return;
            }}
            Bubble bubble = Bubble.createAppBubble(pi, user);
            bubble.setShouldAutoExpand(true);
            inflateAndAdd(bubble, true /* suppressFlyout */, false /* showInShade */);
        }});
    }}

"""
    on_init = "    protected void onInit() {"
    if "showOrUpdateAppBubble(String packageName)" not in text:
        if on_init not in text:
            raise SystemExit(f"{path}: onInit method anchor missing")
        text = text.replace(on_init, method + on_init, 1)

    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")
    copy_bubble_ext(source)
    patch_bubble_controller(source)
    print("[artistos-avium-bubble] done")


if __name__ == "__main__":
    main()
