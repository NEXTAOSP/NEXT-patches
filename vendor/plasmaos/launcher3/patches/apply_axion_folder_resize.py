#!/usr/bin/env python3
"""PlasmaOS: Axion flexible folder resize (Workspace/CellLayout APIs + popup wiring).

Drag UI lives in org.avium.launcher.folder.AviumLargeFolderResizeFrame (Axion L-handle).
Requires LAUNCHER_AVIUM_LARGE_FOLDERS sync for the folder package.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: Axion folder resize"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-axion-folder-resize] patched {path}")


def ensure_import(text: str, line: str) -> str:
    if line in text:
        return text
    # Insert after package imports block — after last com.android.launcher3 import if possible
    needle = "import com.android.launcher3."
    idx = text.rfind(needle)
    if idx == -1:
        raise SystemExit(f"import anchor missing for {line}")
    end = text.find("\n", idx)
    return text[: end + 1] + line + "\n" + text[end + 1 :]


def patch_cell_layout(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/CellLayout.java"
    text = read(path)
    if "boolean resizeView(View view, CellAndSpan target" in text:
        print(f"[plasma-axion-folder-resize] skip {path.name} resizeView")
        return
    anchor = "    public ReorderAlgorithm createReorderAlgorithm() {\n"
    if anchor not in text:
        # After Avium helpers if present
        anchor = "    // PlasmaOS: Avium large folders\n"
        if anchor not in text:
            raise SystemExit(f"{path}: insert anchor missing")
        # Find end of Avium block — next public method createReorderAlgorithm
        anchor = "    public ReorderAlgorithm createReorderAlgorithm() {\n"
        if anchor not in text:
            raise SystemExit(f"{path}: createReorderAlgorithm missing")

    block = f"""
    // {MARKER}
    boolean resizeView(View view, CellAndSpan target, int[] direction) {{
        if (!targetIsValidForFolderResize(target)) return false;

        CellLayoutLayoutParams lp = (CellLayoutLayoutParams) view.getLayoutParams();
        CellAndSpan oldCellAndSpan = new CellAndSpan(
                lp.getCellX(),
                lp.getCellY(),
                lp.cellHSpan,
                lp.cellVSpan);
        markCellsAsUnoccupiedForView(view);

        boolean committed = false;
        try {{
            lp.setTmpCellX(target.cellX);
            lp.setTmpCellY(target.cellY);
            lp.cellHSpan = target.spanX;
            lp.cellVSpan = target.spanY;

            int[] resizeDirection = direction.clone();
            committed = createAreaForResize(
                    target.cellX,
                    target.cellY,
                    target.spanX,
                    target.spanY,
                    view,
                    resizeDirection,
                    true);
            return committed;
        }} finally {{
            if (!committed) {{
                lp.setTmpCellX(oldCellAndSpan.cellX);
                lp.setTmpCellY(oldCellAndSpan.cellY);
                lp.cellHSpan = oldCellAndSpan.spanX;
                lp.cellVSpan = oldCellAndSpan.spanY;
                revertTempState();
                markCellsAsOccupiedForView(view);
            }}
            setUseTempCoords(false);
            if (committed) {{
                rebuildOccupiedFromChildrenForFolderResize();
            }}
        }}
    }}

    private boolean targetIsValidForFolderResize(CellAndSpan targetSpan) {{
        boolean hasValidSpan = targetSpan.spanX > 0 && targetSpan.spanY > 0;
        return hasValidSpan
                && targetSpan.cellX >= 0
                && targetSpan.cellY >= 0
                && targetSpan.cellX <= mCountX - targetSpan.spanX
                && targetSpan.cellY <= mCountY - targetSpan.spanY;
    }}

    private void rebuildOccupiedFromChildrenForFolderResize() {{
        mOccupied.clear();
        int childCount = mShortcutsAndWidgets.getChildCount();
        for (int i = 0; i < childCount; i++) {{
            markCellsAsOccupiedForView(mShortcutsAndWidgets.getChildAt(i));
        }}
    }}

"""
    text = text.replace(anchor, block + anchor, 1)
    write(path, text)


def patch_workspace(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/Workspace.java"
    text = read(path)
    if "getAllowedFolderSizes(FolderIcon" in text:
        print(f"[plasma-axion-folder-resize] skip {path.name} folder resize APIs")
        return

    text = ensure_import(text, "import com.android.launcher3.MultipageCellLayout;")
    text = ensure_import(text, "import com.android.launcher3.util.CellAndSpan;")
    text = ensure_import(text, "import com.android.launcher3.folder.FolderIcon;")
    # FolderIcon may already be imported
    if text.count("import com.android.launcher3.folder.FolderIcon;") > 1:
        first = text.find("import com.android.launcher3.folder.FolderIcon;\n")
        second = text.find("import com.android.launcher3.folder.FolderIcon;\n", first + 1)
        if second != -1:
            text = text[:second] + text[second + len("import com.android.launcher3.folder.FolderIcon;\n") :]

    anchor = "    public LauncherAppWidgetHostView getWidgetForAppWidgetId(final int appWidgetId) {\n"
    if anchor not in text:
        raise SystemExit(f"{path}: getWidgetForAppWidgetId anchor missing")

    block = f"""
    // {MARKER} — from AxionAOSP AppWidgetResizeFrame/Workspace flexible folder resize
    private static int calculateCenteredFolderResizeStart(
            int currentCell,
            int currentSpan,
            int targetSpan,
            int rangeStart,
            int rangeSize) {{
        int centeredStart = currentCell + (currentSpan - targetSpan) / 2;
        return Utilities.boundToRange(
                centeredStart,
                rangeStart,
                rangeStart + rangeSize - targetSpan);
    }}

    private static int calculateFolderResizeDirection(
            int currentStart,
            int currentSpan,
            int targetStart,
            int targetSpan) {{
        int startDelta = targetStart - currentStart;
        int endDelta = targetStart + targetSpan - (currentStart + currentSpan);
        if (startDelta == 0 && endDelta == 0) return 0;
        return Math.abs(endDelta) >= Math.abs(startDelta) ? 1 : -1;
    }}

    private static boolean isFolderResizeTargetWithinBounds(
            CellAndSpan target,
            android.graphics.Rect bounds) {{
        return target.cellX >= bounds.left
                && target.cellY >= bounds.top
                && target.cellX + target.spanX <= bounds.right
                && target.cellY + target.spanY <= bounds.bottom;
    }}

    private static android.graphics.Rect getFolderResizeBounds(
            CellLayout cellLayout,
            CellLayoutLayoutParams lp) {{
        int panelStartX = 0;
        int panelWidth = cellLayout.getCountX();
        if (cellLayout instanceof MultipageCellLayout) {{
            panelWidth /= 2;
            if (lp.getCellX() >= panelWidth) {{
                panelStartX = panelWidth;
            }}
        }}
        return new android.graphics.Rect(
                panelStartX,
                0,
                panelStartX + panelWidth,
                cellLayout.getCountY());
    }}

    public java.util.List<android.graphics.Point> getAllowedFolderSizes(FolderIcon folderIcon) {{
        if (folderIcon == null) return java.util.List.of();
        if (!(folderIcon.getLayoutParams() instanceof CellLayoutLayoutParams lp)) {{
            return java.util.List.of();
        }}
        if (!(folderIcon.getTag() instanceof FolderInfo folderInfo)) {{
            return java.util.List.of();
        }}
        if (folderInfo.container != CONTAINER_DESKTOP) return java.util.List.of();

        CellLayout cellLayout = getParentCellLayoutForView(folderIcon);
        if (cellLayout == null) return java.util.List.of();

        android.graphics.Rect resizeBounds = getFolderResizeBounds(cellLayout, lp);
        java.util.List<android.graphics.Point> allowedSizes = new java.util.ArrayList<>();
        for (int spanY = 1; spanY <= resizeBounds.height(); spanY++) {{
            for (int spanX = 1; spanX <= resizeBounds.width(); spanX++) {{
                allowedSizes.add(new android.graphics.Point(spanX, spanY));
            }}
        }}
        return allowedSizes;
    }}

    public boolean canResizeFolderTo(
            FolderIcon folderIcon,
            int cellX,
            int cellY,
            int spanX,
            int spanY) {{
        if (folderIcon == null || spanX <= 0 || spanY <= 0) return false;
        if (!(folderIcon.getLayoutParams() instanceof CellLayoutLayoutParams lp)) return false;
        if (!(folderIcon.getTag() instanceof FolderInfo folderInfo)) return false;
        if (folderInfo.container != CONTAINER_DESKTOP) return false;

        CellLayout cellLayout = getParentCellLayoutForView(folderIcon);
        if (cellLayout == null) return false;

        CellAndSpan target = new CellAndSpan(cellX, cellY, spanX, spanY);
        android.graphics.Rect resizeBounds = getFolderResizeBounds(cellLayout, lp);
        return isFolderResizeTargetWithinBounds(target, resizeBounds);
    }}

    public boolean resizeFolderToSize(
            FolderIcon folderIcon,
            int targetSpanX,
            int targetSpanY) {{
        if (folderIcon == null || targetSpanX <= 0 || targetSpanY <= 0) return false;
        if (!(folderIcon.getLayoutParams() instanceof CellLayoutLayoutParams lp)) return false;

        CellLayout cellLayout = getParentCellLayoutForView(folderIcon);
        if (cellLayout == null) return false;

        android.graphics.Rect resizeBounds = getFolderResizeBounds(cellLayout, lp);
        if (targetSpanX > resizeBounds.width()
                || targetSpanY > resizeBounds.height()) return false;

        int targetCellX = calculateCenteredFolderResizeStart(
                lp.getCellX(), lp.cellHSpan, targetSpanX,
                resizeBounds.left, resizeBounds.width());
        int targetCellY = calculateCenteredFolderResizeStart(
                lp.getCellY(), lp.cellVSpan, targetSpanY,
                resizeBounds.top, resizeBounds.height());

        int[] direction = {{
                calculateFolderResizeDirection(
                        lp.getCellX(), lp.cellHSpan, targetCellX, targetSpanX),
                calculateFolderResizeDirection(
                        lp.getCellY(), lp.cellVSpan, targetCellY, targetSpanY),
        }};
        return resizeFolder(
                folderIcon,
                new CellAndSpan(targetCellX, targetCellY, targetSpanX, targetSpanY),
                direction);
    }}

    public boolean resizeFolder(FolderIcon folderIcon, CellAndSpan target, int[] direction) {{
        if (folderIcon == null
                || target == null
                || direction == null
                || direction.length != 2) return false;

        if (!canResizeFolderTo(
                folderIcon,
                target.cellX,
                target.cellY,
                target.spanX,
                target.spanY)) return false;

        CellLayout cellLayout = getParentCellLayoutForView(folderIcon);
        if (cellLayout == null) return false;
        if (!(folderIcon.getTag() instanceof FolderInfo folderInfo)) return false;

        int oldSpanX = folderInfo.spanX;
        int oldSpanY = folderInfo.spanY;
        int oldMinSpanX = folderInfo.minSpanX;
        int oldMinSpanY = folderInfo.minSpanY;

        folderInfo.spanX = target.spanX;
        folderInfo.spanY = target.spanY;
        folderInfo.minSpanX = target.spanX;
        folderInfo.minSpanY = target.spanY;

        boolean resized = false;
        try {{
            resized = cellLayout.resizeView(folderIcon, target, direction);
            if (resized) {{
                mLauncher.getModelWriter().updateItemInDatabase(folderInfo);
            }}
            return resized;
        }} finally {{
            if (!resized) {{
                folderInfo.spanX = oldSpanX;
                folderInfo.spanY = oldSpanY;
                folderInfo.minSpanX = oldMinSpanX;
                folderInfo.minSpanY = oldMinSpanY;
            }}
        }}
    }}

"""
    text = text.replace(anchor, block + anchor, 1)
    write(path, text)


def sync_preview_layout(source: Path) -> None:
    import shutil

    root = Path(__file__).resolve().parents[1]
    overlay = root / "overlays/axion-folder-resize/FolderPreviewLayout.kt"
    dst = source / "packages/apps/Launcher3/src/com/android/launcher3/folder/FolderPreviewLayout.kt"
    if overlay.is_file():
        shutil.copy2(overlay, dst)
        print("[plasma-axion-folder-resize] synced FolderPreviewLayout.kt")
    usage = root / "src/org/avium/launcher/folder/AviumLargeFolderPreviewUsage.java"
    folder_dst = source / "packages/apps/Launcher3/src/org/avium/launcher/folder"
    if usage.is_file():
        folder_dst.mkdir(parents=True, exist_ok=True)
        shutil.copy2(usage, folder_dst / usage.name)
        print("[plasma-axion-folder-resize] synced AviumLargeFolderPreviewUsage.java")
    # Sync resize frame + helpers from vendor truth.
    for name in (
        "AviumLargeFolderResizeFrame.java",
        "AviumLargeFolderManager.java",
        "AviumLargeFolderGrid.java",
    ):
        src = root / "src/org/avium/launcher/folder" / name
        if src.is_file():
            shutil.copy2(src, folder_dst / name)
            print(f"[plasma-axion-folder-resize] synced {name}")


def patch_folder_icon(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/folder/FolderIcon.java"
    text = read(path)
    helpers = """
    // PlasmaOS: Axion folder resize
    public void getFolderBackgroundBounds(android.graphics.Rect outBounds) {
        if (org.avium.launcher.folder.AviumLargeFolderManager.isLargeFolder(mInfo)) {
            org.avium.launcher.folder.AviumLargeFolderManager.getIconBounds(this, outBounds);
            return;
        }
        mPreviewItemManager.recomputePreviewDrawingParams();
        mBackground.getBounds(outBounds);
    }

    public float getPreviewBackgroundCornerRadius() {
        if (org.avium.launcher.folder.AviumLargeFolderManager.isLargeFolder(mInfo)) {
            android.graphics.Rect bounds = new android.graphics.Rect();
            org.avium.launcher.folder.AviumLargeFolderManager.getIconBounds(this, bounds);
            return Math.min(bounds.width(), bounds.height())
                    * org.avium.launcher.folder.AviumLargeFolderGrid.BACKGROUND_RADIUS_FACTOR;
        }
        return mBackground.getRadius();
    }

    public FolderPreviewLayout.GridUsage calculateWorkspacePreviewGridUsage(
            int availableSpaceX,
            int availableSpaceY,
            int spanX,
            int spanY) {
        return org.avium.launcher.folder.AviumLargeFolderPreviewUsage.calculate(
                this, availableSpaceX, availableSpaceY, spanX, spanY);
    }

"""
    if "getFolderBackgroundBounds(" in text and "calculateWorkspacePreviewGridUsage" in text:
        print(f"[plasma-axion-folder-resize] skip {path.name} preview helpers")
        return
    if "// PlasmaOS: Axion folder resize" in text:
        start = text.find("\n    // PlasmaOS: Axion folder resize\n")
        end = text.rfind("\n}\n")
        if start != -1 and end != -1 and start < end:
            text = text[:start] + text[end:]
    idx = text.rfind("\n}\n")
    if idx == -1:
        raise SystemExit(f"{path}: class end missing")
    write(path, text[:idx] + helpers + text[idx:])


def patch_workspace_autoshrink(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/Workspace.java"
    text = read(path)
    if "findAutoShrinkFolderSize(FolderIcon" in text and "autoShrinkFolder(FolderIcon" in text:
        if "new CellAndSpan(targetCellX, targetCellY, targe\n" in text:
            raise SystemExit(
                f"{path}: corrupt autoShrink insert inside resizeFolderToSize — fix manually"
            )
        print(f"[plasma-axion-folder-resize] skip {path.name} autoShrink")
        return
    if "getAllowedFolderSizes(FolderIcon" not in text:
        raise SystemExit(f"{path}: getAllowedFolderSizes missing — run patch_workspace first")
    bridge = (
        "                new CellAndSpan(targetCellX, targetCellY, targetSpanX, targetSpanY),\n"
        "                direction);\n"
        "    }\n"
        "\n"
        "    public boolean resizeFolder(FolderIcon folderIcon, CellAndSpan target, int[] direction) {"
    )
    if bridge not in text:
        raise SystemExit(f"{path}: resizeFolderToSize→resizeFolder bridge missing")
    block = f"""                new CellAndSpan(targetCellX, targetCellY, targetSpanX, targetSpanY),
                direction);
    }}

    // {MARKER} auto-shrink (Axion)
    private android.graphics.Point findAutoShrinkFolderSize(FolderIcon folderIcon) {{
        if (folderIcon == null) return null;
        if (!(folderIcon.getLayoutParams() instanceof CellLayoutLayoutParams lp)) return null;
        if (!(folderIcon.getTag() instanceof FolderInfo folderInfo)) return null;
        if (folderInfo.container != CONTAINER_DESKTOP
                || folderInfo.getContents().size() <= 1) return null;

        CellLayout cellLayout = getParentCellLayoutForView(folderIcon);
        if (cellLayout == null) return null;

        android.graphics.Rect currentBounds = new android.graphics.Rect();
        cellLayout.cellToRect(
                lp.getCellX(), lp.getCellY(), lp.cellHSpan, lp.cellVSpan, currentBounds);

        FolderPreviewLayout.GridUsage usage =
                folderIcon.calculateWorkspacePreviewGridUsage(
                        currentBounds.width(),
                        currentBounds.height(),
                        lp.cellHSpan,
                        lp.cellVSpan);

        boolean canShrinkX = lp.cellHSpan > 1 && usage.getHasEmptyColumns();
        boolean canShrinkY = lp.cellVSpan > 1 && usage.getHasEmptyRows();
        if (!canShrinkX && !canShrinkY) return null;

        android.graphics.Point bestSize = null;
        int bestArea = -1;
        int bestSpanReduction = Integer.MAX_VALUE;

        for (android.graphics.Point candidate : getAllowedFolderSizes(folderIcon)) {{
            boolean grows = candidate.x > lp.cellHSpan || candidate.y > lp.cellVSpan;
            boolean shrinksX = candidate.x < lp.cellHSpan;
            boolean shrinksY = candidate.y < lp.cellVSpan;
            boolean unchanged = !shrinksX && !shrinksY;
            boolean shrinksUsedAxis =
                    (shrinksX && !canShrinkX) || (shrinksY && !canShrinkY);
            if (grows || unchanged || shrinksUsedAxis) continue;

            int area = candidate.x * candidate.y;
            int spanReduction = lp.cellHSpan - candidate.x + lp.cellVSpan - candidate.y;
            if (area > bestArea
                    || (area == bestArea && spanReduction < bestSpanReduction)) {{
                bestSize = candidate;
                bestArea = area;
                bestSpanReduction = spanReduction;
            }}
        }}
        return bestSize;
    }}

    public boolean autoShrinkFolder(FolderIcon folderIcon) {{
        android.graphics.Point targetSize = findAutoShrinkFolderSize(folderIcon);
        if (targetSize == null) return false;
        if (!(folderIcon.getLayoutParams() instanceof CellLayoutLayoutParams lp)) return false;

        int targetCellX =
                Utilities.isRtl(folderIcon.getResources())
                        ? lp.getCellX() + lp.cellHSpan - targetSize.x
                        : lp.getCellX();
        int targetCellY = lp.getCellY();
        CellAndSpan target = new CellAndSpan(
                targetCellX, targetCellY, targetSize.x, targetSize.y);
        int[] direction = {{
                calculateFolderResizeDirection(
                        lp.getCellX(), lp.cellHSpan, target.cellX, target.spanX),
                calculateFolderResizeDirection(
                        lp.getCellY(), lp.cellVSpan, target.cellY, target.spanY),
        }};
        return resizeFolder(folderIcon, target, direction);
    }}

    public boolean resizeFolder(FolderIcon folderIcon, CellAndSpan target, int[] direction) {{"""
    text = ensure_import(text, "import com.android.launcher3.folder.FolderPreviewLayout;")
    text = text.replace(bridge, block, 1)
    write(path, text)


def patch_folder_close(source: Path) -> None:
    """Remove incorrect every-close autoShrink (Axion only shrinks after item removal)."""
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/folder/Folder.java"
    text = read(path)
    bad = (
        "            // PlasmaOS: Axion folder resize — shrink when preview has empty rows/cols\n"
        "            if (mActivityContext instanceof Launcher launcher) {\n"
        "                launcher.getWorkspace().autoShrinkFolder(mFolderIcon);\n"
        "            }\n"
    )
    if bad in text:
        write(path, text.replace(bad, ""))
        print(f"[plasma-axion-folder-resize] removed every-close autoShrink from {path.name}")
    else:
        print(f"[plasma-axion-folder-resize] skip {path.name} close autoshrink cleanup")


def patch_popup(source: Path) -> None:
    path = (
        source
        / "packages/apps/Launcher3/src/com/android/launcher3/popup"
        / "PopupControllerForExtraHomeScreenItems.kt"
    )
    text = read(path)
    old = """        } else if (AviumLargeFolderManager.isLargeFolderIcon(view)) {
            AviumLargeFolderResizeFrame.showForFolder(view, cellLayout)
        }"""
    new = """        } else if (view is com.android.launcher3.folder.FolderIcon) {
            // PlasmaOS: Axion flexible folder resize — any desktop folder
            AviumLargeFolderResizeFrame.showForFolder(view, cellLayout)
        }"""
    if new.strip() in text or "Axion flexible folder resize" in text:
        print(f"[plasma-axion-folder-resize] skip {path.name}")
        return
    if old not in text:
        # Already maybe FolderIcon without isLargeFolder
        if "AviumLargeFolderResizeFrame.showForFolder" in text:
            text2 = text.replace(
                "AviumLargeFolderManager.isLargeFolderIcon(view)",
                "view is com.android.launcher3.folder.FolderIcon",
            )
            if text2 != text:
                write(path, text2)
                return
        raise SystemExit(f"{path}: popup resize anchor missing")
    write(path, text.replace(old, new, 1))


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1]).resolve()
    sync_preview_layout(source)
    patch_cell_layout(source)
    patch_workspace(source)
    patch_workspace_autoshrink(source)
    patch_folder_icon(source)
    patch_folder_close(source)
    patch_popup(source)
    print("[plasma-axion-folder-resize] done")


if __name__ == "__main__":
    main()
