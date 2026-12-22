# NEXTAOSP AxSandbox Integration (`patches/nextaosp/axsandbox/`)

Full Android 17 port of **AxionOS Sandbox** (App Lock, App Hide / Hide from Launcher, Sandbox Isolation, GID & NetworkPolicy enforcement, Settings Spoofing, Hidden Notifications, and V2 Chunked Streaming Encrypted Vault) with **Prism UI Engine** adaptation.

## Repositories

| Repo | Target Path | Branch | Role |
| :--- | :--- | :--- | :--- |
| `NEXTAOSP/vendor_axion_sandbox` | `vendor/axion/sandbox` | `17` | `ax_sandbox/common` (`AxSandboxManager`), `ax_sandbox/server` (`AxSandboxService`, `AppLockService`, `AppHideService`, `SandboxIsolationService`, `SettingsSpoofService`), `ax_sandbox/shared` (`SandboxSecurityManager` + Prism auth screens) |
| `NEXTAOSP/packages_apps_AxSandbox` | `packages/apps/AxSandbox` | `17` | Privileged `AxSandbox` app (`system_ext`, Prism UI, V2 chunked vault, EN/ZH-CN) |

## Usage

```bash
# 1. Dry-run verify all anchors on your NEXTAOSP (VoltageOS 17) tree
./scripts/apply-nextaosp-axsandbox.sh --root /path/to/nextaosp --dry-run

# 2. Clone/sync repos if missing, stage new AIDL/SystemUI files, and wire manifest + vendor/voltage + frameworks/base
./scripts/apply-nextaosp-axsandbox.sh --root /path/to/nextaosp --sync-repos --apply

# 3. Verify all staged files & hooks
./scripts/apply-nextaosp-axsandbox.sh --root /path/to/nextaosp --verify
```

## Conflict-Free Design with NEXTAOSP / VoltageOS 17

- **ComputerEngine**: Uses `axSandbox*` prefixed helpers so VoltageOS's existing `HideAppListCache`, `VoltageAppSpoofCache`, and `custom_rom_hide` remain intact.
- **SettingsProvider**: Evaluates `axSandboxGetSpoofedValue(...)` cleanly alongside VoltageOS's `voltageOverrideForQuery(...)` and `HideDeveloperStatusUtils`.
- **ProcessList & NetworkPolicyManagerService**: Strips non-`INET` restricted GIDs at process start, enforces `GID_INET` blocking dynamically via `NetworkPolicyManagerService` (`setSandboxNetworkRestrictedPackages`), and composes `sandboxIsolation` with VoltageOS's `voltageIsolated` and `EnvHideInternal`.
- **SystemUI**: Binds `AxAppLockerHelper` into `SystemUICoreStartableModule.kt` and `provideAxSandboxManager` into `FrameworkServicesModule.java`, redacting locked-app notifications and gating CustomTile clicks.
