#!/usr/bin/env python3
"""Force InstallerX-Revived to use Shizuku (org.auroraos.privexec).

Preinstalling under /system/app sets FLAG_SYSTEM. Upstream then:
  1. defaults Authorizer.None
  2. shows "running as system package manager"

AuroraAOSP preinstalls only so the APK is present; installs go through
shell-uid privexec, not PMS installer identity.
MARKER: AuroraOS: force Shizuku authorizer
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: force Shizuku authorizer"

CAP_OLD = """    override val isSystemApp: Boolean by lazy {
        try {
            context.applicationInfo.flags.hasFlag(ApplicationInfo.FLAG_SYSTEM)
        } catch (_: Exception) {
            false
        }
    }"""

CAP_NEW = """    // AuroraOS: force Shizuku authorizer
    // Preinstalled under /system/app (FLAG_SYSTEM) but must not claim
    // Authorizer.None / "system package manager". Use org.auroraos.privexec.
    override val isSystemApp: Boolean
        get() = false"""

REPO_OLD = """            authorizer = Authorizer.fromValueOrDefault(
                prefs[AppDataStore.AUTHORIZER] ?: if (capabilityProvider.isSystemApp) Authorizer.None.value else Authorizer.Shizuku.value
            ),"""

REPO_NEW = """            // AuroraOS: force Shizuku authorizer (privexec). Never Authorizer.None.
            authorizer = Authorizer.fromValueOrDefault(
                run {
                    val v = prefs[AppDataStore.AUTHORIZER] ?: Authorizer.Shizuku.value
                    if (v == Authorizer.None.value) Authorizer.Shizuku.value else v
                }
            ),"""


def patch_file(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[installerx] already patched {path}")
        return
    if old not in text:
        raise SystemExit(f"[installerx] anchor missing in {path}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[installerx] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_installerx_force_shizuku.py <InstallerX-Revived root>")
    root = Path(sys.argv[1])
    cap = root / "app/src/main/java/com/rosan/installer/data/device/provider/DeviceCapabilityProviderImpl.kt"
    repo = root / "app/src/main/java/com/rosan/installer/data/settings/repository/AppSettingsRepositoryImpl.kt"
    patch_file(cap, CAP_OLD, CAP_NEW)
    patch_file(repo, REPO_OLD, REPO_NEW)


if __name__ == "__main__":
    main()
