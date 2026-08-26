# PlasmaOS built-in root (ReSukiSU)

- Kernel: ReSukiSU
- Manager: **`com.android.settings.manager`** (system-like name, **no launcher icon**)
- Open only from **Settings → System → Root**
- Also: `ksud` + `libadbroot` for ADB root

## Prepare Manager APK

```bash
bash scripts/fetch-resukisu-prebuilt.sh
bash scripts/prepare-plasma-resukisu-manager.sh
SOURCE_DIR=$PWD/source bash scripts/apply-plasma-sukisu.sh
```

See `docs/features/20260822-sukisu-builtin-root.md`.
