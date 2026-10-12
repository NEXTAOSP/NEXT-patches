#!/usr/bin/env python3
"""Make Rising/Axion Launcher3 compile against Voltage frameworks.

Overlays Voltage-compatible quickstep/bubbles/recents pieces and applies small
source fixes for Lineage-only APIs (AppLock / OmniJaws path / SQLite helper).
"""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VOLTAGE = ROOT / "voltage-tree"
MARKER = "AuroraOS: Axion Voltage framework compat"

OVERLAY_RELPATHS = [
    # SystemUiProxy / TouchInteractionService: keep Rising (Voltage overlay breaks TISBinder/Dagger)
    "quickstep/src/com/android/quickstep/recents/domain/usecase/GetThumbnailPositionUseCase.kt",
    "src/com/android/launcher3/model/DatabaseHelper.java",
    "src/com/android/launcher3/quickspace/QuickspaceController.java",
]


def overlay_file(dst_root: Path, rel: str) -> None:
    src = VOLTAGE / rel
    dst = dst_root / rel
    if not src.is_file():
        print(f"[axion-fw-compat] WARN missing voltage file: {rel}")
        return
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)
    print(f"[axion-fw-compat] overlay {rel}")


def overlay_bubbles(dst_root: Path) -> None:
    src_dir = VOLTAGE / "quickstep/src/com/android/launcher3/taskbar/bubbles"
    dst_dir = dst_root / "quickstep/src/com/android/launcher3/taskbar/bubbles"
    if not src_dir.is_dir():
        raise SystemExit(f"missing voltage bubbles: {src_dir}")
    for name in ("BubbleBarPinController.kt", "BubblePinController.kt"):
        p = dst_dir / name
        if p.exists():
            p.unlink()
            print(f"[axion-fw-compat] removed Rising-only {name}")
    for src in src_dir.rglob("*"):
        if src.is_dir() or src.name == "OWNERS":
            continue
        rel = src.relative_to(src_dir)
        dst = dst_dir / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
    print("[axion-fw-compat] overlaid voltage bubbles/")


def overlay_taskbar_activity_context(dst_root: Path) -> None:
    overlay_file(
        dst_root, "quickstep/src/com/android/launcher3/taskbar/TaskbarActivityContext.java"
    )


def fix_recents_dependencies(dst_root: Path) -> None:
    path = (
        dst_root / "quickstep/src/com/android/quickstep/recents/di/RecentsDependencies.kt"
    )
    if not path.is_file():
        print("[axion-fw-compat] skip RecentsDependencies (absent)")
        return
    text = path.read_text(encoding="utf-8")
    if "previewPositionHelperProvider = Provider" in text:
        print("[axion-fw-compat] RecentsDependencies already patched")
        return
    text = text.replace(
        "import com.android.systemui.shared.recents.utilities.PreviewPositionHelper.PreviewPositionHelperFactory\n",
        "import com.android.systemui.shared.recents.utilities.PreviewPositionHelper\n"
        "import javax.inject.Provider\n",
    )
    old = """                GetThumbnailPositionUseCase::class.java ->
                    GetThumbnailPositionUseCase(
                        deviceProfileRepository = inject(scopeId),
                        rotationStateRepository = inject(scopeId),
                        previewPositionHelperFactory = PreviewPositionHelperFactory(),
                    )
"""
    new = """                GetThumbnailPositionUseCase::class.java ->
                    GetThumbnailPositionUseCase(
                        deviceProfileRepository = inject(scopeId),
                        rotationStateRepository = inject(scopeId),
                        previewPositionHelperProvider = Provider { PreviewPositionHelper() },
                    )
"""
    if old not in text:
        print("[axion-fw-compat] WARN RecentsDependencies factory anchor missing")
        return
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[axion-fw-compat] patched {path.name}")


def remove_rising_touch_interaction_java(dst_root: Path) -> None:
    path = dst_root / "quickstep/src/com/android/quickstep/TouchInteractionService.java"
    if path.is_file():
        path.unlink()
        print("[axion-fw-compat] removed Rising TouchInteractionService.java")


def stub_app_lock_helper(dst_root: Path) -> None:
    path = dst_root / "src/com/android/launcher3/lineage/trust/AppLockHelper.java"
    if not path.is_file():
        print("[axion-fw-compat] skip AppLockHelper (absent)")
        return
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print("[axion-fw-compat] AppLockHelper already stubbed")
        return
    stub = f'''/*
 * Copyright (C) 2021 The LineageOS Project
 * AuroraOS: stubbed for Voltage (no AppLockManager)
 */
package com.android.launcher3.lineage.trust;

import android.content.Context;

import java.util.Collections;
import java.util.Set;

/** {MARKER} — no-op AppLock on Voltage frameworks. */
public class AppLockHelper {{

    private static AppLockHelper sInstance;

    public static synchronized AppLockHelper getInstance(Context context) {{
        if (sInstance == null) {{
            sInstance = new AppLockHelper(context.getApplicationContext());
        }}
        return sInstance;
    }}

    private AppLockHelper(Context context) {{
    }}

    public void setPackageHidden(String packageName, boolean hide) {{
    }}

    public boolean isPackageHidden(String packageName) {{
        return false;
    }}

    public void setShouldProtectApp(String packageName, boolean protect) {{
    }}

    public boolean isPackageProtected(String packageName) {{
        return false;
    }}

    public Set<String> getHiddenPackages() {{
        return Collections.emptySet();
    }}
}}
'''
    path.write_text(stub, encoding="utf-8")
    print(f"[axion-fw-compat] stubbed {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <Launcher3 root>")
    if not VOLTAGE.is_dir():
        raise SystemExit(f"missing voltage backup tree: {VOLTAGE}")
    root = Path(sys.argv[1])
    stamp = root / ".plasma-axion-fw-compat"
    for rel in OVERLAY_RELPATHS:
        overlay_file(root, rel)
    overlay_bubbles(root)
    overlay_taskbar_activity_context(root)
    stub_app_lock_helper(root)
    fix_recents_dependencies(root)
    remove_rising_touch_interaction_java(root)
    stamp.write_text(MARKER + "\n", encoding="utf-8")
    print("[axion-fw-compat] done")


if __name__ == "__main__":
    main()
