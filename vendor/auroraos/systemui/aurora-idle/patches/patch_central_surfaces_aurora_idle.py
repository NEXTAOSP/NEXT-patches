#!/usr/bin/env python3
"""AuroraOS: hook PlasmaIdleManager into CentralSurfaces goingToSleep/wakingUp."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: plasma idle manager"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma-idle] CentralSurfaces already patched")
        return

    imp_settings = "import android.provider.Settings;"
    if imp_settings not in text:
        if "import android.os.UserHandle;" in text:
            text = text.replace(
                "import android.os.UserHandle;",
                "import android.os.UserHandle;\n" + imp_settings,
                1,
            )
        elif "import android.os.PowerManager;" in text:
            text = text.replace(
                "import android.os.PowerManager;",
                "import android.os.PowerManager;\n" + imp_settings,
                1,
            )
        else:
            print("[plasma-idle] WARN: Settings import anchor missing")

    imp = "import com.android.systemui.plasma.PlasmaIdleManager;"
    if imp not in text:
        anchor = "import com.android.systemui.statusbar.phone."
        if anchor in text:
            text = text.replace(anchor, imp + "\n" + anchor, 1)
        else:
            print("[plasma-idle] skip: import anchor missing")
            return

    sleep_anchor = (
        "            DejankUtils.stopDetectingBlockingIpcs(tag);\n"
        "        }\n\n"
        "        @Override\n"
        "        public void onStartedWakingUp() {"
    )
    if sleep_anchor not in text:
        print("[plasma-idle] skip: sleep hook anchor missing")
        return

    sleep_insert = f"""            DejankUtils.stopDetectingBlockingIpcs(tag);
            // {MARKER}
            if (Settings.Secure.getInt(mContext.getContentResolver(),
                    Settings.Secure.IDLE_MANAGER, 1) == 1) {{
                PlasmaIdleManager.initManager(mContext);
                PlasmaIdleManager mgr = PlasmaIdleManager.getInstance();
                if (mgr != null && !mgr.isRunning()) {{
                    mgr.executeManager();
                }}
            }}
        }}

        @Override
        public void onStartedWakingUp() {{"""

    text = text.replace(sleep_anchor, sleep_insert, 1)

    wake_anchor = (
        "            mBurnInProtectionController.startShiftTimer();\n"
        "        }\n"
        "    };"
    )
    if wake_anchor in text:
        wake_insert = f"""            mBurnInProtectionController.startShiftTimer();
            // {MARKER}
            PlasmaIdleManager mgr = PlasmaIdleManager.getInstance();
            if (mgr != null) {{
                mgr.haltManager();
            }}
        }}
    }};"""
        text = text.replace(wake_anchor, wake_insert, 1)
    else:
        print("[plasma-idle] WARN: wake hook anchor missing")

    path.write_text(text, encoding="utf-8")
    print(f"[plasma-idle] patched {path}")


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: patch_central_surfaces_aurora_idle.py <CentralSurfacesImpl.java>")
        return 1
    patch(Path(sys.argv[1]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
