#!/usr/bin/env python3
"""PlasmaOS: Settings.Secure keys for PlasmaIdleManager."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: idle manager secure keys"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text or "AuroraOS: idle manager secure keys" in text:
        print("[plasma-idle] Settings keys already present")
        return
    if 'public static final String IDLE_MANAGER = "idle_manager"' in text:
        print("[plasma-idle] Settings keys already present (IDLE_MANAGER)")
        return
    anchor = (
        "        /**\n"
        "         * Whether to show the app jump confirmation prompt when one app opens another.\n"
        "         * @hide\n"
        "         */\n"
        "        public static final String APP_JUMP_PROMPT_ENABLED"
    )
    if anchor not in text:
        print("[plasma-idle] skip: APP_JUMP anchor missing")
        return
    insert = f"""
        /**
         * {MARKER}
         * @hide
         */
        public static final String IDLE_MANAGER = "idle_manager";

        /** @hide */
        public static final String IDLE_MANAGER_APPS = "idle_manager_apps";

        /** @hide */
        public static final String IDLE_MANAGER_KILL_STATS = "idle_manager_kill_stats";

        /** @hide */
        public static final String IDLE_MANAGER_RESTORE_PENDING = "idle_manager_restore_pending";

        /** @hide */
        public static final String IDLE_MANAGER_SLEEP_MODE_TRIGGER = "idle_manager_sleep_mode_trigger";

        /**
         * Whether to show the app jump confirmation prompt when one app opens another.
         * @hide
         */
        public static final String """
    text = text.replace(anchor, insert + "APP_JUMP_PROMPT_ENABLED", 1)
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-idle] patched Settings.Secure keys in {path}")


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: patch_settings_idle_manager_keys.py <Settings.java>")
        return 1
    patch(Path(sys.argv[1]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
