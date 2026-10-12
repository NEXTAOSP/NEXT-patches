# InstallerX-Revived (GPL-3) for AuroraPrivexec

Official [InstallerX-Revived](https://github.com/wxxsfxyzm/InstallerX-Revived) talks to
`moe.shizuku.privileged.api`. Plasma ROM uses `org.auroraos.privexec`.

Do **not** preinstall the GitHub release APK; it will not bind.

LICENSE for this fork lives beside this file. Full source is cloned to
`$HOME/src/InstallerX-Revived` (`/mnt/data` is too full for the git tree).

Shipped APK: `vendor/auroraos/privexec/prebuilt/InstallerX.apk`
(`applicationId` `com.rosan.installer.x.revived`, kept so users can
sideload official InstallerX-Revived updates). After building, run
`bash scripts/apply-aurora-privexec.sh` so `InstallerXRevived` is in
`PRODUCT_PACKAGES`. Privexec default-grants this package (user can revoke).

The build script strips `ACTION_INSTALL_PACKAGE` / `UNINSTALL_PACKAGE` /
`CONFIRM_*` from the manifest. A system preinstall that also handles
`INSTALL_PACKAGE` makes `PackageManagerService.getRequiredInstallerLPr()`
abort (`There must be exactly one installer`) and the phone sticks on the
boot animation. Opening an APK still uses `VIEW` / `SEND`.

It also forces Shizuku (`org.auroraos.privexec`) as the authorizer.
Upstream treats `/system/app` + `FLAG_SYSTEM` as "running as the system
package manager" (`Authorizer.None`). Plasma only preinstalls the APK;
installs go through privexec.

## Build

```bash
bash scripts/build-aurora-installerx.sh
```

The script:

- `includeBuild $HOME/src/miuix` (no GitHub Packages PAT)
- Overlay SDK at `$HOME/android-sdk-plasma` so AGP does not write into a
  full `/mnt/data` tree (`$HOME/Android/Sdk` is often a symlink there)
- Downloads `build-tools_r36_linux.zip` from `dl.google.com` (AGP 9.3 minimum)

Optional PAT if you skip includeBuild:

```bash
GITHUB_ACTOR=youruser GITHUB_TOKEN=ghp_… bash scripts/build-aurora-installerx.sh
```
