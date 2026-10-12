/*
 * Copyright (C) 2026 PlasmaAOSP
 *
 * Bridge Axion FolderPreviewLayout.GridUsage for Voltage FolderIcon
 * (without full PreviewItemManager rewrite).
 */
package org.avium.launcher.folder;

import android.graphics.RectF;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.folder.FolderIcon;
import com.android.launcher3.folder.FolderPreviewLayout;
import com.android.launcher3.views.ActivityContext;

/**
 * PlasmaOS: Axion-compatible preview grid usage for auto-shrink.
 */
public final class AviumLargeFolderPreviewUsage {

    private AviumLargeFolderPreviewUsage() {}

    public static FolderPreviewLayout.GridUsage calculate(
            FolderIcon folderIcon,
            int availableSpaceX,
            int availableSpaceY,
            int spanX,
            int spanY) {
        if (folderIcon == null || folderIcon.mInfo == null
                || availableSpaceX <= 0 || availableSpaceY <= 0
                || spanX <= 0 || spanY <= 0) {
            return new FolderPreviewLayout.GridUsage(false, false);
        }

        DeviceProfile dp =
                ActivityContext.lookupContext(folderIcon.getContext()).getDeviceProfile();
        float standardIconSize = dp.getWorkspaceProfile().getIconSizePx();
        float density = standardIconSize / 60f;
        RectF backgroundBounds = new RectF(0, 0, availableSpaceX, availableSpaceY);
        FolderPreviewLayout.Grid grid =
                calculateWorkspacePreviewGrid(backgroundBounds, spanX, spanY, standardIconSize, density);
        return FolderPreviewLayout.calculateGridUsage(
                folderIcon.mInfo.getContents().size(), grid);
    }

    /** Mirrors Axion PreviewItemManager.calculateWorkspacePreviewGrid. */
    static FolderPreviewLayout.Grid calculateWorkspacePreviewGrid(
            RectF backgroundBounds,
            int spanX,
            int spanY,
            float standardIconSize,
            float density) {
        if (spanX == 1 && spanY == 1) {
            int cols = 2;
            int rows = 2;
            float padding = Math.round(5f * density);
            float availW = Math.max(0f, backgroundBounds.width() - 2 * padding);
            float availH = Math.max(0f, backgroundBounds.height() - 2 * padding);
            float cellW = availW / cols;
            float cellH = availH / rows;
            float itemSize = Math.min(cellW * 0.85f, cellH * 0.85f);
            float columnGap = cellW - itemSize;
            float rowGap = cellH - itemSize;
            float totalW = cols * itemSize + (cols - 1) * columnGap;
            float totalH = rows * itemSize + (rows - 1) * rowGap;
            float startX = backgroundBounds.left + (backgroundBounds.width() - totalW) / 2f;
            float startY = backgroundBounds.top + (backgroundBounds.height() - totalH) / 2f;
            return new FolderPreviewLayout.Grid(
                    cols, rows, startX, startY, itemSize, columnGap, rowGap);
        }

        int cols = (spanX == 1) ? 1 : (spanX == 2 ? 3 : Math.max(3, spanX));
        int rows = (spanY == 1) ? 1 : (spanY == 2 ? 3 : Math.max(3, spanY));

        float bgSizeW = backgroundBounds.width();
        float bgSizeH = backgroundBounds.height();
        float targetItemSize = standardIconSize * 0.67f;
        float maxItemW = (bgSizeW - Math.round(12f * density)) / cols;
        float maxItemH = (bgSizeH - Math.round(12f * density)) / rows;
        float itemSize = Math.min(targetItemSize, Math.min(maxItemW, maxItemH));

        float totalItemW = cols * itemSize;
        float totalItemH = rows * itemSize;
        float columnGap = cols > 1
                ? Math.max(0f, (bgSizeW - Math.round(16f * density) - totalItemW) / (cols - 1))
                : 0f;
        float rowGap = rows > 1
                ? Math.max(0f, (bgSizeH - Math.round(16f * density) - totalItemH) / (rows - 1))
                : 0f;
        float totalGridW = cols * itemSize + (cols - 1) * columnGap;
        float totalGridH = rows * itemSize + (rows - 1) * rowGap;
        float startX = backgroundBounds.left + (bgSizeW - totalGridW) / 2f;
        float startY = backgroundBounds.top + (bgSizeH - totalGridH) / 2f;
        return new FolderPreviewLayout.Grid(
                cols, rows, startX, startY, itemSize, columnGap, rowGap);
    }
}
