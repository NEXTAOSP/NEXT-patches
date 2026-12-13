# Aurora KeyMapper v2 — System-Level Physical Key Customization Suite

**Date:** 2026-12-11  
**Target Branch:** `aurora-17.0`  
**Feature Branches:**
- `AuroraAOSP/platform_frameworks_base` → `feat/aurora-keymapper-v2`
- `AuroraAOSP/platform_packages_apps_Settings` → `feat/aurora-keymapper-v2`

---

## Architecture Overview

1. **Zero-Power System-Server Interception (`services/core/java/com/android/server/policy/AuroraKeyMapper.java`)**
   - Hooked directly inside `PhoneWindowManager.interceptKeyBeforeQueueing(KeyEvent, int)` (active screen-on and screen-off, zero AccessibilityService required).
   - **Live Key Recording**: When `Settings.Secure.aurora_keymap_recording == 1`, captures any physical/Bluetooth/HID/keyboard key event and broadcasts `org.auroraaosp.action.KEY_RECORDED` to Settings while suppressing default key behavior.
   - **Triggers & Gestures**:
     - Single key: `short`, `long`, `double`, `triple`, plus `repeatOnHold` with configurable `longPressMs`, `doubleTapMs`, and `repeatIntervalMs`.
     - Multi-key combos: simultaneous `chord` (e.g., `VOLUME_UP + VOLUME_DOWN`) and sequential `sequence` (key A → key B within `sequenceWindowMs`).
   - **Precision Constraints**: `screen` (`any`/`on`/`off`), `media` (`any`/`playing`/`not_playing`), `inCall` (`any`/`allow`/`block`), and foreground `pkgMode` (`any`/`include`/`exclude` + `packages[]`).
   - **Intercept Control**: Per-rule `consume` boolean (`true` = swallow key, `false` = pass-through while executing custom action).
   - **Macro Action Sequences**: Sequential `actions[]` with per-step `delayMs` supporting QS tile toggles, apps, app shortcuts, deep links, AI assistants, media/volume/brightness, 3-state alert slider (`ringer_cycle`), screenshot, lock screen, power menu, navigation, shade/QS expand, split/freeform, key injection, broadcast, parsed intent, and shell commands.

2. **SystemUI Visual Deformation, Staged Haptics & QS Executor (`packages/SystemUI/src/com/android/systemui/aurora/keymapper/`)**
   - `AuroraKeyFeedbackConfig.kt`: Parses `Settings.Secure.aurora_keymap` (`visual` & `haptics` sections, backward-compatible with v1).
   - `AuroraKeyFeedbackOverlay.kt`: Full-screen non-touchable `TYPE_DISPLAY_OVERLAY` with spring physics (`SpringAnimation`), auto-rotation across `Surface.ROTATION_0/90/180/270`, idle auto-detach, and 3 visual styles:
     - `bulge` (iOS-style physical concave edge indentation)
     - `prism` (Prism Liquid Glass AGSL optical refraction + specular rim)
     - `lightbar` (minimal breathing glow edge capsule)
   - `AuroraKeyHaptics.kt`: Linear-motor `VibrationEffect.Composition` waveforms (`click`, `heavy_click`, `double_tick`, `soft_damp`, `tick`, `none`) with independent `down`, `up`, `trigger` stages and per-rule override JSON.
   - `AuroraKeyActionExecutor.kt`: Executes delegated SystemUI actions (`qs_tile` via `QSHost`, `shortcut` via `LauncherApps`, `screenshot`, `expand_notifications`, `expand_qs`, `ringer_banner`).
   - `AuroraKeyFeedbackStartable.kt`: `CoreStartable` wired via `SystemUICoreStartableModule.kt`.

3. **Unified Settings Hub & 3-State Alert Slider QS Tile (`platform_packages_apps_Settings`)**
   - `AuroraKeyMapperConfig.kt`: Schema v2 codec, v1 backward compatibility, and JSON export/import.
   - `AuroraKeyMapperSettings.kt`: Master switch, rule list, live one-click key recorder wizard, condition picker, macro action builder (including system + 3rd-party QS tile picker and App Shortcuts picker), and SAF JSON export/import.
   - `AuroraKeyFeedbackLabFragment.kt`: Real-time visual & haptics tuning lab (live style switching, physical side & Y-axis calibration per key, bulge depth/length/damping sliders, staged waveform & intensity testers).
   - `AuroraAlertSliderTileService.kt`: Control Center 3-state Alert Slider tile (`Ring → Vibrate → Silent`).

---

## Wiring Patches

Apply the two minimal wiring patches on top of `feat/aurora-keymapper-v2` (or after merging the PRs):
- `patches/uwu/keymapper/0001-frameworks_base-keymapper-v2-wiring.patch`
- `patches/uwu/keymapper/0002-Settings-keymapper-v2-wiring.patch`
