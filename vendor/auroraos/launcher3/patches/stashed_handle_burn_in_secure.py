#!/usr/bin/env python3
"""Wire gesture nav handle burn-in to Settings.Secure pulse_stashed_handle_burn_in_* keys."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "pulse_stashed_handle_burn_in_enabled"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma] {path.name}: burn-in secure keys already present")
        return

    if "import android.provider.Settings;" not in text:
        text = text.replace(
            "import android.os.Looper;\n",
            "import android.os.Looper;\nimport android.provider.Settings;\n",
            1,
        )

    old_fields = """    private boolean mBurnInProtectionEnabled;
    private long mBurnInShiftIntervalMs;
    private final LauncherPrefChangeListener mBurnInPrefListener;"""

    new_fields = f"""    private static final String BURN_IN_ENABLED_KEY = "{MARKER}";
    private static final String BURN_IN_INTERVAL_KEY = "pulse_stashed_handle_burn_in_interval_sec";

    private boolean mBurnInProtectionEnabled;
    private long mBurnInShiftIntervalMs;
    private final SettingsCache.OnChangeListener mBurnInSettingsListener;"""

    if old_fields not in text:
        raise SystemExit(f"{path.name}: burn-in field anchor not found")

    text = text.replace(old_fields, new_fields, 1)

    old_ctor_listener = """        mBurnInPrefListener = key -> {
            if (LauncherPrefs.NAVBAR_BURN_IN_PROTECTION.getSharedPrefKey().equals(key)) {
                mBurnInProtectionEnabled = mPrefs.get(LauncherPrefs.NAVBAR_BURN_IN_PROTECTION);
                if (mBurnInProtectionEnabled) {
                    startBurnInTimer();
                } else {
                    stopBurnInTimer();
                    mTranslationXForBurnIn = 0;
                    mTranslationYForBurnIn = 0;
                    updateTranslationY();
                }
            } else if (LauncherPrefs.NAVBAR_BURN_IN_INTERVAL.getSharedPrefKey().equals(key)) {
                mBurnInShiftIntervalMs = mPrefs.get(LauncherPrefs.NAVBAR_BURN_IN_INTERVAL) * 1000L;
                if (mBurnInProtectionEnabled) {
                    stopBurnInTimer();
                    startBurnInTimer();
                }
            }
        };"""

    new_ctor_listener = """        mBurnInSettingsListener = uri -> {
            reloadBurnInSettings();
            if (mBurnInProtectionEnabled) {
                stopBurnInTimer();
                startBurnInTimer();
            } else {
                stopBurnInTimer();
                mTranslationXForBurnIn = 0;
                mTranslationYForBurnIn = 0;
                updateTranslationY();
            }
        };"""

    if old_ctor_listener not in text:
        raise SystemExit(f"{path.name}: burn-in listener anchor not found")

    text = text.replace(old_ctor_listener, new_ctor_listener, 1)

    text = text.replace(
        "        mBurnInProtectionEnabled = mPrefs.get(LauncherPrefs.NAVBAR_BURN_IN_PROTECTION);\n"
        "        mBurnInShiftIntervalMs = mPrefs.get(LauncherPrefs.NAVBAR_BURN_IN_INTERVAL) * 1000L;\n",
        "        reloadBurnInSettings();\n",
        1,
    )

    old_init_tail = """        startBurnInTimer();
        mPrefs.addListener(mBurnInPrefListener,
                LauncherPrefs.NAVBAR_BURN_IN_PROTECTION, LauncherPrefs.NAVBAR_BURN_IN_INTERVAL);
    }"""

    new_init_tail = """        startBurnInTimer();
        SettingsCache settingsCache = SettingsCache.INSTANCE.get(mActivity);
        settingsCache.register(Settings.Secure.getUriFor(BURN_IN_ENABLED_KEY),
                mBurnInSettingsListener);
        settingsCache.register(Settings.Secure.getUriFor(BURN_IN_INTERVAL_KEY),
                mBurnInSettingsListener);
    }"""

    if old_init_tail not in text:
        raise SystemExit(f"{path.name}: init listener anchor not found")

    text = text.replace(old_init_tail, new_init_tail, 1)

    old_destroy = """        mPrefs.removeListener(mBurnInPrefListener,
                LauncherPrefs.NAVBAR_BURN_IN_PROTECTION, LauncherPrefs.NAVBAR_BURN_IN_INTERVAL);
        stopBurnInTimer();
    }"""

    new_destroy = """        SettingsCache settingsCache = SettingsCache.INSTANCE.get(mActivity);
        settingsCache.unregister(Settings.Secure.getUriFor(BURN_IN_ENABLED_KEY),
                mBurnInSettingsListener);
        settingsCache.unregister(Settings.Secure.getUriFor(BURN_IN_INTERVAL_KEY),
                mBurnInSettingsListener);
        stopBurnInTimer();
    }"""

    if old_destroy not in text:
        raise SystemExit(f"{path.name}: destroy listener anchor not found")

    text = text.replace(old_destroy, new_destroy, 1)

    insert_before = "    private void startBurnInTimer() {"
    helper = """
    private void reloadBurnInSettings() {
        mBurnInProtectionEnabled = Settings.Secure.getInt(
                mActivity.getContentResolver(), BURN_IN_ENABLED_KEY, 0) == 1;
        mBurnInShiftIntervalMs = Settings.Secure.getInt(
                mActivity.getContentResolver(), BURN_IN_INTERVAL_KEY, 60) * 1000L;
    }

"""
    if insert_before not in text:
        raise SystemExit(f"{path.name}: startBurnInTimer anchor not found")
    text = text.replace(insert_before, helper + insert_before, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[plasma] patched {path.name} (Secure burn-in keys)")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <StashedHandleViewController.java>")
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
