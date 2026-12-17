# NEXTAOSP Keybox Suite: Community Auto-Update, Native `keystore2` Post-Processor, and Local Duck RKP

Date: 2026-12-17
Target Baseline: VoltageOS 6.4 (Android 17) / NEXTAOSP

All three tracks coexist cleanly without deleting or breaking each other:
1. **Community Keybox Auto-Fetch & Scheduled Revocation Auto-Update** (`0001`, `0002`) — kept intact for devices without RKP support or users needing RSA/community fallback.
2. **Native `keystore2` Rust Certificate Post-Processor (`CertProcessorService`)** (`0003a`–`0003d`, `0004`, `0005`) — upgrades VoltageOS 6.4's Java-only TrickyStore to intercept both Java and Native `keystore2` attestation calls, with broken-TEE software fallback and RKP timing side-channel protection.
3. **Local Device RKP Keybox Generation (Duck RKP)** (`0005`, `0006`) — generates per-device RKP keyboxes locally via standard AOSP `IRemotelyProvisionedComponent` (AIDL V1), automatically pausing community auto-overwrites while enabled.

## One-Command Apply

After applying `patches/nextaosp/env-hide/`:
```bash
bash scripts/apply-nextaosp-keybox-suite.sh <aosp_root>
```

## Patch Set (`patches/nextaosp/keybox/`)

| Patch | Target Repo | Purpose |
|---|---|---|
| `0001-frameworks-base-keybox-auto-update-service.patch` | `frameworks/base` | Adds `KeyboxAutoUpdateController` in `system_server` + 6 `Settings.Secure` keys/validators for scheduled Google CRL revocation check and failover community fetch (`Yurikey → Evoker → KOWX712 → Custom URL`). |
| `0002-powerhub-community-keybox-and-auto-update-ui.patch` | `packages/apps/Powerhub` | Adds `KeyboxCommunityFetcher` and Powerhub UI for one-tap community fetch, auto-check toggle, interval/source pickers, and custom HTTPS URL. |
| `0003a`–`0003d` (`system/security`) | `system/security` | Cherry-picks the 4 Evolution-X/crDroid `keystore2` commits (`a5b42a39`, `0cd9c26f`, `e0143814`, `0630f98d`): `IKeystoreCertificatePostProcessor` fallback, KeyMint error preservation, RKP timing side-channel fix, and broken-TEE software-fallback keys. |
| `0004-sepolicy-trickystore-cert-processor.patch` | `device/voltage/sepolicy` | Defines `trickystore_cert_processor_service` in `service.te`, `service_contexts`, `system_server.te`, and grants `keystore` `service_manager find`. |
| `0005-frameworks-base-certprocessor-and-duck-rkp-wiring.patch` | `frameworks/base` | Wires `":android.security.postprocessor-java-source"` in `Android.bp`, exposes `getDuckRkpState` / `setDuckRkpEnabled` / `provisionDuckRkp` on `IActivityManager`, registers `CertProcessorService` and `DuckRkpManager` in `AxSpoofManagerService`, adds `DuckRkpNative` AIDL-fallback stub, and coordinates Duck RKP with `KeyboxAutoUpdateController`. |
| `0006-powerhub-duck-rkp-local-keybox-ui.patch` | `packages/apps/Powerhub` | Adds Local Device RKP (`Duck RKP`) switch, status line, and on-demand generate/refresh row to `IntegritySpoofFragment` (EN + `zh`). |

## Verification Status

- **Verified**: All patches passed `git apply --check` cleanly in sequence against upstream VoltageOS 17 + existing NEXTAOSP `env-hide` patches; all 12 pinned Evolution-X/crDroid Java sources (`d3ccb6a8c8`) are SHA-256 verified by `scripts/apply-nextaosp-keybox-suite.sh`.
- **Not Yet Verified**: Full AOSP build (`m`) and on-device runtime attestation / RKP provisioning test.
