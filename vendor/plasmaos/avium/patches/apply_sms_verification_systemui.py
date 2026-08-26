#!/usr/bin/env python3
"""Extract SMS verification codes from notifications and broadcast to AviumUseful."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: AviumSMS"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-avium-sms] patched {path}")


def patch_framework_manifest(source: Path) -> None:
    path = source / "frameworks/base/core/res/AndroidManifest.xml"
    text = read(path)
    broadcast = '    <protected-broadcast android:name="org.avium.action.VERIFICATION_CODE_RECEIVED" />\n'
    if "org.avium.action.VERIFICATION_CODE_RECEIVED" in text:
        print(f"[artistos-avium-sms] skip {path.name} (already has protected broadcast)")
        return
    anchor = "    <protected-broadcast android:name=\"android.intent.action.MEDIA_RESOURCE_GRANTED\" />\n"
    if anchor not in text:
        anchor = "    <protected-broadcast android:name=\"android.intent.action.MEDIA_BUTTON\" />\n"
    if anchor not in text:
        raise SystemExit(f"{path}: protected-broadcast anchor missing")
    write(path, text.replace(anchor, anchor + broadcast, 1))


def patch_notification_listener(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/"
        "NotificationListener.java"
    )
    text = read(path)
    if MARKER in text:
        print(f"[artistos-avium-sms] skip {path.name} (already patched)")
        return

    imports = """import android.content.Intent;
import android.os.Bundle;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
"""
    if "import android.content.Intent;" not in text:
        text = text.replace("import android.content.Context;\n", "import android.content.Context;\n" + imports, 1)

    anchor = "    private static final String EXTHM_USEFUL_PACKAGE = \"org.exthm.exthmuseful\";\n"
    block = anchor + f"""
    // {MARKER}
    private static final String ACTION_VERIFICATION_CODE_RECEIVED =
            "org.avium.action.VERIFICATION_CODE_RECEIVED";
    private static final String EXTRA_VERIFICATION_CODE = "code";
    private static final Pattern SMS_CODE_PATTERN = Pattern.compile(
            "(?:验证码|校验码|动态码|verification\\\\s*code|otp|code)[:：\\\\s]*([0-9]{{4,8}})",
            Pattern.CASE_INSENSITIVE);
"""
    if anchor not in text:
        raise SystemExit(f"{path}: EXTHM_USEFUL_PACKAGE anchor missing")
    text = text.replace(anchor, block, 1)

    anchor = "        if (sbn != null && EXTHM_USEFUL_PACKAGE.equals(sbn.getPackageName())) {\n            return;\n        }\n"
    insert = anchor + """
        if (sbn != null) {
            maybeDispatchVerificationCode(sbn);
        }
"""
    if anchor not in text:
        raise SystemExit(f"{path}: onNotificationPosted filter anchor missing")
    text = text.replace(anchor, insert, 1)

    anchor = "    private static Ranking getRankingOrTemporaryStandIn(RankingMap rankingMap, String key) {"
    helper = f"""
    private void maybeDispatchVerificationCode(StatusBarNotification sbn) {{
        if (sbn == null || sbn.getNotification() == null) {{
            return;
        }}
        CharSequence text = sbn.getNotification().extras.getCharSequence(
                android.app.Notification.EXTRA_TEXT);
        if (TextUtils.isEmpty(text)) {{
            text = sbn.getNotification().extras.getCharSequence(
                    android.app.Notification.EXTRA_BIG_TEXT);
        }}
        if (TextUtils.isEmpty(text)) {{
            text = sbn.getNotification().extras.getCharSequence(
                    android.app.Notification.EXTRA_TITLE);
        }}
        if (TextUtils.isEmpty(text)) {{
            return;
        }}
        Matcher matcher = SMS_CODE_PATTERN.matcher(text.toString());
        if (!matcher.find()) {{
            return;
        }}
        String code = matcher.group(1);
        if (TextUtils.isEmpty(code)) {{
            return;
        }}
        Intent intent = new Intent(ACTION_VERIFICATION_CODE_RECEIVED);
        intent.putExtra(EXTRA_VERIFICATION_CODE, code);
        intent.addFlags(Intent.FLAG_RECEIVER_INCLUDE_BACKGROUND);
        mContext.sendBroadcastAsUser(intent, UserHandle.SYSTEM); // {MARKER}
    }}

"""
    text = text.replace(anchor, helper + anchor, 1)
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")
    patch_framework_manifest(source)
    patch_notification_listener(source)
    print("[artistos-avium-sms] done")


if __name__ == "__main__":
    main()
