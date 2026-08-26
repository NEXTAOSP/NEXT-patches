# PlasmaAOSP boot animation selector (Evolution-X compatible)

Uses `persist.sys.bootanimation_style` (0–13) and ships preset zips under
`/product/media/`. Custom zips live at `/data/misc/bootanim/bootanimation.zip`.

## Build

1. `bash vendor/plasmaos/bootanimation/fetch-bootanimations.sh` — seeds `prebuilts/`
2. Replace placeholders in `prebuilts/*.zip` with real animations (optional)
3. Run `apply-plasma-system.sh` — patches `BootAnimation.cpp` and syncs product files

## Settings UI

- **Lunaris → Themes → Boot animation**
- **PlasmaAOSP → Appearance → Boot animation**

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
