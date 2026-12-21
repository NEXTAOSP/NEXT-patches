# NEXTAOSP QS Modular Patch Staging (`patches/nextaosp/qs/`)

This directory holds the modular Quick Settings integration for NEXTAOSP (VoltageOS 17):
- **MistOS 17 Compose QS** (`Ax*` / `Ios*`, `AxQsImageFill`, `AxExtendedBrightness`, 5-style media seekbars, `LightShaders`)
- **RisingOS QS Widgets** rewritten in Compose as first-class `AxQsMixedGrid` controls
- **Prism Surface & Motion Binding** consuming `org.prismengine.qs.AuroraQsContract`

## Stage Order

1. `01-mist-ax-qs-core/` — MistOS 17 core Compose QS patches for `frameworks/base`
2. `02-mist-media-shaders-blur/` — MistOS 17 image fill, extended brightness blur, media seekbar styles & COS shaders
3. `03-rising-compose-widgets-mixedgrid/` — `RisingQsWidgetsMixedGrid.kt` (staged directly into SystemUI) + grid wiring patch
4. `04-prism-qs-binding/` — `PrismQsSurfaceBridge.kt` (staged directly into SystemUI) + Prism modifier hooks
5. `05-settings-qs-studio-entry/` — Settings / Powerhub entry launching `org.auroraaosp.action.QS_STUDIO`

## Usage

```bash
# 1. Fetch pinned upstream reference trees (MistOS 17 + RisingOS Revived)
./scripts/fetch-mist-rising-qs-sources.sh

# 2. Dry-run verify against your VoltageOS 17 source tree
./scripts/apply-nextaosp-qs.sh --root /path/to/voltage17 --dry-run

# 3. Stage Compose sources and apply patches
./scripts/apply-nextaosp-qs.sh --root /path/to/voltage17 --apply
```
