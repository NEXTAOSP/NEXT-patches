# InstallerX-Revived (GPL-3) for PlasmaPrivexec

Official [InstallerX-Revived](https://github.com/wxxsfxyzm/InstallerX-Revived) talks to
`moe.shizuku.privileged.api`. Plasma ROM uses `org.plasmaos.privexec`.

Do **not** preinstall the GitHub release APK; it will not bind.

LICENSE for this fork lives beside this file. Full source is cloned to
`$HOME/src/InstallerX-Revived` (`/mnt/data` is too full for the git tree).

Shipped APK: `vendor/plasmaos/privexec/prebuilt/InstallerX.apk`
(`applicationId` `com.rosan.installer.x.revived`). After building, run
`bash scripts/apply-plasma-privexec.sh` so `InstallerXRevived` is in
`PRODUCT_PACKAGES`.

## Build

```bash
bash scripts/build-plasma-installerx.sh
```

The script:

- `includeBuild $HOME/src/miuix` (no GitHub Packages PAT)
- Overlay SDK at `$HOME/android-sdk-plasma` so AGP does not write into a
  full `/mnt/data` tree (`$HOME/Android/Sdk` is often a symlink there)
- Downloads `build-tools_r36_linux.zip` from `dl.google.com` (AGP 9.3 minimum)

Optional PAT if you skip includeBuild:

```bash
GITHUB_ACTOR=youruser GITHUB_TOKEN=ghp_… bash scripts/build-plasma-installerx.sh
```
