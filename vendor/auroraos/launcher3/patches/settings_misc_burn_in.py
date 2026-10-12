#!/usr/bin/env python3
"""Sync launcher misc burn-in toggles with Settings.Secure."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: nav handle burn-in secure settings"
IMPORT = "import com.android.launcher3.settings.NavHandleBurnInPreferenceHelper;"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma] {path.name}: burn-in misc helper already present")
        return

    if IMPORT not in text:
        text = text.replace(
            "import com.android.launcher3.util.SettingsCache;\n",
            "import com.android.launcher3.util.SettingsCache;\n"
            + IMPORT + "\n",
            1,
        )

    anchor = "            if (getActivity() != null && !TextUtils.isEmpty(getPreferenceScreen().getTitle())) {\n"
    insert = f"""            NavHandleBurnInPreferenceHelper.bind(getContext(), getPreferenceScreen());
            // {MARKER}

"""
    if anchor not in text:
        raise SystemExit(f"{path.name}: onCreatePreferences anchor not found")
    text = text.replace(anchor, insert + anchor, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[plasma] patched {path.name} (misc burn-in secure sync)")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SettingsMisc.java>")
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
