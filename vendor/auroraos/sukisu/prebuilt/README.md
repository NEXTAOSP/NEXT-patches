# ReSukiSU prebuilts

| File | Role |
|------|------|
| `ksud` / `libadbroot.so` | ADB-root userspace — from `fetch-resukisu-prebuilt.sh` |
| `manager_version_code` | Official release `versionCode` for kernel `KSU_VERSION` alignment |
| `ReSukiSU-official.apk` | Optional reference copy of release APK (not installed into ROM) |
| `deprecated-builtin-manager/` | **Obsolete** renamed Manager artifacts — do not ship |

Official Manager: `com.resukisu.resukisu` (user installs from GitHub).

```bash
bash scripts/fetch-resukisu-prebuilt.sh
```

Legacy `prepare-aurora-resukisu-manager.sh` is deprecated (Plasma signature ≠ official ReSukiSU).
