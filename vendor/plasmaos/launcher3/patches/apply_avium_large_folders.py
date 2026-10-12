#!/usr/bin/env python3
"""Integrate Avium/Axion variable-size large folders into Voltage Launcher3."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VENDOR_LAUNCHER = ROOT / "launcher3"
FOLDER_SRC = VENDOR_LAUNCHER / "src" / "org" / "avium" / "launcher" / "folder"
OVERLAY = VENDOR_LAUNCHER / "overlays" / "avium-large-folders"
MARKER = "PlasmaOS: Avium large folders"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-avium-large-folders] patched {path}")


def skip(path: Path, text: str) -> bool:
    if MARKER in text:
        print(f"[plasma-avium-large-folders] skip {path.name} (already patched)")
        return True
    return False


def sync_vendor_files(source: Path) -> None:
    l3 = source / "packages/apps/Launcher3"
    dst_folder = l3 / "src/org/avium/launcher/folder"
    dst_folder.mkdir(parents=True, exist_ok=True)
    if not FOLDER_SRC.is_dir():
        raise SystemExit(f"missing vendor folder sources: {FOLDER_SRC}")
    for src in FOLDER_SRC.glob("*"):
        if src.suffix not in (".java", ".kt"):
            continue
        shutil.copy2(src, dst_folder / src.name)
    print(f"[plasma-avium-large-folders] synced org.avium.launcher.folder -> {dst_folder}")

    res = VENDOR_LAUNCHER / "res"
    for rel in (
        "values/avium_folder_strings.xml",
        "values-zh-rCN/avium_folder_strings.xml",
        "drawable/ic_aspect_ratio.xml",
    ):
        src = res / rel
        if src.is_file():
            shutil.copy2(src, l3 / "res" / rel)
    print("[plasma-avium-large-folders] synced launcher res (avium folder)")


def install_overlay(source: Path) -> None:
    l3 = source / "packages/apps/Launcher3"
    overlay = OVERLAY / "FolderAnimationData.kt"
    if not overlay.is_file():
        raise SystemExit(f"missing overlay: {overlay}")
    shutil.copy2(overlay, l3 / "src/com/android/launcher3/folder/FolderAnimationData.kt")
    print(f"[plasma-avium-large-folders] installed overlay FolderAnimationData.kt")


def patch_cell_layout(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/CellLayout.java"
    text = read(path)
    if skip(path, text):
        return
    anchor = "    public ReorderAlgorithm createReorderAlgorithm() {\n"
    block = f"""
    // {MARKER}
    public boolean createAreaForAviumLargeFolder(View child, int spanX, int spanY) {{
        if (!(child.getLayoutParams() instanceof CellLayoutLayoutParams lp)) {{
            return false;
        }}
        int[] direction = {{spanX >= lp.cellHSpan ? 1 : -1, spanY >= lp.cellVSpan ? 1 : -1}};
        return createAreaForResize(lp.getCellX(), lp.getCellY(), spanX, spanY, child, direction,
                true);
    }}

    public boolean createAreaForAviumLargeFolderResize(int cellX, int cellY, int spanX, int spanY,
            View child, int[] direction, boolean commit) {{
        return createAreaForResize(cellX, cellY, spanX, spanY, child, direction, commit);
    }}

"""
    idx = text.find(anchor)
    if idx < 0:
        raise SystemExit(f"{path}: createReorderAlgorithm anchor missing")
    text = text[:idx] + block + text[idx:]
    write(path, text)


def patch_folder_icon(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/folder/FolderIcon.java"
    text = read(path)
    if skip(path, text):
        return

    imp = "import java.util.function.Predicate;\n\n"
    block = (
        "import java.util.function.Predicate;\n\n"
        f"import org.avium.launcher.folder.AviumLargeFolderIconRenderer;\n"
        f"import org.avium.launcher.folder.AviumLargeFolderManager;\n\n"
    )
    if imp not in text:
        raise SystemExit(f"{path}: imports anchor missing")
    text = text.replace(imp, block, 1)

    anchor = "    private float mScaleForReorderBounce = 1f;\n\n"
    insert = anchor + (
        "    private final AviumLargeFolderIconRenderer mLargeFolderIconRenderer =\n"
        "            new AviumLargeFolderIconRenderer();\n\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: reorder bounce field missing")
    text = text.replace(anchor, insert, 1)

    anchor = "        icon.updatePreviewItems(false);\n\n        return icon;\n"
    repl = (
        "        icon.updatePreviewItems(false);\n"
        "        AviumLargeFolderManager.syncIconState(icon);\n\n        return icon;\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "    public void animateBgShadowAndStroke() {\n        mBackground.fadeInBackgroundShadow();\n"
    repl = (
        "    public void animateBgShadowAndStroke() {\n"
        "        if (AviumLargeFolderManager.isLargeFolder(mInfo)) {\n"
        "            return;\n"
        "        }\n"
        "        mBackground.fadeInBackgroundShadow();\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "    public void getPreviewBounds(Rect outBounds) {\n        mPreviewItemManager.recomputePreviewDrawingParams();\n"
    repl = (
        "    public void getPreviewBounds(Rect outBounds) {\n"
        "        if (AviumLargeFolderManager.isLargeFolder(mInfo)) {\n"
        "            AviumLargeFolderManager.getIconBounds(this, outBounds);\n"
        "            return;\n"
        "        }\n"
        "        mPreviewItemManager.recomputePreviewDrawingParams();\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "        super.dispatchDraw(canvas);\n\n        if (!mBackgroundIsVisible) return;\n\n        mPreviewItemManager.recomputePreviewDrawingParams();\n"
    repl = (
        "        super.dispatchDraw(canvas);\n\n        if (!mBackgroundIsVisible) return;\n\n"
        "        if (mLargeFolderIconRenderer.draw(canvas, this)) {\n"
        "            drawDot(canvas);\n"
        "            return;\n"
        "        }\n\n        mPreviewItemManager.recomputePreviewDrawingParams();\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {\n        boolean shouldShowLabel = mFolderName.shouldShowLabel();\n"
    repl = (
        "    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {\n"
        "        if (AviumLargeFolderManager.isLargeFolder(mInfo)) {\n"
        "            setPadding(getPaddingLeft(), 0, getPaddingRight(), getPaddingBottom());\n"
        "            super.onMeasure(widthMeasureSpec, heightMeasureSpec);\n"
        "            return;\n"
        "        }\n"
        "        boolean shouldShowLabel = mFolderName.shouldShowLabel();\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "    public void updatePreviewItems(Predicate<ItemInfo> itemCheck) {\n        mPreviewItemManager.updatePreviewItems(itemCheck);\n    }\n"
    repl = (
        "    public void updatePreviewItems(Predicate<ItemInfo> itemCheck) {\n"
        "        mPreviewItemManager.updatePreviewItems(itemCheck);\n"
        "        mLargeFolderIconRenderer.clearIconCache();\n"
        "    }\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "    public void onItemsChanged(boolean animate) {\n        updatePreviewItems(false);\n        updateDotInfo();\n"
    repl = (
        "    public void onItemsChanged(boolean animate) {\n"
        "        mLargeFolderIconRenderer.clearIconCache();\n"
        "        updatePreviewItems(false);\n"
        "        updateDotInfo();\n"
        "        AviumLargeFolderManager.syncIconState(this);\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "    public boolean onTouchEvent(MotionEvent event) {\n        return onDelegateTouchEvent(event);\n    }\n"
    repl = (
        "    public boolean onTouchEvent(MotionEvent event) {\n"
        "        if (event.getAction() == MotionEvent.ACTION_UP\n"
        "                && !mLongPressHelper.hasPerformedLongPress()\n"
        "                && AviumLargeFolderManager.handleTouchUp(this, event)) {\n"
        "            setPressed(false);\n"
        "            mLongPressHelper.cancelLongPress();\n"
        "            return true;\n"
        "        }\n"
        "        return onDelegateTouchEvent(event);\n"
        "    }\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "    public void drawLeaveBehindIfExists() {\n        if (getParent() instanceof FolderIconParent) {\n"
    repl = (
        "    public void drawLeaveBehindIfExists() {\n"
        "        if (AviumLargeFolderManager.isLargeFolder(mInfo)) {\n"
        "            return;\n"
        "        }\n"
        "        if (getParent() instanceof FolderIconParent) {\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "    public void onFolderClose(int currentPage) {\n        mPreviewItemManager.onFolderClose(currentPage);\n    }\n"
    repl = (
        "    public void onFolderClose(int currentPage) {\n"
        "        if (AviumLargeFolderManager.isLargeFolder(mInfo)) {\n"
        "            return;\n"
        "        }\n"
        "        mPreviewItemManager.onFolderClose(currentPage);\n"
        "    }\n"
    )
    text = text.replace(anchor, repl, 1)

    if MARKER not in text:
        text = text.replace(
            "public class FolderIcon extends FrameLayout",
            f"// {MARKER}\npublic class FolderIcon extends FrameLayout",
            1,
        )
    write(path, text)


def patch_folder_java(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/folder/Folder.java"
    text = read(path)
    if skip(path, text):
        return

    imp = "import java.util.stream.Stream;\n\n"
    block = (
        "import java.util.stream.Stream;\n\n"
        f"import org.avium.launcher.folder.AviumLargeFolderManager;\n\n"
    )
    text = text.replace(imp, block, 1)

    anchor = (
        "        AnimatorSet animatorSet = getFolderAnimationManager()\n"
        "                .createAnimatorSet(/* isOpening */ true);\n\n"
        "        animatorSet.addListener(new AnimatorListenerAdapter() {\n"
        "            @Override\n"
        "            public void onAnimationStart(Animator animation) {\n"
        "                if (Flags.enableExpressiveFolderExpansion()) {\n"
        "                    Trace.beginSection(\"FolderSpringAnimationOpen\");\n"
        "                }\n"
        "                mFolderIcon.setIconVisible(false);\n"
        "                mFolderIcon.drawLeaveBehindIfExists();\n"
        "            }\n\n"
        "            @Override\n"
        "            public void onAnimationEnd(Animator animation) {\n"
        "                if (Flags.enableExpressiveFolderExpansion()) {\n"
    )
    repl = (
        "        boolean isAviumLargeFolder = AviumLargeFolderManager.isLargeFolder(mInfo);\n"
        "        AnimatorSet animatorSet = getFolderAnimationManager()\n"
        "                .createAnimatorSet(/* isOpening */ true);\n"
        "        if (isAviumLargeFolder) {\n"
        "            AviumLargeFolderManager.hideIconForOpenAnimation(mFolderIcon);\n"
        "        }\n\n"
        "        animatorSet.addListener(new AnimatorListenerAdapter() {\n"
        "            @Override\n"
        "            public void onAnimationStart(Animator animation) {\n"
        "                if (isAviumLargeFolder) {\n"
        "                    AviumLargeFolderManager.hideIconForOpenAnimation(mFolderIcon);\n"
        "                } else {\n"
        "                    if (Flags.enableExpressiveFolderExpansion()) {\n"
        "                        Trace.beginSection(\"FolderSpringAnimationOpen\");\n"
        "                    }\n"
        "                    mFolderIcon.setIconVisible(false);\n"
        "                    mFolderIcon.drawLeaveBehindIfExists();\n"
        "                }\n"
        "            }\n\n"
        "            @Override\n"
        "            public void onAnimationEnd(Animator animation) {\n"
        "                if (Flags.enableExpressiveFolderExpansion()) {\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: animateOpen anchor missing")
    text = text.replace(anchor, repl, 1)

    anchor = (
        "            if (wasAnimated) {\n"
        "                mFolderIcon.animateBgShadowAndStroke();\n"
        "                mFolderIcon.onFolderClose(mContent.getCurrentPage());\n"
    )
    repl = (
        "            AviumLargeFolderManager.syncIconState(mFolderIcon);\n"
        "            if (wasAnimated) {\n"
        "                if (AviumLargeFolderManager.isLargeFolder(mInfo)) {\n"
        "                    AviumLargeFolderManager.prepareIconForTransition(mFolderIcon);\n"
        "                } else {\n"
        "                    mFolderIcon.animateBgShadowAndStroke();\n"
        "                    mFolderIcon.onFolderClose(mContent.getCurrentPage());\n"
        "                }\n"
    )
    text = text.replace(anchor, repl, 1)

    if MARKER not in text:
        text = text.replace("public class Folder extends", f"// {MARKER}\npublic class Folder extends", 1)
    write(path, text)


def patch_workspace(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/Workspace.java"
    text = read(path)
    if skip(path, text):
        return

    imp = "import com.android.launcher3.widget.PendingAddShortcutInfo;\n\n"
    block = (
        "import com.android.launcher3.widget.PendingAddShortcutInfo;\n\n"
        f"import org.avium.launcher.folder.AviumLargeFolderDropPolicy;\n\n"
    )
    text = text.replace(imp, block, 1)

    anchor = (
        "    boolean willAddToExistingUserFolder(ItemInfo dragInfo, CellLayout target, int[] targetCell,\n"
        "                                        float distance) {\n"
        "        if (distance > target.getFolderCreationRadius(targetCell)) return false;\n"
        "        View dropOverView = target.getChildAt(targetCell[0], targetCell[1]);\n"
        "        return willAddToExistingUserFolder(dragInfo, dropOverView);\n"
        "    }\n"
    )
    repl = (
        "    boolean willAddToExistingUserFolder(ItemInfo dragInfo, CellLayout target, int[] targetCell,\n"
        "                                        float distance) {\n"
        "        View dropOverView = target.getChildAt(targetCell[0], targetCell[1]);\n"
        "        if (!AviumLargeFolderDropPolicy.isWithinAddToFolderDistance(\n"
        "                target, targetCell, distance, dropOverView)) {\n"
        "            return false;\n"
        "        }\n"
        "        return willAddToExistingUserFolder(dragInfo, dropOverView);\n"
        "    }\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: willAddToExistingUserFolder anchor missing")
    text = text.replace(anchor, repl, 1)

    if MARKER not in text:
        text = text.replace("public class Workspace", f"// {MARKER}\npublic class Workspace", 1)
    
    # Axion/Avium: complete drop + hover policy (Voltage API)
    old_add = (
        "    boolean addToExistingFolderIfNecessary(View newView, CellLayout target, int[] targetCell,\n"
        "            float distance, DragObject d, boolean external) {\n"
        "        if (distance > target.getFolderCreationRadius(targetCell)) return false;\n"
        "\n"
        "        View dropOverView = target.getChildAt(targetCell[0], targetCell[1]);\n"
        "        if (!mAddToExistingFolderOnDrop) return false;\n"
        "        mAddToExistingFolderOnDrop = false;\n"
        "\n"
        "        return addToExistingFolder(dropOverView, d, external);\n"
        "    }"
    )
    new_add = (
        "    boolean addToExistingFolderIfNecessary(View newView, CellLayout target, int[] targetCell,\n"
        "            float distance, DragObject d, boolean external) {\n"
        "        // PlasmaOS: Avium large folders — Axion/Avium drop distance policy\n"
        "        View dropOverView = target.getChildAt(targetCell[0], targetCell[1]);\n"
        "        if (!AviumLargeFolderDropPolicy.isWithinAddToFolderDistance(\n"
        "                target, targetCell, distance, dropOverView)) {\n"
        "            return false;\n"
        "        }\n"
        "        if (!mAddToExistingFolderOnDrop) return false;\n"
        "        mAddToExistingFolderOnDrop = false;\n"
        "\n"
        "        return addToExistingFolder(dropOverView, d, external);\n"
        "    }"
    )
    if old_add in text:
        text = text.replace(old_add, new_add, 1)

    old_fb = (
        "    private void manageFolderFeedback(float distance, DragObject dragObject) {\n"
        "        if (distance > mDragTargetLayout.getFolderCreationRadius(mTargetCell)) {\n"
        "            if ((mDragMode == DRAG_MODE_ADD_TO_FOLDER\n"
        "                    || mDragMode == DRAG_MODE_CREATE_FOLDER)) {\n"
        "                setDragMode(DRAG_MODE_NONE);\n"
        "            }\n"
        "            return;\n"
        "        }\n"
        "\n"
        "        mDragOverView = mDragTargetLayout.getChildAt(mTargetCell[0], mTargetCell[1]);\n"
        "        ItemInfo info = dragObject.dragInfo;"
    )
    new_fb = (
        "    private void manageFolderFeedback(float distance, DragObject dragObject) {\n"
        "        // PlasmaOS: Avium large folders — Axion/Avium hover/drop feedback policy\n"
        "        mDragOverView = mDragTargetLayout.getChildAt(mTargetCell[0], mTargetCell[1]);\n"
        "        if (!AviumLargeFolderDropPolicy.isWithinAddToFolderDistance(\n"
        "                mDragTargetLayout, mTargetCell, distance, mDragOverView)) {\n"
        "            if ((mDragMode == DRAG_MODE_ADD_TO_FOLDER\n"
        "                    || mDragMode == DRAG_MODE_CREATE_FOLDER)) {\n"
        "                setDragMode(DRAG_MODE_NONE);\n"
        "            }\n"
        "            return;\n"
        "        }\n"
        "\n"
        "        ItemInfo info = dragObject.dragInfo;"
    )
    if old_fb in text:
        text = text.replace(old_fb, new_fb, 1)

    write(path, text)


def patch_popup_data_source(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/popup/PopupDataSource.kt"
    text = read(path)
    if skip(path, text):
        return

    imp = "import com.android.launcher3.model.data.ItemInfo\n"
    block = (
        "import com.android.launcher3.model.data.FolderInfo\n"
        "import com.android.launcher3.model.data.ItemInfo\n"
        "import org.avium.launcher.folder.AviumFolderSizeSheet\n"
        "import org.avium.launcher.folder.AviumLargeFolderManager\n"
        "import org.avium.launcher.folder.AviumLargeFolderSizer\n"
    )
    text = text.replace(imp, block, 1)

    anchor = "object PopupDataSource {\n\n    // Popup data for remove shortcut.\n"
    repl = (
        f"// {MARKER}\nobject PopupDataSource {{\n\n"
        "    val folderEnlargePopupData =\n"
        "        PopupData(\n"
        "            iconResId = R.drawable.ic_aspect_ratio,\n"
        "            labelResId = R.string.avium_folder_action_enlarge,\n"
        "            category = PopupCategory.SYSTEM_SHORTCUT_FIXED,\n"
        "            popupAction = AviumLargeFolderSizer::enlargeFolder,\n"
        "        )\n\n"
        "    val folderShrinkPopupData =\n"
        "        PopupData(\n"
        "            iconResId = R.drawable.ic_aspect_ratio,\n"
        "            labelResId = R.string.avium_folder_action_shrink,\n"
        "            category = PopupCategory.SYSTEM_SHORTCUT_FIXED,\n"
        "            popupAction = AviumLargeFolderSizer::shrinkFolder,\n"
        "        )\n\n"
        "    val folderEditPopupData =\n"
        "        PopupData(\n"
        "            iconResId = R.drawable.gm_edit_24,\n"
        "            labelResId = R.string.avium_folder_action_edit,\n"
        "            category = PopupCategory.SYSTEM_SHORTCUT_FIXED,\n"
        "            popupAction = AviumFolderSizeSheet::show,\n"
        "        )\n\n"
        "    // Popup data for remove shortcut.\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = (
        "object FolderSystemShortcuts : PopupDataMapper {\n\n"
        "    override fun getPopupDataByItemInfo(itemInfo: ItemInfo): List<PopupData>? =\n"
        "        if (itemInfo.itemType == ITEM_TYPE_FOLDER) listOf(PopupDataSource.removePopupData) else null\n"
        "}\n"
    )
    repl = (
        "object FolderSystemShortcuts : PopupDataMapper {\n\n"
        "    override fun getPopupDataByItemInfo(itemInfo: ItemInfo): List<PopupData>? {\n"
        "        if (itemInfo.itemType != ITEM_TYPE_FOLDER) return null\n"
        "        val folderInfo = itemInfo as FolderInfo\n"
        "        return buildList {\n"
        "            if (AviumLargeFolderManager.isLargeFolder(folderInfo)) {\n"
        "                add(PopupDataSource.folderShrinkPopupData)\n"
        "            } else {\n"
        "                add(PopupDataSource.folderEnlargePopupData)\n"
        "            }\n"
        "            add(PopupDataSource.folderEditPopupData)\n"
        "            add(PopupDataSource.removePopupData)\n"
        "        }\n"
        "    }\n"
        "}\n"
    )
    text = text.replace(anchor, repl, 1)
    write(path, text)


def patch_popup_controller_extra(source: Path) -> None:
    path = (
        source
        / "packages/apps/Launcher3/src/com/android/launcher3/popup/PopupControllerForExtraHomeScreenItems.kt"
    )
    text = read(path)
    if skip(path, text):
        return

    imp = "import com.android.launcher3.widget.LauncherAppWidgetHostView\n\n"
    block = (
        "import com.android.launcher3.widget.LauncherAppWidgetHostView\n"
        "import org.avium.launcher.folder.AviumLargeFolderManager\n"
        "import org.avium.launcher.folder.AviumLargeFolderResizeFrame\n\n"
    )
    text = text.replace(imp, block, 1)

    anchor = (
        "        if (resizeStrategy.shouldShowResizeFrame(itemInfo, view, cellLayout)) {\n"
        "            AppWidgetResizeFrame.showForWidget(view as LauncherAppWidgetHostView?, cellLayout)\n"
        "        }\n"
    )
    repl = (
        "        if (resizeStrategy.shouldShowResizeFrame(itemInfo, view, cellLayout)) {\n"
        "            AppWidgetResizeFrame.showForWidget(view as LauncherAppWidgetHostView?, cellLayout)\n"
        "        } else if (AviumLargeFolderManager.isLargeFolderIcon(view)) {\n"
        "            AviumLargeFolderResizeFrame.showForFolder(view, cellLayout)\n"
        "        }\n"
    )
    text = text.replace(anchor, repl, 1)
    write(path, text)


def patch_workspace_item_processor(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/model/WorkspaceItemProcessor.kt"
    text = read(path)
    if skip(path, text):
        return

    imp = "import com.android.launcher3.widget.WidgetInflater\n"
    block = (
        "import com.android.launcher3.widget.WidgetInflater\n"
        "import org.avium.launcher.folder.AviumLargeFolderModelPolicy\n"
    )
    text = text.replace(imp, block, 1)

    anchor = (
        "        collection.spanX = 1\n"
        "        collection.spanY = 1\n"
        "        if (collection is FolderInfo) {\n"
        "            collection.options = c.options\n"
        "        } else {\n"
    )
    repl = (
        "        collection.spanX = 1\n"
        "        collection.spanY = 1\n"
        "        if (collection is FolderInfo) {\n"
        "            collection.options = c.options\n"
        "            AviumLargeFolderModelPolicy.applyLoadedSpan(collection, c.spanX, c.spanY)\n"
        "            if (\n"
        "                AviumLargeFolderModelPolicy.shrinkIfOutsideGrid(\n"
        "                    collection,\n"
        "                    idp.numColumns,\n"
        "                    idp.numRows,\n"
        "                )\n"
        "            ) {\n"
        "                c.updater()\n"
        "                    .put(Favorites.OPTIONS, collection.options)\n"
        "                    .put(Favorites.SPANX, collection.spanX)\n"
        "                    .put(Favorites.SPANY, collection.spanY)\n"
        "                    .commit()\n"
        "            }\n"
        "        } else {\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = (
        "                if (\n"
        "                    info is WorkspaceItemInfo &&\n"
        "                        info.matchingLookupFlag.isVisuallyLessThan(Favorites.DESKTOP_ICON_FLAG) &&\n"
        "                        info.itemType == Favorites.ITEM_TYPE_APPLICATION &&\n"
        "                        verifiers.any { it.isItemInPreview(info.rank) }\n"
        "                ) {\n"
        "                    iconCache.getTitleAndIcon(info, Favorites.DESKTOP_ICON_FLAG)\n"
        "                }\n"
    )
    repl = (
        "                if (\n"
        "                    info is WorkspaceItemInfo &&\n"
        "                        AviumLargeFolderModelPolicy.shouldLoadHighResIcon(\n"
        "                            itemInfo,\n"
        "                            info,\n"
        "                            verifiers.any { it.isItemInPreview(info.rank) },\n"
        "                        )\n"
        "                ) {\n"
        "                    iconCache.getTitleAndIcon(info, Favorites.DESKTOP_ICON_FLAG)\n"
        "                }\n"
    )
    text = text.replace(anchor, repl, 1)

    if MARKER not in text:
        text = text.replace(
            "class WorkspaceItemProcessor",
            f"// {MARKER}\nclass WorkspaceItemProcessor",
            1,
        )
    write(path, text)


def patch_folder_animation_spring_builder_manager(source: Path) -> None:
    path = (
        source
        / "packages/apps/Launcher3/src/com/android/launcher3/folder/FolderAnimationSpringBuilderManager.kt"
    )
    text = read(path)
    if skip(path, text):
        return

    imp = "import com.android.launcher3.graphics.ShapeDelegate\n\n"
    block = (
        "import com.android.launcher3.graphics.ShapeDelegate\n"
        "import org.avium.launcher.folder.AviumLargeFolderAnimationHelper\n"
        "import org.avium.launcher.folder.AviumLargeFolderManager\n\n"
    )
    text = text.replace(imp, block, 1)

    anchor = (
        "        val iconAnimData: List<IconAnimationData> = folder.getIconAnimationDataList(folderAnimData)\n"
        "        return FolderSpringAnimatorSet.build(\n"
    )
    repl = (
        "        val iconAnimData: List<IconAnimationData> =\n"
        "            if (AviumLargeFolderManager.isLargeFolder(folder.mInfo)) {\n"
        "                emptyList()\n"
        "            } else {\n"
        "                folder.getIconAnimationDataList(folderAnimData)\n"
        "            }\n"
        "        return FolderSpringAnimatorSet.build(\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = (
        "        fun getPreviewIconsOnPage(folder: Folder, page: Int): List<View> {\n"
        "            return createFolderGridOrganizer(folder.mActivityContext.deviceProfile)\n"
    )
    repl = (
        "        fun getPreviewIconsOnPage(folder: Folder, page: Int): List<View> {\n"
        "            AviumLargeFolderAnimationHelper.getPreviewIconsOnPage(folder, page)?.let {\n"
        "                return it\n"
        "            }\n"
        "            return createFolderGridOrganizer(folder.mActivityContext.deviceProfile)\n"
    )
    text = text.replace(anchor, repl, 1)
    write(path, text)


def patch_folder_spring_animator_set(source: Path) -> None:
    path = source / "packages/apps/Launcher3/src/com/android/launcher3/folder/FolderSpringAnimatorSet.kt"
    text = read(path)
    if skip(path, text):
        return

    imp = "import com.android.launcher3.util.Themes\n\n"
    block = (
        "import com.android.launcher3.util.Themes\n"
        "import org.avium.launcher.folder.AviumLargeFolderManager\n\n"
    )
    text = text.replace(imp, block, 1)

    anchor = "            val animatorSet = AnimatorSet()\n            setupFolder(folder, folderAnimData)\n"
    repl = (
        "            val animatorSet = AnimatorSet()\n"
        "            if (AviumLargeFolderManager.isLargeFolder(folder.mInfo)) {\n"
        "                setupLargeFolder(folder, folderAnimData)\n"
        "                addLargeFolderContainerAnimators(folder, animatorSet, folderAnimData)\n"
        "                addAlphaAndColorAnimators(folder, animatorSet, folderAnimData)\n"
        "                addWorkspaceAnimators(\n"
        "                    folder.context,\n"
        "                    animatorSet,\n"
        "                    folderAnimData.isOpening,\n"
        "                    launcherDelegate,\n"
        "                )\n"
        "                launcherDelegate.launcher?.depthController?.folderZoom?.let {\n"
        "                    addWallpaperZoomAnimator(\n"
        "                        folder.context, animatorSet, folderAnimData.isOpening, it)\n"
        "                }\n"
        "                return FolderSpringAnimatorSet(animatorSet)\n"
        "            }\n"
        "            setupFolder(folder, folderAnimData)\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "        private fun setupFolder(folder: Folder, folderAnimationData: FolderAnimationData) {\n"
    large_methods = f"""
        // {MARKER}
        private fun setupLargeFolder(folder: Folder, animationData: FolderAnimationData) {{
            val isOpening = animationData.isOpening
            folder.apply {{
                pivotX = 0f
                pivotY = animationData.contentTopOffset.toFloat()
                alpha = 1f
                scaleX = if (isOpening) animationData.backgroundScaleX else 1f
                scaleY = if (isOpening) animationData.backgroundScaleY else 1f
                translationX = if (isOpening) animationData.backgroundXDistance else 0f
                translationY = if (isOpening) animationData.backgroundYDistance else 0f
            }}
            folder.content.apply {{
                alpha = if (isOpening) 0f else 1f
                scaleX = 1f
                scaleY = 1f
                pivotX = 0f
                pivotY = 0f
            }}
            folder.mFooter.apply {{
                scaleX = 1f
                scaleY = 1f
                pivotX = 0f
                pivotY = 0f
            }}
            folder.iconsInReadingOrder.forEach {{ icon ->
                icon.alpha = 1f
                icon.translationX = 0f
                icon.translationY = 0f
                icon.scaleX = 1f
                icon.scaleY = 1f
            }}
        }}

        private fun addLargeFolderContainerAnimators(
            folder: Folder,
            animatorSet: AnimatorSet,
            animationData: FolderAnimationData,
        ) {{
            val isOpening = animationData.isOpening
            playSpringAnimation(
                context = folder.context,
                animatorSet = animatorSet,
                isOpening = isOpening,
                startDelay = 0,
                stiffness = STIFFNESS_SHAPE_POSITION,
                damping = DAMPING_SHAPE_POSITION,
                startValue = 0f,
                endValue = 1f,
                minVisibleChange = MIN_VISIBLE_CHANGE_ALPHA,
                property = LauncherAnimUtils.VIEW_ALPHA,
                view = folder.content,
            )
            playSpringAnimation(
                context = folder.context,
                animatorSet = animatorSet,
                isOpening = isOpening,
                startDelay = 0,
                stiffness = STIFFNESS_SHAPE_POSITION,
                damping = DAMPING_SHAPE_POSITION,
                startValue = animationData.backgroundXDistance,
                endValue = 0f,
                minVisibleChange = MIN_VISIBLE_CHANGE_PIXELS,
                property = LauncherAnimUtils.VIEW_TRANSLATE_X,
                view = folder,
            )
            playSpringAnimation(
                context = folder.context,
                animatorSet = animatorSet,
                isOpening = isOpening,
                startDelay = 0,
                stiffness = STIFFNESS_SHAPE_POSITION,
                damping = DAMPING_SHAPE_POSITION,
                startValue = animationData.backgroundYDistance,
                endValue = 0f,
                minVisibleChange = MIN_VISIBLE_CHANGE_PIXELS,
                property = LauncherAnimUtils.VIEW_TRANSLATE_Y,
                view = folder,
            )
            playSpringAnimation(
                context = folder.context,
                animatorSet = animatorSet,
                isOpening = isOpening,
                startDelay = 0,
                stiffness = STIFFNESS_SHAPE_POSITION,
                damping = DAMPING_SHAPE_POSITION,
                startValue = animationData.backgroundScaleX,
                endValue = 1f,
                minVisibleChange = MIN_VISIBLE_CHANGE_SCALE,
                property = LauncherAnimUtils.SCALE_PROPERTY,
                view = folder,
            )
            playSpringAnimation(
                context = folder.context,
                animatorSet = animatorSet,
                isOpening = isOpening,
                startDelay = 0,
                stiffness = STIFFNESS_SHAPE_POSITION,
                damping = DAMPING_SHAPE_POSITION,
                startValue = animationData.backgroundScaleY,
                endValue = 1f,
                minVisibleChange = MIN_VISIBLE_CHANGE_SCALE,
                property = LauncherAnimUtils.SCALE_PROPERTY,
                view = folder,
            )
            animatorSet.addListener(
                object : AnimatorListenerAdapter() {{
                    override fun onAnimationEnd(animation: Animator) {{
                        folder.alpha = 1f
                        folder.content.alpha = 1f
                        folder.scaleX = 1f
                        folder.scaleY = 1f
                        folder.translationX = 0f
                        folder.translationY = 0f
                    }}
                }}
            )
        }}

"""
    text = text.replace(anchor, large_methods + anchor, 1)
    write(path, text)


def patch_quickstep_transition_manager(source: Path) -> None:
    path = (
        source
        / "packages/apps/Launcher3/quickstep/src/com/android/launcher3/QuickstepTransitionManager.java"
    )
    text = read(path)
    if skip(path, text):
        return

    imp = "import com.android.launcher3.widget.LauncherAppWidgetHostView;\n\n"
    block = (
        "import com.android.launcher3.widget.LauncherAppWidgetHostView;\n\n"
        "import org.avium.launcher.folder.AviumLargeFolderManager;\n"
        "import org.avium.launcher.folder.AviumLargeFolderTransitionHelper;\n\n"
    )
    if imp in text and MARKER not in text:
        text = text.replace(imp, block, 1)

    anchor = (
        "        for (RemoteAnimationTarget target : targets) {\n"
        "            if (target.mode == MODE_CLOSING) {\n"
        "                runningTaskTarget = target;\n"
        "                isTransluscent = runningTaskTarget.isTranslucent;\n"
        "                break;\n"
        "            }\n"
        "        }\n\n"
        "        // Get floating view and target rect.\n"
    )
    pkg_block = (
        "        String packageName = null;\n"
        "        UserHandle user = null;\n"
        "        if (runningTaskTarget != null && runningTaskTarget.taskInfo != null) {\n"
        "            final ComponentName[] taskInfoActivities = new ComponentName[]{\n"
        "                    runningTaskTarget.taskInfo.baseActivity,\n"
        "                    runningTaskTarget.taskInfo.origActivity,\n"
        "                    runningTaskTarget.taskInfo.realActivity,\n"
        "                    runningTaskTarget.taskInfo.topActivity};\n"
        "            for (ComponentName component : taskInfoActivities) {\n"
        "                if (component != null && component.getPackageName() != null) {\n"
        "                    packageName = component.getPackageName();\n"
        "                    break;\n"
        "                }\n"
        "            }\n"
        "            user = UserHandle.of(runningTaskTarget.taskInfo.userId);\n"
        "        }\n"
        "        launcherView = AviumLargeFolderManager.resolveClosingTarget(\n"
        "                launcherView, packageName, user);\n"
        "        boolean isAviumLargeFolderTarget = false;\n\n"
        "        // Get floating view and target rect.\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: closing animator anchor missing")
    text = text.replace(anchor, anchor.replace("// Get floating view and target rect.\n", pkg_block), 1)

    anchor = (
        "        } else if (launcherView != null && !RemoveAnimationSettingsTracker.INSTANCE.get(\n"
        "                mLauncher).isRemoveAnimationEnabled()) {\n"
    )
    repl = (
        "        } else if (AviumLargeFolderTransitionHelper.getTargetBounds(\n"
        "                mLauncher, launcherView, targetRect)) {\n"
        "            isAviumLargeFolderTarget = true;\n"
        "        } else if (launcherView != null && !RemoveAnimationSettingsTracker.INSTANCE.get(\n"
        "                mLauncher).isRemoveAnimationEnabled()) {\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = (
        "        } else {\n"
        "            // If no floating icon or widget is present, animate the to the default window\n"
        "            // target rect.\n"
        "            anim.addOnUpdateListener(new SpringAnimRunner(\n"
        "                    targets, targetRect, closingWindowStartRectF,\n"
        "                    mLauncher,\n"
        "                    startWindowCornerRadius));\n"
        "        }\n\n"
        "        // Use a fixed velocity to start the animation.\n"
        "        animation.addListener(new AnimatorListenerAdapter() {\n"
        "            @Override\n"
        "            public void onAnimationStart(Animator animation) {\n"
        "                anim.start(mLauncher, mDeviceProfile, velocityPxPerS);\n"
        "            }\n"
        "        });\n"
    )
    repl = (
        "        } else {\n"
        "            AviumLargeFolderTransitionHelper largeFolderTransitionHelper =\n"
        "                    isAviumLargeFolderTarget\n"
        "                            ? new AviumLargeFolderTransitionHelper(launcherView) : null;\n"
        "            // Voltage SpringAnimRunner.getWindowAlpha is private — do not override\n"
        "            SpringAnimRunner runner = isAviumLargeFolderTarget\n"
        "                    ? new SpringAnimRunner(\n"
        "                            targets, targetRect, closingWindowStartRectF,\n"
        "                            mLauncher, startWindowCornerRadius) {\n"
        "                        @Override\n"
        "                        public void onUpdate(RectF currentRectF, float progress) {\n"
        "                            if (largeFolderTransitionHelper != null) {\n"
        "                                largeFolderTransitionHelper.prepare();\n"
        "                            }\n"
        "                            super.onUpdate(currentRectF, progress);\n"
        "                        }\n"
        "                    }\n"
        "                    : new SpringAnimRunner(\n"
        "                            targets, targetRect, closingWindowStartRectF,\n"
        "                            mLauncher, startWindowCornerRadius);\n"
        "            anim.addOnUpdateListener(runner);\n"
        "        }\n\n"
        "        AviumLargeFolderTransitionHelper finalLargeFolderTransitionHelper =\n"
        "                isAviumLargeFolderTarget\n"
        "                        ? new AviumLargeFolderTransitionHelper(launcherView) : null;\n"
        "        boolean finalIsAviumLargeFolderTarget = isAviumLargeFolderTarget;\n"
        "        animation.addListener(new AnimatorListenerAdapter() {\n"
        "            @Override\n"
        "            public void onAnimationStart(Animator animation) {\n"
        "                if (finalIsAviumLargeFolderTarget && finalLargeFolderTransitionHelper != null) {\n"
        "                    finalLargeFolderTransitionHelper.prepare();\n"
        "                }\n"
        "                anim.start(mLauncher, mDeviceProfile, velocityPxPerS);\n"
        "            }\n"
        "\n"
        "            @Override\n"
        "            public void onAnimationEnd(Animator animation) {\n"
        "                if (finalIsAviumLargeFolderTarget && finalLargeFolderTransitionHelper != null) {\n"
        "                    finalLargeFolderTransitionHelper.restoreOnce();\n"
        "                }\n"
        "            }\n"
        "        });\n"
    )
    text = text.replace(anchor, repl, 1)

    if "import android.os.UserHandle;" not in text:
        text = text.replace(
            "import android.os.Bundle;\n",
            "import android.os.Bundle;\nimport android.os.UserHandle;\n",
            1,
        )
    if "import android.content.ComponentName;" not in text:
        text = text.replace(
            "import android.content.Context;\n",
            "import android.content.ComponentName;\nimport android.content.Context;\n",
            1,
        )
    if MARKER not in text:
        text = text.replace(
            "public class QuickstepTransitionManager",
            f"// {MARKER}\npublic class QuickstepTransitionManager",
            1,
        )
    write(path, text)


def patch_launcher_swipe_handler(source: Path) -> None:
    path = source / "packages/apps/Launcher3/quickstep/src/com/android/quickstep/LauncherSwipeHandlerV2.java"
    text = read(path)
    if skip(path, text):
        return

    if "import org.avium.launcher.folder.AviumLargeFolderManager;" not in text:
        text = text.replace(
            "import com.android.launcher3.widget.LauncherAppWidgetHostView;\n",
            "import com.android.launcher3.widget.LauncherAppWidgetHostView;\n"
            "import org.avium.launcher.folder.AviumLargeFolderManager;\n"
            "import org.avium.launcher.folder.AviumLargeFolderTransitionHelper;\n",
            1,
        )
    if "import android.animation.AnimatorListenerAdapter;" not in text:
        text = text.replace(
            "import android.animation.AnimatorSet;\n",
            "import android.animation.Animator;\n"
            "import android.animation.AnimatorListenerAdapter;\n"
            "import android.animation.AnimatorSet;\n",
            1,
        )

    anchor = (
        "        if (workspaceView instanceof LauncherAppWidgetHostView) {\n"
        "            return createWidgetHomeAnimationFactory((LauncherAppWidgetHostView) workspaceView,\n"
        "                    isTargetTranslucent, runningTaskTarget);\n"
        "        }\n"
        "        return createIconHomeAnimationFactory(workspaceView, targetTaskView);\n"
    )
    repl = (
        "        if (workspaceView instanceof LauncherAppWidgetHostView) {\n"
        "            return createWidgetHomeAnimationFactory((LauncherAppWidgetHostView) workspaceView,\n"
        "                    isTargetTranslucent, runningTaskTarget);\n"
        "        }\n"
        "        if (AviumLargeFolderManager.isLargeFolderIcon(workspaceView)) {\n"
        "            return createLargeFolderHomeAnimationFactory(workspaceView);\n"
        "        }\n"
        "        return createIconHomeAnimationFactory(workspaceView, targetTaskView);\n"
    )
    text = text.replace(anchor, repl, 1)

    anchor = "    private HomeAnimationFactory createIconHomeAnimationFactory(\n"
    method = f"""
    // {MARKER}
    private HomeAnimationFactory createLargeFolderHomeAnimationFactory(View workspaceView) {{
        RectF folderLocation = new RectF();
        AviumLargeFolderTransitionHelper.getTargetBounds(mContainer, workspaceView, folderLocation);
        AviumLargeFolderTransitionHelper transitionHelper =
                new AviumLargeFolderTransitionHelper(workspaceView);
        transitionHelper.prepare();

        return new LauncherHomeAnimationFactory() {{
            @Nullable
            private RectF mTargetRect;

            @NonNull
            @Override
            public RectF getWindowTargetRect() {{
                if (mTargetRect == null) {{
                    mTargetRect = new RectF(folderLocation);
                }}
                return mTargetRect;
            }}

            @Override
            public void setAnimation(RectFSpringAnim anim) {{
                super.setAnimation(anim);
                anim.addAnimatorListener(new AnimatorListenerAdapter() {{
                    @Override
                    public void onAnimationStart(Animator animation) {{
                        transitionHelper.prepare();
                    }}

                    @Override
                    public void onAnimationCancel(Animator animation) {{
                        transitionHelper.restoreOnce();
                    }}

                    @Override
                    public void onAnimationEnd(Animator animation) {{
                        transitionHelper.restoreOnce();
                    }}
                }});
            }}

            @Override
            protected float getWindowAlpha(float progress) {{
                return AviumLargeFolderTransitionHelper.getWindowAlpha(progress);
            }}
        }};
    }}

"""
    text = text.replace(anchor, method + anchor, 1)

    if "import android.graphics.RectF;" not in text:
        text = text.replace("import android.graphics.Rect;\n", "import android.graphics.Rect;\nimport android.graphics.RectF;\n", 1)
    write(path, text)


def mirror_to_aurora() -> None:
    """Keep auroraos launcher patch tree in sync (repo convention)."""
    plasma = Path(__file__).resolve()
    aurora = plasma.parents[3] / "auroraos" / "launcher3" / "patches" / "apply_avium_large_folders.py"
    if aurora.parent.is_dir():
        shutil.copy2(plasma, aurora)
        overlay_dst = aurora.parents[1] / "overlays" / "avium-large-folders"
        overlay_dst.mkdir(parents=True, exist_ok=True)
        shutil.copy2(OVERLAY / "FolderAnimationData.kt", overlay_dst / "FolderAnimationData.kt")
        for name in ("AviumLargeFolderTransitionHelper.java", "AviumFolderPopupDataProvider.kt"):
            src = FOLDER_SRC / name
            dst = aurora.parents[1] / "src" / "org" / "avium" / "launcher" / "folder" / name
            if src.is_file():
                dst.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src, dst)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")

    sync_vendor_files(source)
    install_overlay(source)
    patch_cell_layout(source)
    patch_folder_icon(source)
    patch_folder_java(source)
    patch_workspace(source)
    patch_popup_data_source(source)
    patch_popup_controller_extra(source)
    patch_workspace_item_processor(source)
    patch_folder_animation_spring_builder_manager(source)
    patch_folder_spring_animator_set(source)
    patch_quickstep_transition_manager(source)
    patch_launcher_swipe_handler(source)
    mirror_to_aurora()
    print("[plasma-avium-large-folders] done")


if __name__ == "__main__":
    main()
