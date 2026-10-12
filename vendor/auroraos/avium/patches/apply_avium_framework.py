#!/usr/bin/env python3
"""Apply AviumUI framework hooks (Settings keys, sensor disable, etc.)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: AviumUI"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-avium-fw] patched {path}")


def _restore_status_bar_clock_seconds(text: str) -> str:
    """Undo an older patch that inserted lyric settings into Settings.System."""
    wrong_block = (
        "        /**\n"
        "         * Whether to show seconds next to clock in status bar\n"
        "         * 0 - hide (default)\n"
        "         * 1 - show\n"
        "         * @hide\n"
        "         */\n"
        "        /**\n"
        "         * Show lyric in status bar when playing music.\n"
        "         * 0 = disabled, 1 = enabled\n"
        f"         * // {MARKER}\n"
        "         * @hide\n"
        "         */\n"
        "        public static final String STATUS_BAR_SHOW_LYRIC = \"status_bar_show_lyric\";\n\n"
        "        public static final String STATUS_BAR_CLOCK_SECONDS = \"status_bar_clock_seconds\";\n"
    )
    correct_block = (
        "        /**\n"
        "         * Whether to show seconds next to clock in status bar\n"
        "         * 0 - hide (default)\n"
        "         * 1 - show\n"
        "         * @hide\n"
        "         */\n"
        "        public static final String STATUS_BAR_CLOCK_SECONDS = \"status_bar_clock_seconds\";\n"
    )
    if wrong_block in text:
        text = text.replace(wrong_block, correct_block, 1)
        print("[artistos-avium-fw] restored Settings.System.STATUS_BAR_CLOCK_SECONDS")
    return text


def patch_settings_secure(source: Path) -> None:
    path = source / "frameworks/base/core/java/android/provider/Settings.java"
    text = read(path)
    text = _restore_status_bar_clock_seconds(text)

    secure_marker = (
        "        @Readable\n"
        "        public static final String STATUS_BAR_SHOW_LYRIC = \"status_bar_show_lyric\";\n"
    )
    if secure_marker in text:
        if text != read(path):
            write(path, text)
        else:
            print(f"[artistos-avium-fw] skip {path.name} (already patched)")
        return

    anchor = (
        "        @Readable\n"
        "        public static final String CONTEXTUAL_SEARCH_PACKAGE = "
        "\"contextual_search_package\";\n\n"
        "        /**\n"
        "         * Integer property which determines whether advanced protection is on or not.\n"
    )
    block = (
        "        @Readable\n"
        "        public static final String CONTEXTUAL_SEARCH_PACKAGE = "
        "\"contextual_search_package\";\n\n"
        "        /**\n"
        "         * Show lyric in status bar when playing music\n"
        "         * <ul>\n"
        "         *    <li> 0 = disabled </li>\n"
        "         *    <li> 1 = enabled </li>\n"
        "         * </ul>\n"
        f"         * // {MARKER}\n"
        "         *\n"
        "         * @hide\n"
        "         */\n"
        "        @Readable\n"
        "        public static final String STATUS_BAR_SHOW_LYRIC = \"status_bar_show_lyric\";\n\n"
        "        /**\n"
        "         * Integer property which determines whether advanced protection is on or not.\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: Secure CONTEXTUAL_SEARCH_PACKAGE anchor missing")
    write(path, text.replace(anchor, block, 1))


def patch_settings_popup(source: Path) -> None:
    path = source / "frameworks/base/core/java/android/provider/Settings.java"
    text = read(path)
    if "POP_UP_KEEP_MUTE_IN_MINI" in text:
        print(f"[artistos-avium-fw] skip {path.name} popup keys (already patched)")
        return

    anchor = (
        "        @Readable\n"
        "        public static final String PEAK_REFRESH_RATE = \"peak_refresh_rate\";\n\n"
        "        /**\n"
        "         * Control lock behavior on fold\n"
    )
    block = (
        "        @Readable\n"
        "        public static final String PEAK_REFRESH_RATE = \"peak_refresh_rate\";\n\n"
        f"        // {MARKER}: Pop-Up / mini-window settings\n"
        "        /** @hide */\n"
        "        public static final String POP_UP_KEEP_MUTE_IN_MINI = \"pop_up_keep_mute_in_mini\";\n"
        "        /** @hide */\n"
        "        public static final String POP_UP_SINGLE_TAP_ACTION = \"pop_up_single_tap_action\";\n"
        "        /** @hide */\n"
        "        public static final String POP_UP_DOUBLE_TAP_ACTION = \"pop_up_double_tap_action\";\n"
        "        /** @hide */\n"
        "        public static final String POP_UP_NOTIFICATION_JUMP_PORTRAIT = "
        "\"pop_up_notification_jump_portrait\";\n"
        "        /** @hide */\n"
        "        public static final String POP_UP_NOTIFICATION_JUMP_LANDSCAPE = "
        "\"pop_up_notification_jump_landscape\";\n"
        "        /** @hide */\n"
        "        public static final String POP_UP_NOTIFICATION_BLACKLIST = "
        "\"pop_up_notification_blacklist\";\n\n"
        "        /**\n"
        "         * Control lock behavior on fold\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: PEAK_REFRESH_RATE anchor missing")
    write(path, text.replace(anchor, block, 1))


def patch_settings_avium_aod(source: Path) -> None:
    path = source / "frameworks/base/core/java/android/provider/Settings.java"
    text = read(path)
    if "AVIUM_AOD_SCHEDULE_ENABLED" in text:
        print(f"[artistos-avium-fw] skip {path.name} Avium AOD keys (already patched)")
        return
    anchor = (
        "        @Readable\n"
        "        public static final String DOZE_ALWAYS_ON = \"doze_always_on\";\n\n"
        "        /**\n"
        "         * Indicates whether doze should briefly show AOD when the screen turns off.\n"
    )
    block = (
        "        @Readable\n"
        "        public static final String DOZE_ALWAYS_ON = \"doze_always_on\";\n\n"
        f"        // {MARKER}: Alive / Flyme-like AOD schedule + shake-to-show\n"
        "        /** @hide */\n"
        "        @Readable\n"
        "        public static final String AVIUM_AOD_SCHEDULE_ENABLED = "
        "\"avium_aod_schedule_enabled\";\n"
        "        /** @hide */\n"
        "        @Readable\n"
        "        public static final String AVIUM_AOD_SCHEDULE_START_TIME = "
        "\"avium_aod_schedule_start_time\";\n"
        "        /** @hide */\n"
        "        @Readable\n"
        "        public static final String AVIUM_AOD_SCHEDULE_END_TIME = "
        "\"avium_aod_schedule_end_time\";\n"
        "        /** @hide */\n"
        "        @Readable\n"
        "        public static final String AVIUM_AOD_SHAKE_ENABLED = "
        "\"avium_aod_shake_enabled\";\n\n"
        "        /**\n"
        "         * Indicates whether ambient wallpaper is visible with AOD.\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: DOZE_ALWAYS_ON anchor missing for Avium AOD keys")
    write(path, text.replace(anchor, block, 1))


def patch_atms(source: Path) -> None:
    path = source / (
        "frameworks/base/services/core/java/com/android/server/wm/ActivityTaskManagerService.java"
    )
    text = read(path)
    if "EXTHM_SENSOR_APP" in text:
        print(f"[artistos-avium-fw] skip {path.name} (already patched)")
        return

    imports = """import android.content.Intent;
import android.os.SystemProperties;
import android.os.UserHandle;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

"""
    if "import android.content.Intent;" not in text:
        anchor = "import android.content.Context;\n"
        text = text.replace(anchor, anchor + imports, 1)

    anchor = "    private static final String TAG = TAG_WITH_CLASS_NAME ? \"ActivityTaskManagerService\" : TAG_ATM;\n"
    fields = f"""    // {MARKER}: disable sensors for selected apps on launch
    private static final String EXTHM_SENSOR_APP = "persist.avium.disablesensor.apps";
    private static final String EXTHM_DISABLE_CAST = "org.exthm.action.ISAPPOPENING";
    private String mLastCheckedPackageName = "";
    private static final String TAG2 = "DISABLESENSOR";

"""
    if anchor not in text:
        raise SystemExit(f"{path}: ATMS TAG anchor missing")
    text = text.replace(anchor, fields + anchor, 1)

    anchor = "\n}\n"
    methods = f"""
    // {MARKER}: disable sensors for selected apps on launch
    public void checkAppIsOpening(String packageName) {{
        if (packageName == null || packageName.equals(mLastCheckedPackageName)) {{
            return;
        }}
        mLastCheckedPackageName = packageName;
        if (!SystemProperties.getBoolean("persist.avium.disablesensor", false)) {{
            return;
        }}
        String appsToDisable = SystemProperties.get(EXTHM_SENSOR_APP, "");
        Set<String> appSet = new HashSet<>(Arrays.asList(appsToDisable.split(",")));
        if (appSet.contains(packageName)) {{
            sendSensorDisable();
        }}
    }}

    private void sendSensorDisable() {{
        Intent intent = new Intent(EXTHM_DISABLE_CAST);
        intent.putExtra("state", 1);
        mContext.sendBroadcastAsUser(intent, UserHandle.ALL);
        Slog.d(TAG2, "isappopening");
    }}
"""
    if not text.rstrip().endswith("}"):
        raise SystemExit(f"{path}: closing brace anchor missing")
    text = text[: text.rfind("\n}")] + methods + "\n}\n"
    write(path, text)


def patch_root_window_container(source: Path) -> None:
    path = source / (
        "frameworks/base/services/core/java/com/android/server/wm/RootWindowContainer.java"
    )
    text = read(path)
    if "checkAppIsOpening" in text:
        print(f"[artistos-avium-fw] skip {path.name} (already patched)")
        return

    # Voltage 17: sendSleepTransition() no longer takes DisplayContent.
    anchors = (
        "        return result;\n    }\n\n    void sendSleepTransition(final DisplayContent display) {",
        "        return result;\n    }\n\n    void sendSleepTransition() {",
    )
    anchor = next((a for a in anchors if a in text), None)
    if anchor is None:
        raise SystemExit(f"{path}: RootWindowContainer anchor missing")
    sleep_sig = (
        "void sendSleepTransition(final DisplayContent display) {"
        if "DisplayContent" in anchor
        else "void sendSleepTransition() {"
    )
    block = f"""        // {MARKER}: disable sensors for selected apps on launch
        final ActivityRecord next = getTopResumedActivity();
        if (next != null) {{
            mService.checkAppIsOpening(next.packageName);
        }}

        return result;
    }}

    {sleep_sig}"""
    write(path, text.replace(anchor, block, 1))
    print(f"[artistos-avium-fw] patched {path.name} checkAppIsOpening hook")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")

    def _step(name, fn):
        try:
            fn(source)
        except SystemExit as exc:
            print(f"[artistos-avium-fw] WARN {name}: {exc}")

    _step("settings secure", patch_settings_secure)
    _step("settings avium aod", patch_settings_avium_aod)
    _step("settings popup", patch_settings_popup)
    _step("atms", patch_atms)
    _step("root window container", patch_root_window_container)
    print("[artistos-avium-fw] apply_avium_framework.py done")


if __name__ == "__main__":
    main()
