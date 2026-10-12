#!/usr/bin/env python3
"""Voltage Updater: uncrypt /data zips before rebooting to recovery.

MARKER: AuroraOS: local zip uncrypt
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: local zip uncrypt"

OLD = """    private void installPackage(File update, String downloadId) {
        try {
            android.os.RecoverySystem.installPackage(mContext, update);
        } catch (IOException e) {
            Log.e(TAG, "Could not install update", e);
            mUpdaterController.getActualUpdate(downloadId)
                    .setStatus(UpdateStatus.INSTALLATION_FAILED);
            mUpdaterController.notifyUpdateChange(downloadId);
        }
    }
"""

NEW = """    private void installPackage(File update, String downloadId) {
        try {
            // """ + MARKER + """
            String path = update.getCanonicalPath();
            if (path.startsWith("/data/")) {
                SystemProperties.set("persist.sys.recovery_update", "true");
                android.os.RecoverySystem.processPackage(mContext, update, null);
                android.os.RecoverySystem.installPackage(mContext, update, true);
            } else {
                android.os.RecoverySystem.installPackage(mContext, update);
            }
        } catch (IOException e) {
            Log.e(TAG, "Could not install update", e);
            mUpdaterController.getActualUpdate(downloadId)
                    .setStatus(UpdateStatus.INSTALLATION_FAILED);
            mUpdaterController.notifyUpdateChange(downloadId);
        }
    }
"""


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit("usage: patch_updater_uncrypt.py <UpdateInstaller.java>")
    path = Path(sys.argv[1])
    if not path.is_file():
        print(f"[local-flash] skip missing {path}")
        return
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[local-flash] already patched {path}")
        return
    if OLD not in text:
        raise SystemExit(f"[local-flash] UpdateInstaller.installPackage anchor missing: {path}")
    path.write_text(text.replace(OLD, NEW, 1), encoding="utf-8")
    print(f"[local-flash] patched {path}")


if __name__ == "__main__":
    main()
