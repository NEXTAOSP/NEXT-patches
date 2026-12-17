# Prism Status Bar Customization (`system.statusbar.v1`)

Declarative, orthogonal status bar customization surface for Prism Engine (`system/statusbar.json`), verified against two extreme reference themes (**Smartisan OS** and **Windows 10 Mobile**).

## Design Principles (100% Faithful to Prism)
- **Zero theme-name branches** in Prism or SystemUI. Both Smartisan OS and Windows 10 Mobile are driven purely by declarative JSON geometry, typography, and slot topology.
- **Orthogonal parametric primitives**:
  - `surface`: height (`18..56dp`), start/end/top/bottom padding, solid/gradient/transparent/glass mode, bottom hairline border.
  - `layout`: 3-zone slot routing (`startSlots`, `centerSlots`, `endSlots`) across `clock`, `carrier`, `notifications`, `network_traffic`, `system_icons`, `battery`, with automatic center punch-hole cutout collision policy (`shift_start` / `shift_end` / `allow_overlap`) and independent `battery` vs `statusIcons` separation.
  - `clock`: font size/weight, letter spacing, tabular numbers (`tnum`), casing, chip pill/border.
  - `battery`: parametric Jetpack Compose Canvas renderer (`horizontal`, `vertical`, `circle`, `ring`, `text_only`, `hidden`), arbitrary `cornerRadiusDp` (including `0dp`), stroke/inset/cap geometry, `solid`/`segmented` fill, `percentMode` (`hidden`/`inside`/`start`/`end`), `chargingGlyph` (`bolt_inside`/`plug_inside`), low/charging/powerSave colors.
  - `signal`: parametric Drawable (`bars`/`dots`/`wedge`), count (`3..6`), bar width/gap/corner radius, `inactiveStyle` (`dimmed`/`outlined`/`dot_baseline`/`hidden`), RAT position.
  - `wifi`: parametric Drawable (`arcs`/`sector`), arc count (`3..5`), stroke width, `butt`/`round` stroke cap.
  - `carrier` / `networkTraffic` / `notifications`: declarative visibility, sizing, spacing, and tinting.
- **Safe-mode & fallback guarantee**: When `system/statusbar.json` is absent, malformed, or `/data/system/prism/safe_mode.flag` is present, SystemUI restores exact native AOSP layout, drawables, and `UnifiedBattery` with zero residual state.

## Contents
- `frameworks-base-prism-statusbar.patch`: SystemUI implementation (`PrismSystemTheme.kt`, `PrismStatusBarController.kt`, `PrismStatusBarDrawables.kt`, `PrismParametricBattery.kt`, `status_bar.xml`, `PhoneStatusBarView*`, `MobileIconBinder.kt`, `WifiViewBinder.kt`, `UnifiedBattery.kt`).
- `themes/smartisan-os-statusbar/`: Extreme theme #1 — Smartisan OS.
- `themes/win10-mobile-statusbar/`: Extreme theme #2 — Windows 10 Mobile.
- `build_and_simulate.py`: Reproducible `.prism` pack builder, PackContract validator, topology/cutout/collision simulator, and 3x visual renderer (18+ automated assertions).
