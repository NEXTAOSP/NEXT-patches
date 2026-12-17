# Prism Launcher Host-Guest Surface Runtime (`launcher.host.v1` · Route C)

Turns AuroraAOSP Launcher3 into a **headless capability host + Quickstep gesture shell** that embeds any independent-process Guest Desktop via Android's **`SurfaceControlViewHost`** and a language-agnostic **AIDL Capability Bridge**.

## Why Route C?
- **Any language, any UI/render engine**: Guests can be written in Jetpack Compose, Android Canvas, Flutter, C++/Vulkan/OpenGL, Godot, or WebView—as long as they implement `IPrismGuestSurfaceService` and return a `SurfaceControlViewHost.SurfacePackage`.
- **Zero-copy cross-process compositing**: `SurfaceView.setChildSurfacePackage(...)` composites the Guest's surface directly into Launcher3's window while Quickstep swipe-up gestures, Recents, and system navigation remain 100% owned by Launcher3.
- **Unbreakable crash & ANR isolation**: `IBinder.DeathRecipient` + attach-timeout watchdog + 3-crash circuit breaker immediately restore stock Launcher3 `Workspace` + `Hotseat` on Guest crash/OOM/hang without freezing the home screen or navigation gestures.
- **Safe-mode escape hatch**: `/data/system/prism/safe_mode.flag` unconditionally disables Guest binding.

## Contents
- `launcher3-prism-host-guest-v1.patch`: Full 10-file Launcher3 patch (4 AIDL contracts + `PrismAppInfo` + `PrismHostConfig` + `PrismLauncherHostBridge` + `PrismGuestViewportController` + `Launcher.java` + `Android.bp`).
- `guest-smartisan-sample/`: Standalone reference Guest Service (`android:process=":prism_guest"`) rendering a Smartisan OS 12/20-grid desktop over `IPrismLauncherHost`.
- `themes/smartisan-guest-host/system/launcher_host.json`: Declarative Host binding config.
- `test_host_guest_simulation.py`: 14 automated contract, bridge, crash-watchdog, timeout, circuit-breaker, and safe-mode tests.
