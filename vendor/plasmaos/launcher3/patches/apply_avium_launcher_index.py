#!/usr/bin/env python3
"""Integrate AviumUI workspace edge letter index into Launcher3."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VENDOR_LAUNCHER = ROOT / "launcher3" / "src" / "org" / "avium" / "launcher"
MARKER = "PlasmaOS: AviumLauncherIndex"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-launcher-index] patched {path}")


def sync_sources(source: Path) -> None:
    dst = source / "packages/apps/Launcher3/src/org/avium/launcher"
    if not VENDOR_LAUNCHER.is_dir():
        raise SystemExit(f"missing vendor launcher index sources: {VENDOR_LAUNCHER}")
    if dst.exists():
        shutil.rmtree(dst)
    shutil.copytree(VENDOR_LAUNCHER, dst)
    # Large-folder extras require Avium Launcher3 APIs; index-only subset is enough here.
    shutil.rmtree(dst / "folder", ignore_errors=True)
    (dst / "FolderDepthController.java").unlink(missing_ok=True)
    (dst / "anim" / "AviumRemoteAnimationTargetUtils.java").unlink(missing_ok=True)
    print(f"[artistos-launcher-index] synced -> {dst}")


def patch_launcher_java(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/Launcher.java"
    text = read(path)
    if MARKER in text:
        print("[artistos-launcher-index] skip Launcher.java (already patched)")
        return

    anchor = "    private WidgetPickerDataProvider mWidgetPickerDataProvider;\n"
    block = anchor + f"""
    // {MARKER}
    private org.avium.launcher.AppIndexController mAppIndexController;
    protected org.avium.launcher.EdgeSwipeController mEdgeSwipeController;
"""
    if anchor not in text:
        raise SystemExit(f"{path}: widget picker field anchor missing")
    text = text.replace(anchor, block, 1)

    anchor = "        TestEventEmitter.sendEvent(TestEvent.LAUNCHER_ON_CREATE);\n    }\n"
    block = f"""        TestEventEmitter.sendEvent(TestEvent.LAUNCHER_ON_CREATE);

        initAppIndexController(); // {MARKER}
    }}

    private void initAppIndexController() {{
        mAppIndexController = new org.avium.launcher.AppIndexController(this);
        mAppIndexController.init();
        mEdgeSwipeController = new org.avium.launcher.EdgeSwipeController(this);
        mEdgeSwipeController.setAppIndexController(mAppIndexController);
        mEdgeSwipeController.setupSystemGestureExclusion();
        mDragLayer.recreateControllers();
    }}
"""
    if anchor not in text:
        raise SystemExit(f"{path}: onCreate tail anchor missing")
    text = text.replace(anchor, block, 1)

    anchor = "        mModelCallbacks.bindAllApplications(apps, flags, packageUserKeytoUidMap);\n"
    if anchor not in text:
        raise SystemExit(f"{path}: bindAllApplications anchor missing")
    insert = anchor + """        if (mAppIndexController != null) {
            mAppIndexController.onAppsChanged();
        }
"""
    if "syncWorkspaceForIosStyle();" in text and "mAppIndexController.onAppsChanged()" not in text:
        text = text.replace(
            anchor + "        syncWorkspaceForIosStyle();\n",
            anchor + "        syncWorkspaceForIosStyle();\n"
            "        if (mAppIndexController != null) {\n"
            "            mAppIndexController.onAppsChanged();\n"
            "        }\n",
            1,
        )
    elif "mAppIndexController.onAppsChanged()" not in text:
        text = text.replace(anchor, insert, 1)

    anchor = "        mModelCallbacks.bindItemsUpdated(updates);\n    }\n"
    block = """        mModelCallbacks.bindItemsUpdated(updates);
        if (mAppIndexController != null) {
            mAppIndexController.onAppsChanged();
        }
    }
"""
    if anchor in text and "bindItemsUpdated" in text and "mAppIndexController.onAppsChanged()" not in text.split("bindItemsUpdated")[1][:200]:
        text = text.replace(anchor, block, 1)

    anchor = "        mModelCallbacks.bindWorkspaceComponentsRemoved(matcher);\n    }\n"
    block = """        mModelCallbacks.bindWorkspaceComponentsRemoved(matcher);
        if (mAppIndexController != null) {
            mAppIndexController.onAppsChanged();
        }
    }
"""
    if anchor in text:
        text = text.replace(anchor, block, 1)

    anchor = """    public TouchController[] createTouchControllers() {
        if (!canOpenAllApps()) {
            return new TouchController[] {getDragController()};
        }
        return new TouchController[] {getDragController(), new AllAppsSwipeController(this)};
    }
"""
    block = f"""    public TouchController[] createTouchControllers() {{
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
    if anchor not in text:
        raise SystemExit(f"{path}: createTouchControllers anchor missing")
    if "import java.util.ArrayList;" not in text:
        text = text.replace("import java.util.Set;\n", "import java.util.ArrayList;\nimport java.util.Set;\n", 1)
    text = text.replace(anchor, block, 1)
    write(path, text)


def patch_quickstep_launcher(source: Path) -> None:
    path = source / "packages/apps/Launcher3/quickstep/src/com/android/launcher3/uioverrides/QuickstepLauncher.java"
    text = read(path)
    if MARKER in text:
        print("[artistos-launcher-index] skip QuickstepLauncher.java (already patched)")
        return

    anchor = "        ArrayList<TouchController> list = new ArrayList<>();\n        list.add(getDragController());\n"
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
    patch_launcher_java(source)
    patch_quickstep_launcher(source)
    print("[artistos-launcher-index] done")


if __name__ == "__main__":
    main()
