#!/usr/bin/env python3
"""AuroraOS: make Plus/Powerhub SystemUI restart actually work.

VoltageUtils.restartSystemUi only used getRunningAppProcesses + killApplicationProcess,
which is a no-op for persistent SystemUI. Prefer IStatusBarService.restartSystemUI
(SystemUI self-kill) and keep AM kill as fallback.

Also redirect Powerhub dialogs to AuroraOsSystemUiUtils so Settings-only rebuilds
cover Plus without requiring a framework flash.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: SystemUI restart via IStatusBarService"


def patch_voltage_utils(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text and "bar.restartSystemUI()" in text:
        print(f"[systemui-restart] {path} already patched")
        return False

    old = '''    private static class RestartSystemUiTask extends AsyncTask<Void, Void, Void> {

        private final Context mContext;

        public RestartSystemUiTask(Context context) {
            super();
            mContext = context;
        }

        @Override
        protected Void doInBackground(Void... params) {
            try {
                final ActivityManager am = mContext.getSystemService(ActivityManager.class);
                final IActivityManager ams = ActivityManager.getService();
                for (ActivityManager.RunningAppProcessInfo app : am.getRunningAppProcesses()) {
                    if ("com.android.systemui".equals(app.processName)) {
                        ams.killApplicationProcess(app.processName, app.uid);
                        break;
                    }
                }
            } catch (RemoteException e) {
                // do nothing.
            }
            return null;
            }
        }
    }'''

    new = '''    private static class RestartSystemUiTask extends AsyncTask<Void, Void, Void> {

        private final Context mContext;

        public RestartSystemUiTask(Context context) {
            super();
            mContext = context;
        }

        @Override
        protected Void doInBackground(Void... params) {
            // ''' + MARKER + '''
            try {
                final IStatusBarService bar = IStatusBarService.Stub.asInterface(
                        ServiceManager.getService(Context.STATUS_BAR_SERVICE));
                if (bar != null) {
                    bar.restartSystemUI();
                }
            } catch (Throwable t) {
                Log.w(TAG, "IStatusBarService.restartSystemUI failed", t);
            }
            try {
                final ActivityManager am = mContext.getSystemService(ActivityManager.class);
                if (am == null) {
                    return null;
                }
                final IActivityManager ams = ActivityManager.getService();
                final List<ActivityManager.RunningAppProcessInfo> procs =
                        am.getRunningAppProcesses();
                if (procs == null) {
                    return null;
                }
                for (ActivityManager.RunningAppProcessInfo app : procs) {
                    if (app != null && SYSTEMUI_PACKAGE_NAME.equals(app.processName)) {
                        if (ams != null) {
                            try {
                                ams.killApplicationProcess(app.processName, app.uid);
                            } catch (RemoteException ignored) {
                            }
                        }
                        break;
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "killApplicationProcess SystemUI failed", t);
            }
            return null;
        }
    }
}'''

    if old not in text:
        # Try softer match on method body only (includes VoltageUtils class closer)
        pattern = re.compile(
            r"private static class RestartSystemUiTask extends AsyncTask<Void, Void, Void> \{.*?\n    \}\n\}",
            re.DOTALL,
        )
        if not pattern.search(text):
            raise SystemExit(f"RestartSystemUiTask anchor not found in {path}")
        text = pattern.sub(new.rstrip() + "\n", text, count=1)
    else:
        text = text.replace(old, new, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[systemui-restart] patched {path}")
    return True


def patch_powerhub_file(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    orig = text

    # Prefer AuroraOs dialog (Settings tree); keep VoltageUtils for other helpers.
    text = text.replace(
        "com.android.internal.util.voltage.VoltageUtils.showSystemUiRestartDialog(",
        "com.custom.settings.utils.AuroraOsSystemUiUtils.showRestartDialog(",
    )
    text = text.replace(
        "VoltageUtils.showSystemUiRestartDialog(",
        "com.custom.settings.utils.AuroraOsSystemUiUtils.showRestartDialog(",
    )

    if "com.custom.settings.utils.AuroraOsSystemUiUtils.showRestartDialog(" in text:
        # Drop unused VoltageUtils import only when no longer referenced
        if "VoltageUtils." not in text.replace(
            "com.custom.settings.utils.AuroraOsSystemUiUtils.showRestartDialog(", ""
        ):
            text = re.sub(
                r"^import com\.android\.internal\.util\.voltage\.VoltageUtils;\n",
                "",
                text,
                flags=re.MULTILINE,
            )
        if "import com.custom.settings.utils.AuroraOsSystemUiUtils;" not in text:
            # Insert after package imports block near other settings imports
            text = text.replace(
                "import com.android.settings.R;\n",
                "import com.android.settings.R;\n"
                "import com.custom.settings.utils.AuroraOsSystemUiUtils;\n",
                1,
            )

    if text == orig:
        print(f"[systemui-restart] {path.name} already routed")
        return False
    path.write_text(text, encoding="utf-8")
    print(f"[systemui-restart] routed {path}")
    return True


def main() -> int:
    if len(sys.argv) < 2:
        print(f"usage: {sys.argv[0]} SOURCE_DIR", file=sys.stderr)
        return 2
    source = Path(sys.argv[1])
    vu = source / "frameworks/base/core/java/com/android/internal/util/voltage/VoltageUtils.java"
    if not vu.is_file():
        raise SystemExit(f"missing {vu}")
    patch_voltage_utils(vu)

    powerhub = source / "packages/apps/Settings/Powerhub/src/com/power/hub/fragments"
    for name in (
        "LockScreenSettings.java",
        "LockScreenWeatherSettings.java",
        "QuickSettingsStyle.java",
        "Wallpaper.java",
    ):
        p = powerhub / name
        if p.is_file():
            patch_powerhub_file(p)
        else:
            print(f"[systemui-restart] skip missing {p}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
