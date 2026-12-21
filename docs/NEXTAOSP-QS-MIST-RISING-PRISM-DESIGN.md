# NEXTAOSP Quick Settings Architecture: MistOS 17 + RisingOS AxQsMixedGrid Widgets + Prism

## 1. Overview

This design integrates three subsystems into **NEXTAOSP (VoltageOS 17 / Android 17)** without conflicting view hierarchies:

1. **MistOS 17 / Axion Compose QS Base** (`Project-Mist-OS/frameworks_base_qpr2@17.0` + `Project-Mist-OS/packages_apps_Mistify@17.0`):
   - Serves as the single Jetpack Compose QS host (`qs/panels/ui/compose/Ax*.kt` & `Ios*.kt`).
   - Provides dual-mode switching (`ax_qs_style`: Android 17 stock vs custom), `AxQsMixedGrid` live drag/resize (`1x1` / `2x1` / `4x1`), Together/Separate panel mode, `AxExtendedBrightness` full-screen frosted backdrop, `AxQsImageFill` (`ShaderBrush` + auto contrast), 5 live-switching `MediaSeekBarStyle`s, and `LightShaders` (`CosStatusGlow` / `CosMediaRipple`).
2. **RisingOS QS Widgets (Compose Rewrite in `AxQsMixedGrid`)** (`RisingOS-Revived/android_frameworks_base@sixteen`):
   - Replaces legacy `QsControlsView` (`FrameLayout` + `ViewPager` + XML) with native Compose widget controls (`RisingQsWidgetsMixedGrid.kt`) registered as first-class `AxQsMixedGrid` items.
   - Supports drag-reordering, dynamic spans (`1x1`, `2x1`, `2x2`, `4x1`, `4x2`), optional `HorizontalPager` + dot indicator inside a shared slot, OmniJaws weather, connectivity matrix, mini media card (reusing MistOS 5-style seekbars), quick access bar, and memory cleaner.
3. **Prism Engine & Studio Unification** (`NEXTAOSP/platform_vendor_auroraos_prism-engine` + `prism-studio`):
   - `org.prismengine.qs.AuroraQsContract` (`prism-core`) is the single source of truth for all `ax_qs_*`, `aurora_qs_widgets_*`, and `aurora_qs_prism_*` keys.
   - `PrismQsSurfaceBridge.kt` bridges `AuroraQsContract.Config` + `PrismThemePublication` + `SystemGlassSpec` into Compose modifiers (`prismQsSurface`, `prismRecoilSpring`, active/inactive corner morphing, directional rim glow, and MistOS image-fill inheritance).
   - `QsStudioActivity` (`org.auroraaosp.action.QS_STUDIO`) provides WYSIWYG live preview and preset switching.

---

## 2. Upstream Reference Pins

| Upstream Repo | Branch | Key Paths |
| :--- | :--- | :--- |
| `Project-Mist-OS/frameworks_base_qpr2` | `17.0` | `packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/{Ax*,Ios*}.kt`, `qs/composefragment/{EdgeSweep,LightShaders}*`, media seekbars |
| `Project-Mist-OS/packages_apps_Mistify` | `17.0` | `res/xml/mist_settings_{quick_settings,panel_customisations}.xml`, `QsImageCropDialog.java`, `PanelCustomisations.java` |
| `RisingOS-Revived/android_frameworks_base` | `sixteen` | `packages/SystemUI/src/com/android/systemui/qs/QsControlsView.java`, `QsControlsPageIndicator.java`, `TileUtils.java` |

---

## 3. Staged Patch Pipeline (`patches/nextaosp/qs/`)

1. `01-mist-ax-qs-core/`: MistOS 17 `Ax*` / `Ios*` Compose QS grid, header, sliders, and dual-mode switch.
2. `02-mist-media-shaders-blur/`: `AxQsImageFill`, `AxExtendedBrightness` full-screen blur, 5 `MediaSeekBarStyle`s, and `LightShaders`.
3. `03-rising-compose-widgets-mixedgrid/`: `RisingQsWidgetsMixedGrid.kt` + `AxQsControls` registration patch.
4. `04-prism-qs-binding/`: `PrismQsSurfaceBridge.kt` + `AxTile` / `AxQsSliderControl` / `AxExtendedBrightness` Prism modifier hooks.
5. `05-settings-qs-studio-entry/`: Settings / Powerhub entry launching `AuroraQsContract.ACTION_QS_STUDIO` + `QsImageCropDialog` picker.

---

## 4. Prism Studio Manifest & Entry Wiring

In `platform_vendor_auroraos_prism-studio`:
1. Declare `QsStudioActivity` in `prism-studio/src/main/AndroidManifest.xml`:
```xml
<activity
    android:name=".QsStudioActivity"
    android:exported="true"
    android:label="控制中心工坊"
    android:launchMode="singleTop">
    <intent-filter>
        <action android:name="org.auroraaosp.action.QS_STUDIO" />
        <category android:name="android.intent.category.DEFAULT" />
    </intent-filter>
</activity>
```
2. Add a banner action next to `lockscreenStudioAction` in `StudioActivity.kt`:
```kotlin
val qsStudioAction = PrismNode.Action(
    NodeLabel("qs-studio", "控制中心工坊 · QS Studio", "MistOS 17 面板、RisingOS 混合网格小组件与 Prism 液态玻璃", "⊞"),
    {
        runCatching {
            context.startActivity(AuroraQsContract.createStudioIntent())
        }
    },
    liveTile = LiveTileMeta(TileSpan.Banner),
)
```
