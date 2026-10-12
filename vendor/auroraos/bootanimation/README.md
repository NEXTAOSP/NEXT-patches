# AuroraAOSP boot animation selector (Evolution-X compatible)

Uses `persist.sys.bootanimation_style` (0–13) and ships preset zips under
`/product/media/`. Custom zips live at `/data/misc/bootanim/bootanimation.zip`.

## Default animation (cerro)

**Default style 0** is `AuroraAOSP-bootanim/phone-z60u/bootanimation.zip` (`1116×2480`).

```bash
bash vendor/auroraos/bootanimation/fetch-bootanimations.sh
# apply-aurora-system.sh also copies it over Voltage vendor/voltage/bootanimation/*.zip
```

Docs: `docs/features/20261008-aurora-bootanim-z60u.md`.

## Generate alternate Plasma logos + bootanimation

GPU aurora from Shadertoy **XtGGRt** (nimitz Auroras) via ModernGL (optional; not the default):

```bash
bash scripts/generate-aurora-assets.sh setup
bash scripts/generate-aurora-assets.sh preview   # look at preview_frame.png
bash scripts/generate-aurora-assets.sh full      # → prebuilts/bootanimation_plasma.zip
bash scripts/generate-aurora-assets.sh default   # also overwrite bootanimation.zip
```

Shader: `shaders/XtGGRt_auroras.frag`  
Outputs: `generated/` (gitignored). Docs: `docs/features/20261004-plasma-asset-generator.md`.

## Build

1. `bash vendor/auroraos/bootanimation/fetch-bootanimations.sh` — seeds `prebuilts/` from phone-z60u
2. Optional: replace other `prebuilts/bootanimation_*.zip` style packs
3. Run `apply-aurora-system.sh` — overrides Voltage Soong zips + patches `BootAnimation.cpp`

## Settings UI

- **Lunaris → Themes → Boot animation**
- **AuroraAOSP → Appearance → Boot animation**

## ADB debug (keep for engineering builds)

```bash
# List styles and whether each zip exists
adb shell plasma-bootanim list

# Current style index
adb shell plasma-bootanim get

# Select preset (reboot required)
adb shell plasma-bootanim set 1

# Reset to Lunaris default
adb shell plasma-bootanim reset

# Install custom zip from device storage
adb push bootanimation.zip /sdcard/Download/bootanimation.zip
adb shell plasma-bootanim custom /sdcard/Download/bootanimation.zip

# Direct property (same as Evox)
adb shell setprop persist.sys.bootanimation_style 7
adb reboot
```

## Style index

| Index | File |
|------:|------|
| 0 | `bootanimation.zip` |
| 1 | `bootanimation_evo_reveal.zip` |
| … | … |
| 13 | `/data/misc/bootanim/bootanimation.zip` (custom) |
