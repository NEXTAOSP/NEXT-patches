#!/usr/bin/env python3
"""Integrate Artist/Avium desktop edge-swipe app index into Launcher3.

Supports Voltage and Rising/Axion Launcher3 trees (different onCreate /
createTouchControllers / apps-changed anchors).
"""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VENDOR_LAUNCHER = ROOT / "launcher3" / "src" / "org" / "avium" / "launcher"
VENDOR_RES = ROOT / "launcher3" / "res"
MARKER = "AuroraOS: AviumLauncherIndex"

# Icon-theme helpers are gated by other toggles; do not pull them in with edge-swipe.
SKIP_NAMES = {
    "IconThemeDebugHelper.kt",
    "IconThemeRefreshController.kt",
}


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-edge-swipe] patched {path}")


def sync_sources(source: Path) -> None:
    dst = source / "packages/apps/Launcher3/src/org/avium/launcher"
    if not VENDOR_LAUNCHER.is_dir():
        raise SystemExit(f"missing vendor launcher index sources: {VENDOR_LAUNCHER}")
    if dst.exists():
        shutil.rmtree(dst)

    def ignore(directory: str, names: list[str]) -> set[str]:
        skipped = set()
        for name in names:
            if name in SKIP_NAMES:
                skipped.add(name)
            if name == "folder":
                skipped.add(name)
            if name == "FolderDepthController.java":
                skipped.add(name)
            if name == "AviumRemoteAnimationTargetUtils.java":
                skipped.add(name)
        return skipped

    shutil.copytree(VENDOR_LAUNCHER, dst, ignore=ignore)
    print(f"[plasma-edge-swipe] synced -> {dst}")


def sync_strings(source: Path) -> None:
    """Ensure edge-swipe string resources exist (EN + zh-rCN)."""
    l3 = source / "packages/apps/Launcher3"
    en_src = VENDOR_RES / "values" / "aurora_edge_swipe_strings.xml"
    zh_src = VENDOR_RES / "values-zh-rCN" / "aurora_edge_swipe_strings.xml"
    for src, dest_dir in (
        (en_src, l3 / "res/values"),
        (zh_src, l3 / "res/values-zh-rCN"),
    ):
        if not src.is_file():
            raise SystemExit(f"missing {src}")
        dest_dir.mkdir(parents=True, exist_ok=True)
        dest = dest_dir / src.name
        shutil.copy2(src, dest)
        print(f"[plasma-edge-swipe] strings -> {dest}")


def patch_misc_preferences(source: Path) -> None:
    path = source / "packages/apps/Launcher3/res/xml/launcher_misc_preferences.xml"
    text = read(path)
    if "pref_edge_swipe_left_mode" in text:
        print("[plasma-edge-swipe] skip misc prefs (already present)")
        return

    snippet = f"""
    <!-- {MARKER} -->
    <PreferenceCategory
        android:key="pref_edge_swipe_category"
        android:title="@string/edge_swipe_category_title"
        launcher:iconSpaceReserved="false">

        <ListPreference
            android:key="pref_edge_swipe_left_mode"
            android:title="@string/edge_swipe_left_title"
            android:summary="@string/edge_swipe_left_summary"
            android:entries="@array/edge_swipe_mode_entries"
            android:entryValues="@array/edge_swipe_mode_values"
            android:defaultValue="default"
            android:persistent="true"
            launcher:iconSpaceReserved="false" />

        <ListPreference
            android:key="pref_edge_swipe_right_mode"
            android:title="@string/edge_swipe_right_title"
            android:summary="@string/edge_swipe_right_summary"
            android:entries="@array/edge_swipe_mode_entries"
            android:entryValues="@array/edge_swipe_mode_values"
            android:defaultValue="default"
            android:persistent="true"
            launcher:iconSpaceReserved="false" />
    </PreferenceCategory>

"""
    anchor = '    <com.android.launcher3.settings.preference.RestartPreference\n'
    if anchor not in text:
        marker = "</androidx.preference.PreferenceScreen>"
        if marker not in text:
            raise SystemExit(f"{path}: cannot find insert point for edge swipe prefs")
        text = text.replace(marker, snippet + marker, 1)
    else:
        text = text.replace(anchor, snippet + anchor, 1)
    write(path, text)


def patch_launcher_java(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/Launcher.java"
    text = read(path)
    if MARKER in text:
        print("[plasma-edge-swipe] skip Launcher.java (already patched)")
        return

    field_anchor = "    private WidgetPickerDataProvider mWidgetPickerDataProvider;\n"
    field_block = field_anchor + f"""
    // {MARKER}
    private org.avium.launcher.AppIndexController mAppIndexController;
    protected org.avium.launcher.EdgeSwipeController mEdgeSwipeController;
"""
    if field_anchor not in text:
        raise SystemExit(f"{path}: widget picker field anchor missing")
    text = text.replace(field_anchor, field_block, 1)

    init_block = f"""
    private void initAppIndexController() {{
        mAppIndexController = new org.avium.launcher.AppIndexController(this);
        mAppIndexController.init();
        mEdgeSwipeController = new org.avium.launcher.EdgeSwipeController(this);
        mEdgeSwipeController.setAppIndexController(mAppIndexController);
        mEdgeSwipeController.setupSystemGestureExclusion();
        mDragLayer.recreateControllers();
    }}
"""

    # Rising/Axion: onCreate ends with TestEventEmitter
    rising_on_create = (
        "        TestEventEmitter.sendEvent(TestEvent.LAUNCHER_ON_CREATE);\n"
        "    }\n"
    )
    voltage_on_create = (
        "        mStartupLatencyLogger.logEnd(LAUNCHER_LATENCY_STARTUP_ACTIVITY_ON_CREATE);\n"
        "    }\n"
    )

    if rising_on_create in text:
        text = text.replace(
            rising_on_create,
            "        TestEventEmitter.sendEvent(TestEvent.LAUNCHER_ON_CREATE);\n"
            f"\n        initAppIndexController(); // {MARKER}\n"
            "    }\n"
            + init_block,
            1,
        )
    elif voltage_on_create in text:
        text = text.replace(
            voltage_on_create,
            "        mStartupLatencyLogger.logEnd(LAUNCHER_LATENCY_STARTUP_ACTIVITY_ON_CREATE);\n"
            f"\n        initAppIndexController(); // {MARKER}\n"
            "    }\n"
            + init_block,
            1,
        )
    else:
        raise SystemExit(f"{path}: onCreate tail anchor missing (Voltage/Rising)")

    # Apps-list refresh hooks (Voltage ios-style and/or Rising bindAllApplications)
    ios_anchor = "    void syncWorkspaceForIosStyle() {\n"
    if ios_anchor in text and "mAppIndexController.onAppsChanged()" not in text:
        text = text.replace(
            ios_anchor,
            ios_anchor
            + "        if (mAppIndexController != null) {\n"
            + "            mAppIndexController.onAppsChanged();\n"
            + "        }\n",
            1,
        )

    bind_anchor = (
        "        mModelCallbacks.bindAllApplications(apps, flags, packageUserKeytoUidMap);\n"
    )
    if bind_anchor in text and "mAppIndexController.onAppsChanged()" not in text[text.find(bind_anchor):text.find(bind_anchor)+400]:
        text = text.replace(
            bind_anchor,
            bind_anchor
            + "        if (mAppIndexController != null) {\n"
            + f"            mAppIndexController.onAppsChanged(); // {MARKER}\n"
            + "        }\n",
            1,
        )

    # createTouchControllers — Rising (always AllApps) or Voltage (canOpenAllApps)
    rising_controllers = """    public TouchController[] createTouchControllers() {
        return new TouchController[] {getDragController(), new AllAppsSwipeController(this)};
    }
"""
    voltage_controllers = """    public TouchController[] createTouchControllers() {
        if (!canOpenAllApps()) {
            return new TouchController[] {getDragController()};
        }
        return new TouchController[] {getDragController(), new AllAppsSwipeController(this)};
    }
"""
    controllers_block_rising = f"""    public TouchController[] createTouchControllers() {{
        ArrayList<TouchController> controllers = new ArrayList<>();
        if (mEdgeSwipeController != null) {{
            controllers.add(mEdgeSwipeController); // {MARKER}
        }}
        controllers.add(getDragController());
        controllers.add(new AllAppsSwipeController(this));
        return controllers.toArray(new TouchController[0]);
    }}
"""
    controllers_block_voltage = f"""    public TouchController[] createTouchControllers() {{
        ArrayList<TouchController> controllers = new ArrayList<>();
        if (mEdgeSwipeController != null) {{
            controllers.add(mEdgeSwipeController); // {MARKER}
        }}
        controllers.add(getDragController());
        if (canOpenAllApps()) {{
            controllers.add(new AllAppsSwipeController(this));
        }}
        return controllers.toArray(new TouchController[0]);
    }}
"""
    if rising_controllers in text:
        text = text.replace(rising_controllers, controllers_block_rising, 1)
    elif voltage_controllers in text:
        text = text.replace(voltage_controllers, controllers_block_voltage, 1)
    else:
        raise SystemExit(f"{path}: createTouchControllers anchor missing")

    if "import java.util.ArrayList;" not in text:
        text = text.replace(
            "import java.util.List;\n",
            "import java.util.ArrayList;\nimport java.util.List;\n",
            1,
        )
    write(path, text)


def patch_quickstep_launcher(source: Path) -> None:
    path = (
        source
        / "packages/apps/Launcher3/quickstep/src/com/android/launcher3/uioverrides/"
        "QuickstepLauncher.java"
    )
    text = read(path)
    if MARKER in text:
        print("[plasma-edge-swipe] skip QuickstepLauncher.java (already patched)")
        return

    anchor = (
        "        ArrayList<TouchController> list = new ArrayList<>();\n"
        "        list.add(getDragController());\n"
    )
    block = f"""        ArrayList<TouchController> list = new ArrayList<>();
        if (mEdgeSwipeController != null) {{
            list.add(mEdgeSwipeController); // {MARKER}
        }}
        list.add(getDragController());
"""
    if anchor not in text:
        raise SystemExit(f"{path}: QuickstepLauncher touch controller anchor missing")
    write(path, text.replace(anchor, block, 1))


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")
    sync_sources(source)
    sync_strings(source)
    patch_misc_preferences(source)
    patch_launcher_java(source)
    patch_quickstep_launcher(source)
    print("[plasma-edge-swipe] done")


if __name__ == "__main__":
    main()
