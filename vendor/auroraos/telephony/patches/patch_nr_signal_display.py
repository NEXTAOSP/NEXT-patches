#!/usr/bin/env python3
"""Nubia-like 5G NR bar thresholds, gated by Settings.System aurora_nr_signal_display.

MARKER: AuroraOS: nr signal display
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: nr signal display"

OLD = """        int ssRsrpLevel = SignalStrength.INVALID;
        int ssRsrqLevel = SignalStrength.INVALID;
        int ssSinrLevel = SignalStrength.INVALID;
"""

NEW = f"""        // {MARKER}
        // AOSP/carrier default GREAT is -65 dBm. Nubia-class bars: -105/-95/-85/-75.
        try {{
            android.content.Context app = android.app.ActivityThread.currentApplication();
            if (app != null && android.provider.Settings.System.getInt(
                    app.getContentResolver(), "aurora_nr_signal_display", 1) == 1) {{
                mParametersUseForLevel = USE_SSRSRP;
                mSsRsrpThresholds = new int[] {{-105, -95, -85, -75}};
            }}
        }} catch (Throwable ignored) {{
        }}
        int ssRsrpLevel = SignalStrength.INVALID;
        int ssRsrqLevel = SignalStrength.INVALID;
        int ssSinrLevel = SignalStrength.INVALID;
"""


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit("usage: patch_nr_signal_display.py <SOURCE_DIR>")
    path = Path(sys.argv[1]) / "frameworks/base/telephony/java/android/telephony/CellSignalStrengthNr.java"
    if not path.is_file():
        print(f"[nr-signal] skip missing {path}")
        return
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[nr-signal] already patched {path}")
        return
    if OLD not in text:
        raise SystemExit(f"[nr-signal] updateLevel anchor missing: {path}")
    path.write_text(text.replace(OLD, NEW, 1), encoding="utf-8")
    print(f"[nr-signal] patched {path}")


if __name__ == "__main__":
    main()
