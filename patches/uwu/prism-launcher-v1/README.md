# Prism Launcher Customization (`system.launcher.v1`)

Declarative, orthogonal home-screen customization surface for Prism Engine (`system/launcher.json`), validated by reproducing the **Smartisan OS Launcher** (Classic 12-Grid / 20-Grid Textured Beveled Plates & Frosted Wallpaper Mode, referenced against `RANH-F/Smartisan-original-launcher`) with **zero hardcoded theme branches** in Launcher3 or Prism.

## Orthogonal Primitives
- `grid`: `columns`, `rows`, `hotseatColumns`, `edgeToEdge`, `cellGapDp`, `pageIndicatorStyle`, `multiPlateOverview`.
- `backdrop`: `wallpaper`, `frosted_wallpaper` (API 31+ `RenderEffect` blur), `solid`, `gradient`, `procedural_linen`, `procedural_wood`.
- `cellFrame`: `none`, `flat_grid`, `beveled_plate` (1px dark groove + 1px light bevel highlight + radial `recessLighting` dome/vignette), `card_tile`, strict cell-clipped `pressedOverlayColor`.
- `dock`: `flush_plate`, `frosted_bar`, `floating_pill`, `transparent`, `heightDp`, `hideQsb`, `showLabels`, full-width horizontal beveled top divider.
- `icons`: `sizeDp`, `verticalBias`, directional `dropShadow` with battery-safe `sensorTiltEnabled` (`PrismTiltShadowTracker` via `Sensor.TYPE_GRAVITY`), `label` typography/shadow/visibility.
- `badge`: `numbered_circle` (crimson circle + white outer ring + centered tabular notification count) or `dot`.
- `folder`: `shelf_plaque` (ceramic rounded cabinet with horizontal shelf dividers separating preview rows), `glass_square`, `circle`.
- `motion`: `plate_slide`, `cube_3d`, `glass_depth`, spring damping/stiffness.

## Safe-Mode & Fallback
When `/data/system/prism/safe_mode.flag` exists or `system/launcher.json` is absent/malformed, `PrismLauncherTheme` returns `null` and Launcher3 renders stock AOSP grids, Hotseat, badges, and folder icons with zero side effects.
