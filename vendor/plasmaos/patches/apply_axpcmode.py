#!/usr/bin/env python3
"""PlasmaOS: wire Axion PC Mode into Voltage Launcher3 + SystemUI."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-axpcmode] patched {path}")


def sync_app(source: Path, root: Path) -> None:
    app_src = root / "apps/AxPcMode"
    app_dst = source / "packages/apps/AxPcMode"
    if not app_src.is_dir():
        raise SystemExit(f"missing {app_src}")
    if app_dst.exists():
        shutil.rmtree(app_dst)
    shutil.copytree(app_src, app_dst, ignore=shutil.ignore_patterns(".git"))
    print(f"[plasma-axpcmode] synced AxPcMode -> {app_dst}")



def sync_platform_hooks(source: Path, root: Path) -> None:
    src_dir = root / "axion-sdk/ax_platform_hooks/src/com/android/axion/platform"
    dst_dir = source / "axion-sdk/ax_platform_hooks/src/com/android/axion/platform"
    if not src_dir.is_dir():
        print("[plasma-axpcmode] warn: no vendor ax_platform_hooks extras")
        return
    dst_dir.mkdir(parents=True, exist_ok=True)
    for f in src_dir.glob("*.java"):
        shutil.copy2(f, dst_dir / f.name)
        print(f"[plasma-axpcmode] synced platform hook {f.name}")


def sync_utils(source: Path, root: Path) -> None:
    src = root / "launcher3/src/com/android/launcher3/util/AxPcModeUtils.java"
    dst = source / "packages/apps/Launcher3/src/com/android/launcher3/util/AxPcModeUtils.java"
    shutil.copy2(src, dst)
    print("[plasma-axpcmode] synced AxPcModeUtils.java")


def patch_recents_activity(source: Path) -> None:
    path = source / "packages/apps/Launcher3/quickstep/src/com/android/quickstep/RecentsActivity.java"
    text = read(path)
    if "launchPcModeOverviewIfNeeded" in text:
        print(f"[plasma-axpcmode] skip {path.name}")
        return
    if "import com.android.launcher3.util.AxPcModeUtils;" not in text:
        text = text.replace(
            "package com.android.quickstep;\n",
            "package com.android.quickstep;\n\nimport com.android.launcher3.util.AxPcModeUtils;\n",
            1,
        )
    if "mLaunchedPcModeOverview" not in text:
        # Voltage: public final class RecentsActivity extends ...
        anchor = "class RecentsActivity"
        idx = text.find(anchor)
        if idx < 0:
            raise SystemExit(f"{path}: RecentsActivity class missing")
        brace = text.find("{", idx)
        if brace < 0:
            raise SystemExit(f"{path}: RecentsActivity brace missing")
        text = (
            text[: brace + 1]
            + "\n    // PlasmaOS: Axion PC Mode\n"
            + "    private boolean mLaunchedPcModeOverview;\n"
            + text[brace + 1 :]
        )
    needle = (
        "    protected void onCreate(Bundle savedInstanceState) {\n"
        "        super.onCreate(savedInstanceState);\n"
    )
    if needle not in text:
        raise SystemExit(f"{path}: onCreate anchor missing")
    text = text.replace(
        needle,
        needle
        + "        // PlasmaOS: Axion PC Mode\n"
        + "        if (launchPcModeOverviewIfNeeded()) {\n"
        + "            return;\n"
        + "        }\n",
        1,
    )
    helper = """
    // PlasmaOS: Axion PC Mode
    private boolean launchPcModeOverviewIfNeeded() {
        if (!AxPcModeUtils.startTasksOverview(this)) {
            return false;
        }
        mLaunchedPcModeOverview = true;
        finish();
        return true;
    }

"""
    idx = text.rfind("\n}\n")
    write(path, text[:idx] + helper + text[idx:])


def patch_taskbar_manager(source: Path) -> None:
    path = (
        source
        / "packages/apps/Launcher3/quickstep/src/com/android/launcher3/taskbar"
        / "TaskbarManagerImpl.java"
    )
    text = read(path)
    # Detect corrupted mid-class insertion from older heal regex; refuse to compound.
    if "var pcModeSafeCloseable" in text and "public static final Uri ENABLE_TASKBAR_URI" not in text:
        raise SystemExit(
            f"{path}: PC Mode observer looks corrupted (ENABLE_TASKBAR_URI missing). "
            "Restore TaskbarManagerImpl.java from git then re-run apply."
        )
    # Upgrade older recreate-only observer to destroy stock taskbar/pill.
    old_obs = (
        "                    if (!pcModeReady.getAndSet(true)) {\n"
        "                        return kotlin.Unit.INSTANCE;\n"
        "                    }\n"
        "                    recreateTaskbars();\n"
        "                    return kotlin.Unit.INSTANCE;\n"
    )
    new_obs = (
        "                    if (!pcModeReady.getAndSet(true)) {\n"
        "                        return kotlin.Unit.INSTANCE;\n"
        "                    }\n"
        "                    if (Settings.Secure.getInt(mBaseContext.getContentResolver(),\n"
        '                            "ax_pc_mode", 0) == 1) {\n'
        "                        destroyAllTaskbars();\n"
        "                    } else {\n"
        "                        recreateTaskbars();\n"
        "                    }\n"
        "                    return kotlin.Unit.INSTANCE;\n"
    )
    if "getListenableRef(AX_PC_MODE)" in text and old_obs in text:
        text = text.replace(old_obs, new_obs, 1)
        text = text.replace(
            "Voltage shares process with home; never System.exit",
            "destroy stock taskbar/pill; never System.exit",
            1,
        )
        write(path, text)
        print(f"[plasma-axpcmode] upgraded PC Mode observer in {path.name}")
        return
    if "getListenableRef(AX_PC_MODE)" in text and 'ax_pc_mode", 0) == 1' in text:
        print(f"[plasma-axpcmode] skip {path.name} (PC Mode observer present)")
        return
    if "AX_PC_MODE" not in text:
        anchor = "    public static final Uri ENABLE_TASKBAR_URI = Settings.System.getUriFor(\n"
        if anchor not in text:
            raise SystemExit(f"{path}: ENABLE_TASKBAR_URI missing")
        text = text.replace(
            anchor,
            "    // PlasmaOS: Axion PC Mode\n"
            "    public static final Uri AX_PC_MODE = Settings.Secure.getUriFor(\n"
            '            "ax_pc_mode");\n\n'
            + anchor,
            1,
        )
    if "getListenableRef(AX_PC_MODE)" not in text:
        reg_anchor = (
            "        var enableTaskbarSafeCloseable = "
            "settingsCache.getListenableRef(ENABLE_TASKBAR_URI).forEach(\n"
        )
        if reg_anchor not in text:
            raise SystemExit(f"{path}: enableTaskbar register missing")
        text = text.replace(
            reg_anchor,
            "        // PlasmaOS: Axion PC Mode — destroy stock taskbar/pill; never System.exit\n"
            "        final java.util.concurrent.atomic.AtomicBoolean pcModeReady =\n"
            "                new java.util.concurrent.atomic.AtomicBoolean(false);\n"
            "        var pcModeSafeCloseable = settingsCache.getListenableRef(AX_PC_MODE).forEach(\n"
            "                getTaskbarUiThread(),\n"
            "                v -> {\n"
            "                    if (!pcModeReady.getAndSet(true)) {\n"
            "                        return kotlin.Unit.INSTANCE;\n"
            "                    }\n"
            "                    if (Settings.Secure.getInt(mBaseContext.getContentResolver(),\n"
            '                            "ax_pc_mode", 0) == 1) {\n'
            "                        destroyAllTaskbars();\n"
            "                    } else {\n"
            "                        recreateTaskbars();\n"
            "                    }\n"
            "                    return kotlin.Unit.INSTANCE;\n"
            "                });\n"
            "        cleanupTasks.addCloseable(getTaskbarUiThread(), pcModeSafeCloseable);\n\n"
            + reg_anchor,
            1,
        )
    write(path, text)


def patch_systemui_recents(source: Path) -> None:
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/recents"
        / "OverviewProxyRecentsImpl.java"
    )
    text = read(path)
    if "isAxPcModeEnabled" in text:
        print(f"[plasma-axpcmode] skip {path.name}")
        return
    if "import android.content.ComponentName;" not in text:
        text = text.replace(
            "import android.content.Context;\n",
            "import android.content.ComponentName;\n"
            "import android.content.Context;\n"
            "import android.content.Intent;\n"
            "import android.provider.Settings;\n",
            1,
        )
    if "private Context mContext;" not in text:
        text = text.replace(
            "    private Handler mHandler;\n",
            "    private Handler mHandler;\n" "    private Context mContext;\n",
            1,
        )
    text = text.replace(
        "    public void onStart(Context context) {\n        mHandler = new Handler();\n    }\n",
        "    public void onStart(Context context) {\n"
        "        mContext = context;\n"
        "        mHandler = new Handler();\n"
        "    }\n\n"
        "    // PlasmaOS: Axion PC Mode\n"
        '    private static final String AXPCMODE_PACKAGE = "com.android.axion.axpcmode";\n'
        "    private static final String TASKS_OVERVIEW_ACTIVITY =\n"
        '            "com.android.axion.axpcmode.activities.TasksOverviewActivity";\n\n'
        "    private boolean isAxPcModeEnabled() {\n"
        "        try {\n"
        "            return Settings.Secure.getInt(\n"
        '                    mContext.getContentResolver(), "ax_pc_mode", 0) == 1;\n'
        "        } catch (Exception e) {\n"
        "            return false;\n"
        "        }\n"
        "    }\n\n"
        "    private void launchAxPcModeRecents() {\n"
        "        Intent intent = new Intent();\n"
        "        intent.setComponent(new ComponentName(AXPCMODE_PACKAGE, TASKS_OVERVIEW_ACTIVITY));\n"
        "        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);\n"
        "        try {\n"
        "            mContext.startActivity(intent);\n"
        "        } catch (Exception e) {\n"
        '            Log.e(TAG, "Failed to launch AxPcMode TasksOverviewActivity", e);\n'
        "        }\n"
        "    }\n",
        1,
    )
    text = text.replace(
        "    public void showRecentApps(boolean triggeredFromAltTab) {\n"
        "        ILauncherProxy launcherProxy = mLauncherProxyService.getProxy();\n",
        "    public void showRecentApps(boolean triggeredFromAltTab) {\n"
        "        if (isAxPcModeEnabled()) {\n"
        "            launchAxPcModeRecents();\n"
        "            return;\n"
        "        }\n"
        "        ILauncherProxy launcherProxy = mLauncherProxyService.getProxy();\n",
        1,
    )
    text = text.replace(
        "    public void toggleRecentApps() {\n"
        "        // If connected to launcher service, let it handle the toggle logic\n"
        "        ILauncherProxy launcherProxy = mLauncherProxyService.getProxy();\n",
        "    public void toggleRecentApps() {\n"
        "        if (isAxPcModeEnabled()) {\n"
        "            launchAxPcModeRecents();\n"
        "            return;\n"
        "        }\n"
        "        // If connected to launcher service, let it handle the toggle logic\n"
        "        ILauncherProxy launcherProxy = mLauncherProxyService.getProxy();\n",
        1,
    )
    write(path, text)


def patch_taskbar_activity_context(source: Path) -> None:
    """Keep stock taskbar/pill disabled for the whole PC Mode session."""
    path = (
        source
        / "packages/apps/Launcher3/quickstep/src/com/android/launcher3/taskbar"
        / "TaskbarActivityContext.java"
    )
    if not path.is_file():
        print(f"[plasma-axpcmode] warn: missing {path}")
        return
    text = read(path)
    if 'ax_pc_mode", 0) == 1' in text and "isTaskbarEnabled" in text:
        # already patched helper inside isTaskbarEnabled
        if "PlasmaOS: Axion PC Mode" in text and "isTaskbarEnabled()" in text:
            # check specifically
            if 'Secure.getInt(getContentResolver(), "ax_pc_mode"' in text:
                print(f"[plasma-axpcmode] skip {path.name}")
                return
    old = (
        "    public boolean isTaskbarEnabled() {\n"
        "        return mIsTaskbarEnabled;\n"
        "    }\n"
    )
    new = (
        "    public boolean isTaskbarEnabled() {\n"
        "        // PlasmaOS: Axion PC Mode — stock taskbar/pill off while AxPcMode owns chrome\n"
        '        if (Secure.getInt(getContentResolver(), "ax_pc_mode", 0) == 1) {\n'
        "            return false;\n"
        "        }\n"
        "        return mIsTaskbarEnabled;\n"
        "    }\n"
    )
    if old not in text:
        raise SystemExit(f"{path}: isTaskbarEnabled anchor missing")
    write(path, text.replace(old, new, 1))


_NAV_MARKER_INIT_TASKBAR = (
    "// PlasmaOS: Axion PC Mode — block create (initializeTaskbarIfNecessary)"
)
_NAV_MARKER_CREATE_BAR = "// PlasmaOS: Axion PC Mode — block create (createNavigationBar)"
_NAV_MARKER_CREATE_BARS = (
    "// PlasmaOS: Axion PC Mode — block create (createNavigationBars)"
)
_NAV_MARKER_RECREATE = "// PlasmaOS: Axion PC Mode — block create (recreateNavigationBar)"
_NAV_MARKER_DISPLAY_DECOR = (
    "// PlasmaOS: Axion PC Mode — block create (onDisplayAddSystemDecorations)"
)


def _ensure_navigation_bar_axpcmode_core(text: str, path: Path) -> str:
    """Helper, gated updateNavbarForTaskbar, and ax_pc_mode observer (once)."""
    if "isAxPcModeEnabled" in text:
        return text
    if "import android.provider.Settings;" not in text:
        text = text.replace(
            "import android.os.Bundle;\n",
            "import android.os.Bundle;\n"
            "import android.provider.Settings;\n",
            1,
        )
    helper = """
    // PlasmaOS: Axion PC Mode — stock nav/pill replaced by AxPcMode Taskbar
    private boolean isAxPcModeEnabled() {
        try {
            return Settings.Secure.getInt(
                    mContext.getContentResolver(), "ax_pc_mode", 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    private void applyAxPcModeNavPolicy() {
        if (isAxPcModeEnabled()) {
            removeNavigationBar(mContext.getDisplayId());
            mTaskbarDelegate.destroy();
        } else {
            updateNavbarForTaskbar();
        }
    }

"""
    old_body = (
        "    private boolean updateNavbarForTaskbar() {\n"
        "        boolean taskbarShown = initializeTaskbarIfNecessary();\n"
        "        if (!taskbarShown && mNavigationBars.get(mContext.getDisplayId()) == null) {\n"
        "            createNavigationBar(mContext.getDisplay(), null, null);\n"
        "        }\n"
        "        return taskbarShown;\n"
        "    }\n"
    )
    new_body = (
        helper
        + "    private boolean updateNavbarForTaskbar() {\n"
        "        // PlasmaOS: Axion PC Mode\n"
        "        if (isAxPcModeEnabled()) {\n"
        "            removeNavigationBar(mContext.getDisplayId());\n"
        "            mTaskbarDelegate.destroy();\n"
        "            return false;\n"
        "        }\n"
        "        boolean taskbarShown = initializeTaskbarIfNecessary();\n"
        "        if (!taskbarShown && mNavigationBars.get(mContext.getDisplayId()) == null) {\n"
        "            createNavigationBar(mContext.getDisplay(), null, null);\n"
        "        }\n"
        "        return taskbarShown;\n"
        "    }\n"
    )
    if old_body not in text:
        # Already has PlasmaOS-gated updateNavbarForTaskbar from a prior apply.
        gated = (
            "    private boolean updateNavbarForTaskbar() {\n"
            "        // PlasmaOS: Axion PC Mode\n"
        )
        if gated not in text:
            raise SystemExit(f"{path}: updateNavbarForTaskbar body mismatch")
        return text
    text = text.replace(old_body, new_body, 1)

    ctor_anchor = "        dumpManager.registerDumpable(this);\n    }\n"
    if ctor_anchor not in text:
        raise SystemExit(f"{path}: constructor end anchor missing")
    if 'Settings.Secure.getUriFor("ax_pc_mode")' not in text:
        text = text.replace(
            ctor_anchor,
            "        dumpManager.registerDumpable(this);\n"
            "        // PlasmaOS: Axion PC Mode\n"
            "        mContext.getContentResolver().registerContentObserver(\n"
            '                Settings.Secure.getUriFor("ax_pc_mode"), false,\n'
            "                new android.database.ContentObserver(new android.os.Handler(\n"
            "                        android.os.Looper.getMainLooper())) {\n"
            "                    @Override\n"
            "                    public void onChange(boolean selfChange) {\n"
            "                        applyAxPcModeNavPolicy();\n"
            "                    }\n"
            "                });\n"
            "        mExecutor.execute(() -> {\n"
            "            if (isAxPcModeEnabled()) {\n"
            "                applyAxPcModeNavPolicy();\n"
            "            }\n"
            "        });\n"
            "    }\n",
            1,
        )
    return text


def _patch_navigation_bar_create_gates(text: str, path: Path) -> str:
    if _NAV_MARKER_INIT_TASKBAR not in text:
        anchor = (
            "    private boolean initializeTaskbarIfNecessary() {\n"
            "        final int displayId = mContext.getDisplayId();\n"
        )
        if anchor not in text:
            raise SystemExit(f"{path}: initializeTaskbarIfNecessary anchor missing")
        text = text.replace(
            anchor,
            "    private boolean initializeTaskbarIfNecessary() {\n"
            f"        {_NAV_MARKER_INIT_TASKBAR}\n"
            "        if (isAxPcModeEnabled()) {\n"
            "            mTaskbarDelegate.destroy();\n"
            "            return false;\n"
            "        }\n"
            "        final int displayId = mContext.getDisplayId();\n",
            1,
        )

    if _NAV_MARKER_RECREATE not in text:
        anchor = "    private void recreateNavigationBar(int displayId) {\n"
        if anchor not in text:
            raise SystemExit(f"{path}: recreateNavigationBar anchor missing")
        text = text.replace(
            anchor,
            "    private void recreateNavigationBar(int displayId) {\n"
            f"        {_NAV_MARKER_RECREATE}\n"
            "        if (isAxPcModeEnabled()) {\n"
            "            removeNavigationBar(displayId);\n"
            "            return;\n"
            "        }\n",
            1,
        )

    if _NAV_MARKER_CREATE_BARS not in text:
        anchor = (
            "    public void createNavigationBars(final boolean includeDefaultDisplay,\n"
            "            RegisterStatusBarResult result) {\n"
            "        // Don't need to create nav bar on the default display if we initialize TaskBar.\n"
        )
        if anchor not in text:
            raise SystemExit(f"{path}: createNavigationBars anchor missing")
        text = text.replace(
            anchor,
            "    public void createNavigationBars(final boolean includeDefaultDisplay,\n"
            "            RegisterStatusBarResult result) {\n"
            f"        {_NAV_MARKER_CREATE_BARS}\n"
            "        if (isAxPcModeEnabled()) {\n"
            "            mTaskbarDelegate.destroy();\n"
            "            return;\n"
            "        }\n"
            "        // Don't need to create nav bar on the default display if we initialize TaskBar.\n",
            1,
        )

    if _NAV_MARKER_DISPLAY_DECOR not in text:
        anchor = (
            "                    if (mNavigationBars.get(displayId) == null) {\n"
            "                        createNavigationBar(display, null /* savedState */, null /* result */);\n"
            "                    }"
        )
        if anchor not in text:
            raise SystemExit(f"{path}: onDisplayAddSystemDecorations anchor missing")
        text = text.replace(
            anchor,
            "                    if (mNavigationBars.get(displayId) == null) {\n"
            f"                        {_NAV_MARKER_DISPLAY_DECOR}\n"
            "                        if (isAxPcModeEnabled()\n"
            "                                && displayId == mDisplayTracker.getDefaultDisplayId()) {\n"
            "                            return;\n"
            "                        }\n"
            "                        createNavigationBar(display, null /* savedState */, null /* result */);\n"
            "                    }",
            1,
        )

    if _NAV_MARKER_CREATE_BAR not in text:
        anchor = (
            "        final int displayId = display.getDisplayId();\n"
            "        final boolean isOnDefaultDisplay = displayId == mDisplayTracker.getDefaultDisplayId();\n"
            "\n"
            "        if (!canCreateNavBarOrTaskBar(displayId)) {\n"
        )
        if anchor not in text:
            raise SystemExit(f"{path}: createNavigationBar anchor missing")
        text = text.replace(
            anchor,
            "        final int displayId = display.getDisplayId();\n"
            "        final boolean isOnDefaultDisplay = displayId == mDisplayTracker.getDefaultDisplayId();\n"
            f"\n        {_NAV_MARKER_CREATE_BAR}\n"
            "        if (isAxPcModeEnabled() && isOnDefaultDisplay) {\n"
            "            return;\n"
            "        }\n"
            "\n"
            "        if (!canCreateNavBarOrTaskBar(displayId)) {\n",
            1,
        )
    return text


def patch_systemui_navbar(source: Path) -> None:
    """Hide stock NavigationBar / prevent recreate when ax_pc_mode is on."""
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/navigationbar"
        / "NavigationBarControllerImpl.java"
    )
    if not path.is_file():
        print(f"[plasma-axpcmode] warn: missing {path}")
        return
    text = read(path)
    before = text
    text = _ensure_navigation_bar_axpcmode_core(text, path)
    text = _patch_navigation_bar_create_gates(text, path)
    if text != before:
        write(path, text)
    else:
        print(f"[plasma-axpcmode] skip {path.name} (nav gates present)")


_EDGE_BACK_MARKER = "// PlasmaOS: Axion PC Mode — disable edge back"


def patch_edge_back_gesture_handler(source: Path) -> None:
    """Suppress gestural nav / edge back while AxPcMode owns chrome."""
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/navigationbar/gestural"
        / "EdgeBackGestureHandler.java"
    )
    if not path.is_file():
        print(f"[plasma-axpcmode] warn: missing {path}")
        return
    text = read(path)
    changed = False

    if "isAxPcModeEnabled" not in text:
        helper = """
    // PlasmaOS: Axion PC Mode
    private boolean isAxPcModeEnabled() {
        try {
            return Settings.Secure.getInt(
                    mContext.getContentResolver(), "ax_pc_mode", 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

"""
        anchor = "    public boolean isHandlingGestures() {\n"
        if anchor not in text:
            raise SystemExit(f"{path}: isHandlingGestures anchor missing")
        text = text.replace(anchor, helper + anchor, 1)
        changed = True

    if _EDGE_BACK_MARKER not in text:
        old_handling = (
            "    public boolean isHandlingGestures() {\n"
            "        return mIsEnabled && mIsBackGestureAllowed;\n"
            "    }\n"
        )
        new_handling = (
            "    public boolean isHandlingGestures() {\n"
            f"        {_EDGE_BACK_MARKER}\n"
            "        if (isAxPcModeEnabled()) {\n"
            "            return false;\n"
            "        }\n"
            "        return mIsEnabled && mIsBackGestureAllowed;\n"
            "    }\n"
        )
        if old_handling not in text:
            raise SystemExit(f"{path}: isHandlingGestures body mismatch")
        text = text.replace(old_handling, new_handling, 1)
        changed = True

    inner_marker = _EDGE_BACK_MARKER + " (updateIsEnabledInner)"
    if inner_marker not in text:
        old_inner = (
            "            boolean isEnabled = mIsAttached && mIsGestureHandlingEnabled;\n"
            "            if (isEnabled == mIsEnabled) {\n"
        )
        new_inner = (
            "            boolean isEnabled = mIsAttached && mIsGestureHandlingEnabled;\n"
            f"            {inner_marker}\n"
            "            if (isAxPcModeEnabled()) {\n"
            "                isEnabled = false;\n"
            "            }\n"
            "            if (isEnabled == mIsEnabled) {\n"
        )
        if old_inner not in text:
            raise SystemExit(f"{path}: updateIsEnabledInner anchor missing")
        text = text.replace(old_inner, new_inner, 1)
        changed = True

    if changed:
        write(path, text)
    else:
        print(f"[plasma-axpcmode] skip {path.name} (edge back gates present)")


def patch_secondary_display_launcher(source: Path) -> None:
    path = (
        source
        / "packages/apps/Launcher3/src/com/android/launcher3/secondarydisplay"
        / "SecondaryDisplayLauncher.java"
    )
    if not path.is_file():
        print(f"[plasma-axpcmode] warn: missing {path}")
        return
    text = read(path)
    if "startSecondaryLauncher" in text or "launchPcModeIfNeeded" in text:
        print(f"[plasma-axpcmode] skip {path.name}")
        return
    if "import com.android.launcher3.util.AxPcModeUtils;" not in text:
        # After package imports block — insert near other launcher3.util imports if present
        if "import com.android.launcher3.util.Themes;" in text:
            text = text.replace(
                "import com.android.launcher3.util.Themes;\n",
                "import com.android.launcher3.util.AxPcModeUtils;\n"
                "import com.android.launcher3.util.Themes;\n",
                1,
            )
        else:
            text = text.replace(
                "package com.android.launcher3.secondarydisplay;\n",
                "package com.android.launcher3.secondarydisplay;\n\n"
                "import com.android.launcher3.util.AxPcModeUtils;\n",
                1,
            )
    needle = (
        "    protected void onCreate(Bundle savedInstanceState) {\n"
        "        super.onCreate(savedInstanceState);\n"
    )
    if needle not in text:
        raise SystemExit(f"{path}: onCreate anchor missing")
    text = text.replace(
        needle,
        needle
        + "        // PlasmaOS: Axion PC Mode — HDMI desktop + phone MousePad\n"
        + "        if (AxPcModeUtils.isEnabled(this)) {\n"
        + "            AxPcModeUtils.startSecondaryLauncher(this, getDisplayId());\n"
        + "            finish();\n"
        + "            return;\n"
        + "        }\n",
        1,
    )
    write(path, text)


def sync_plus_settings_entry(source: Path, root: Path) -> None:
    """Keep Plus → 电脑模式 deep-link in Settings Personalizations (needs partition flash)."""
    # root = vendor/plasmaos → sibling vendor/auroraos/personalizations
    aurora = root.parent / "auroraos" / "personalizations"
    pers = source / "packages/apps/Settings/Personalizations"
    if not aurora.is_dir():
        print("[plasma-axpcmode] warn: no aurora personalizations for Plus entry")
        return
    for rel in (
        "res/xml/aurora_features_dashboard.xml",
        "res/values/aurora_strings.xml",
        "res/values-zh-rCN/aurora_strings.xml",
    ):
        src = aurora / rel
        dst = pers / rel
        if not src.is_file():
            print(f"[plasma-axpcmode] warn: missing {src}")
            continue
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        print(f"[plasma-axpcmode] synced Plus entry {rel}")


def patch_avium_init(root: Path) -> None:
    init = root / "avium/prebuilt/init.avium.rc"
    if not init.is_file():
        return
    text = read(init)
    old = "settings put global force_desktop_mode_on_external_displays 0"
    new = "settings put global force_desktop_mode_on_external_displays 1"
    if old in text:
        write(init, text.replace(old, new, 1))
        print("[plasma-axpcmode] init.avium.rc: force_desktop_mode_on_external_displays=1")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1]).resolve()
    root = Path(__file__).resolve().parents[1]
    sync_app(source, root)
    sync_platform_hooks(source, root)
    sync_utils(source, root)
    sync_plus_settings_entry(source, root)
    patch_recents_activity(source)
    patch_taskbar_manager(source)
    patch_taskbar_activity_context(source)
    patch_systemui_recents(source)
    patch_systemui_navbar(source)
    patch_edge_back_gesture_handler(source)
    patch_secondary_display_launcher(source)
    patch_avium_init(root)
    print("[plasma-axpcmode] done")


if __name__ == "__main__":
    main()
