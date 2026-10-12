/*
 * Copyright (C) 2026 The AviumUI Project / PlasmaAOSP
 *
 * AxionOS-style folder drag resize (Localhorst04 / Saikrishna1504):
 * bottom-right L-handle + custom outline, NOT the 4-handle widget_resize_frame.
 * Commits via Workspace.resizeFolder / CellLayout.resizeView.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */

package org.avium.launcher.folder;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

import static com.android.launcher3.AbstractFloatingView.TYPE_ACTION_POPUP;
import static com.android.launcher3.AbstractFloatingView.TYPE_WIDGET_RESIZE_FRAME;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import com.android.launcher3.AbstractFloatingView;
import com.android.launcher3.CellLayout;
import com.android.launcher3.Launcher;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.Workspace;
import com.android.launcher3.celllayout.CellLayoutLayoutParams;
import com.android.launcher3.dragndrop.DragController.DragListener;
import com.android.launcher3.dragndrop.DragLayer;
import com.android.launcher3.dragndrop.DragOptions;
import com.android.launcher3.folder.FolderIcon;
import com.android.launcher3.model.data.FolderInfo;
import com.android.launcher3.util.CellAndSpan;
import com.android.launcher3.util.Themes;
import com.android.launcher3.views.BaseDragLayer;
import com.android.launcher3.DropTarget.DragObject;

import java.util.List;

/**
 * PlasmaOS: Axion flexible folder resize drag UI (not widget 4-handle frame).
 */
public class AviumLargeFolderResizeFrame extends AbstractFloatingView
        implements View.OnKeyListener, DragListener {

    private static final float RESIZE_THRESHOLD = 0.66f;
    private static final float CORNER_MIDPOINT_INSET_FACTOR = 0.2929f;
    private static final int FOLDER_RESIZE_OUTLINE_DARK_COLOR = 0xFFFFFFFF;
    private static final int FOLDER_RESIZE_OUTLINE_BRIGHT_COLOR = 0xFF1B1B1B;
    private static final int FOLDER_RESIZE_HANDLE_DARK_COLOR = 0xFFFFFFFF;
    private static final int FOLDER_RESIZE_HANDLE_BRIGHT_COLOR = 0xFF1B1B1B;

    private final Launcher mLauncher;
    private final Rect mTempRect = new Rect();
    private final IntRange mTempRange1 = new IntRange();
    private final IntRange mDeltaXRange = new IntRange();
    private final IntRange mDeltaYRange = new IntRange();
    private final IntRange mBaselineXRange = new IntRange();
    private final IntRange mBaselineYRange = new IntRange();
    private final int[] mDirectionVector = new int[2];
    private final int[] mLastDirectionVector = new int[2];
    private final int mBackgroundPadding;
    private final int mTouchTargetWidth;

    private final Path mOutlinePath = new Path();
    private final Path mHandlePath = new Path();
    private final RectF mOutlineBounds = new RectF();
    private final Rect mHandleTouchRect = new Rect();
    private final Paint mOutlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mHandleLength;
    private final float mHandleTouchRadius;

    private FolderIcon mFolderIcon;
    private FolderInfo mFolderInfo;
    private CellLayout mCellLayout;
    private DragLayer mDragLayer;
    private Workspace<?> mWorkspace;

    private int mInitialCellX;
    private int mInitialCellY;
    private int mInitialSpanX;
    private int mInitialSpanY;
    private List<Point> mSupportedSizes;

    private boolean mRightBorderActive;
    private boolean mBottomBorderActive;
    private int mDeltaX;
    private int mDeltaY;
    private int mDeltaXAddOn;
    private int mDeltaYAddOn;
    private int mRunningHInc;
    private int mRunningVInc;
    private int mXDown;
    private int mYDown;

    public AviumLargeFolderResizeFrame(Context context) {
        super(context, null);
        mLauncher = Launcher.getLauncher(context);
        mBackgroundPadding = getResources().getDimensionPixelSize(
                R.dimen.resize_frame_background_padding);
        mTouchTargetWidth = 2 * mBackgroundPadding;
        float density = getResources().getDisplayMetrics().density;
        mHandleLength = 28f * density;
        mHandleTouchRadius = 24f * density;
        mOutlinePaint.setStyle(Paint.Style.STROKE);
        mOutlinePaint.setStrokeWidth(2f * density);
        mHandlePaint.setStyle(Paint.Style.STROKE);
        mHandlePaint.setStrokeWidth(3.5f * density);
        mHandlePaint.setStrokeCap(Paint.Cap.ROUND);
        mHandlePaint.setStrokeJoin(Paint.Join.ROUND);
        setWillNotDraw(false);
        setFocusableInTouchMode(true);
        setOnKeyListener(this);
        setLayoutParams(new BaseDragLayer.LayoutParams(MATCH_PARENT, MATCH_PARENT));
        mLauncher.getDragController().addDragListener(this);
    }

    /** Show Axion-style resize UI for any desktop folder (not only FLAG_LARGE_FOLDER). */
    public static void showForFolder(@Nullable View view, @Nullable CellLayout cellLayout) {
        if (!(view instanceof FolderIcon folderIcon)
                || cellLayout == null
                || folderIcon.getParent() == null
                || folderIcon.mInfo == null
                || folderIcon.mInfo.container != CONTAINER_DESKTOP) {
            return;
        }

        Launcher launcher = Launcher.getLauncher(folderIcon.getContext());
        DragLayer dragLayer = launcher.getDragLayer();
        AbstractFloatingView.closeAllOpenViewsExcept(
                launcher, true /* animate */, TYPE_ACTION_POPUP);

        AviumLargeFolderResizeFrame frame = new AviumLargeFolderResizeFrame(launcher);
        frame.setupForFolder(folderIcon, cellLayout, dragLayer);
        frame.setTag(folderIcon.getTag());
        frame.setAccessibilityDelegate(launcher.getAccessibilityDelegate());
        ((BaseDragLayer.LayoutParams) frame.getLayoutParams()).customPosition = true;
        dragLayer.addView(frame);
        frame.mIsOpen = true;
        frame.post(frame::snapToFolder);
    }

    private void setupForFolder(FolderIcon folderIcon, CellLayout cellLayout, DragLayer dragLayer) {
        mFolderIcon = folderIcon;
        mFolderInfo = folderIcon.mInfo;
        mCellLayout = cellLayout;
        mDragLayer = dragLayer;
        mWorkspace = mLauncher.getWorkspace();

        CellLayoutLayoutParams lp = (CellLayoutLayoutParams) folderIcon.getLayoutParams();
        mInitialCellX = lp.getCellX();
        mInitialCellY = lp.getCellY();
        mInitialSpanX = lp.cellHSpan;
        mInitialSpanY = lp.cellVSpan;
        List<Point> allowed = mWorkspace.getAllowedFolderSizes(folderIcon);
        mSupportedSizes = allowed;
        if (mSupportedSizes.stream().noneMatch(p -> p.x == mInitialSpanX && p.y == mInitialSpanY)) {
            mSupportedSizes = new java.util.ArrayList<>(allowed);
            mSupportedSizes.add(new Point(mInitialSpanX, mInitialSpanY));
        }

        boolean bright = Themes.getAttrBoolean(getContext(), R.attr.isWorkspaceDarkText);
        mOutlinePaint.setColor(
                bright ? FOLDER_RESIZE_OUTLINE_BRIGHT_COLOR : FOLDER_RESIZE_OUTLINE_DARK_COLOR);
        mHandlePaint.setColor(
                bright ? FOLDER_RESIZE_HANDLE_BRIGHT_COLOR : FOLDER_RESIZE_HANDLE_DARK_COLOR);
        setAlpha(1f);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (mFolderIcon == null) {
            return;
        }
        updateGeometry();
        float offset = mBackgroundPadding;
        canvas.save();
        canvas.translate(offset, offset);
        canvas.drawPath(mOutlinePath, mOutlinePaint);
        canvas.drawPath(mHandlePath, mHandlePaint);
        canvas.restore();
    }

    private void updateGeometry() {
        BaseDragLayer.LayoutParams lp = (BaseDragLayer.LayoutParams) getLayoutParams();
        float left = 0f;
        float top = 0f;
        float right = Math.max(0, lp.width - 2 * mBackgroundPadding);
        float bottom = Math.max(0, lp.height - 2 * mBackgroundPadding);
        mOutlineBounds.set(left, top, right, bottom);
        mOutlinePath.reset();
        float radius = Math.min(right, bottom) * 0.18f;
        mOutlinePath.addRoundRect(mOutlineBounds, radius, radius, Path.Direction.CW);

        float halfLength = mHandleLength / 2f;
        float centerInset = radius * CORNER_MIDPOINT_INSET_FACTOR;
        float centerX = mBackgroundPadding + right - centerInset;
        float centerY = mBackgroundPadding + bottom - centerInset;
        mHandleTouchRect.set(
                Math.round(centerX - mHandleTouchRadius),
                Math.round(centerY - mHandleTouchRadius),
                Math.round(centerX + mHandleTouchRadius),
                Math.round(centerY + mHandleTouchRadius));

        mHandlePath.reset();
        mHandlePath.moveTo(right, bottom - halfLength);
        mHandlePath.lineTo(right, bottom);
        mHandlePath.lineTo(right - halfLength, bottom);
    }

    private void snapToFolder() {
        mDragLayer.getDescendantRectRelativeToSelf(mFolderIcon, mTempRect);
        BaseDragLayer.LayoutParams lp = (BaseDragLayer.LayoutParams) getLayoutParams();
        lp.width = mTempRect.width() + 2 * mBackgroundPadding;
        lp.height = mTempRect.height() + 2 * mBackgroundPadding;
        lp.x = mTempRect.left - mBackgroundPadding;
        lp.y = mTempRect.top - mBackgroundPadding;
        requestLayout();
        invalidate();
    }

    @Override
    public boolean onControllerInterceptTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN && handleTouchDown(ev)) {
            return true;
        }
        close(/* animate= */ false);
        return false;
    }

    private boolean handleTouchDown(MotionEvent ev) {
        BaseDragLayer.LayoutParams lp = (BaseDragLayer.LayoutParams) getLayoutParams();
        int x = (int) ev.getX() - lp.x;
        int y = (int) ev.getY() - lp.y;
        if (x < 0 || y < 0 || x >= lp.width || y >= lp.height) {
            return false;
        }
        mXDown = x;
        mYDown = y;
        return beginResizeIfPointInRegion(x, y);
    }

    @Override
    public boolean onControllerTouchEvent(MotionEvent ev) {
        int action = ev.getAction();
        BaseDragLayer.LayoutParams lp = (BaseDragLayer.LayoutParams) getLayoutParams();
        int x = (int) ev.getX() - lp.x;
        int y = (int) ev.getY() - lp.y;
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                return handleTouchDown(ev);
            case MotionEvent.ACTION_MOVE:
                visualizeResizeForDelta(x - mXDown, y - mYDown);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                visualizeResizeForDelta(x - mXDown, y - mYDown);
                onTouchUp();
                mDeltaXAddOn = mRunningHInc * mCellLayout.getCellWidth();
                mDeltaYAddOn = mRunningVInc * mCellLayout.getCellHeight();
                mDeltaX = 0;
                mDeltaY = 0;
                post(this::snapToFolder);
                return true;
            default:
                return false;
        }
    }

    private boolean beginResizeIfPointInRegion(int x, int y) {
        updateGeometry();
        boolean handleActive = mHandleTouchRect.contains(x, y);
        boolean rightBorderActive = x > getWidth() - mTouchTargetWidth;
        boolean bottomBorderActive = y > getHeight() - mTouchTargetWidth;
        // Axion: only right / bottom (no left/top).
        mRightBorderActive = handleActive || rightBorderActive;
        mBottomBorderActive = handleActive || bottomBorderActive;
        if (!mRightBorderActive && !mBottomBorderActive) {
            return false;
        }

        BaseDragLayer.LayoutParams lp = (BaseDragLayer.LayoutParams) getLayoutParams();
        if (mRightBorderActive) {
            mDeltaXRange.set(-lp.width + 2 * mTouchTargetWidth, mDragLayer.getWidth() - lp.x);
        } else {
            mDeltaXRange.set(0, 0);
        }
        if (mBottomBorderActive) {
            mDeltaYRange.set(-lp.height + 2 * mTouchTargetWidth, mDragLayer.getHeight() - lp.y);
        } else {
            mDeltaYRange.set(0, 0);
        }
        mBaselineXRange.set(lp.x, lp.x + lp.width);
        mBaselineYRange.set(lp.y, lp.y + lp.height);
        mRunningHInc = 0;
        mRunningVInc = 0;
        return true;
    }

    private void visualizeResizeForDelta(int deltaX, int deltaY) {
        mDeltaX = mDeltaXRange.clamp(deltaX);
        mDeltaY = mDeltaYRange.clamp(deltaY);
        BaseDragLayer.LayoutParams lp = (BaseDragLayer.LayoutParams) getLayoutParams();
        mBaselineXRange.applyDelta(false, mRightBorderActive, mDeltaX, mTempRange1);
        lp.x = mTempRange1.start;
        lp.width = mTempRange1.size();
        mBaselineYRange.applyDelta(false, mBottomBorderActive, mDeltaY, mTempRange1);
        lp.y = mTempRange1.start;
        lp.height = mTempRange1.size();
        resizeFolderIfNeeded(false);
        requestLayout();
        invalidate();
    }

    private boolean resizeFolderIfNeeded(boolean onDismiss) {
        float xThreshold = mCellLayout.getCellWidth() * RESIZE_THRESHOLD;
        float yThreshold = mCellLayout.getCellHeight() * RESIZE_THRESHOLD;
        int hSpanInc = (int) Math.round((mDeltaX + mDeltaXAddOn) / (float) mCellLayout.getCellWidth()
                - Math.signum(mDeltaX) * (1f - RESIZE_THRESHOLD));
        int vSpanInc = (int) Math.round((mDeltaY + mDeltaYAddOn) / (float) mCellLayout.getCellHeight()
                - Math.signum(mDeltaY) * (1f - RESIZE_THRESHOLD));
        if (!mRightBorderActive) {
            hSpanInc = 0;
        }
        if (!mBottomBorderActive) {
            vSpanInc = 0;
        }
        if (!onDismiss && hSpanInc == 0 && vSpanInc == 0) {
            return false;
        }

        CellLayoutLayoutParams lp = (CellLayoutLayoutParams) mFolderIcon.getLayoutParams();
        int spanX = Math.max(1, mInitialSpanX + hSpanInc);
        int spanY = Math.max(1, mInitialSpanY + vSpanInc);
        int minX = mSupportedSizes.stream().mapToInt(p -> p.x).min().orElse(1);
        int minY = mSupportedSizes.stream().mapToInt(p -> p.y).min().orElse(1);
        int maxX = mSupportedSizes.stream().mapToInt(p -> p.x).max().orElse(1);
        int maxY = mSupportedSizes.stream().mapToInt(p -> p.y).max().orElse(1);
        spanX = Utilities.boundToRange(spanX, minX, maxX);
        spanY = Utilities.boundToRange(spanY, minY, maxY);

        // Snap to a supported size (Axion allowedSizes list).
        Point best = null;
        int bestDist = Integer.MAX_VALUE;
        for (Point p : mSupportedSizes) {
            int d = Math.abs(p.x - spanX) + Math.abs(p.y - spanY);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        if (best != null) {
            spanX = best.x;
            spanY = best.y;
        }

        // Axion FolderResizeTarget: cell origin stays fixed (no left/top resize).
        int cellX = mInitialCellX;
        int cellY = mInitialCellY;
        if (!mWorkspace.canResizeFolderTo(mFolderIcon, cellX, cellY, spanX, spanY)
                && !(spanX == mInitialSpanX && spanY == mInitialSpanY)) {
            return false;
        }

        mDirectionVector[0] = spanX >= mInitialSpanX ? 1 : -1;
        mDirectionVector[1] = spanY >= mInitialSpanY ? 1 : -1;
        System.arraycopy(mDirectionVector, 0, mLastDirectionVector, 0, 2);

        if (onDismiss) {
            boolean ok = mWorkspace.resizeFolder(
                    mFolderIcon, new CellAndSpan(cellX, cellY, spanX, spanY), mLastDirectionVector);
            if (ok) {
                boolean large = spanX > 1 || spanY > 1;
                mFolderInfo.setOption(AviumLargeFolderManager.FLAG_LARGE_FOLDER, large, null);
                AviumLargeFolderManager.syncIconState(mFolderIcon);
                mLauncher.getModelWriter().updateItemInDatabase(mFolderInfo);
            }
            return ok;
        }

        // Live preview: grow/shrink the floating frame toward cell size.
        lp.cellHSpan = spanX;
        lp.cellVSpan = spanY;
        mRunningHInc = spanX - mInitialSpanX;
        mRunningVInc = spanY - mInitialSpanY;
        return true;
    }

    private void onTouchUp() {
        resizeFolderIfNeeded(true);
        mRightBorderActive = false;
        mBottomBorderActive = false;
    }

    @Override
    protected void handleClose(boolean animate) {
        // Must clear mIsOpen before removeView — BaseDragLayer.onViewRemoved posts close() for
        // still-open floating views; a second handleClose then NPE'd on null parent (long-press).
        if (!mIsOpen) {
            return;
        }
        mIsOpen = false;
        mLauncher.getDragController().removeDragListener(this);
        if (mFolderIcon != null && mCellLayout != null && mWorkspace != null) {
            resizeFolderIfNeeded(true /* onDismiss */);
        }
        if (mDragLayer != null) {
            mDragLayer.removeView(this);
        } else {
            ViewGroup parent = (ViewGroup) getParent();
            if (parent != null) {
                parent.removeView(this);
            }
        }
    }

    @Override
    protected boolean isOfType(int type) {
        return (type & TYPE_WIDGET_RESIZE_FRAME) != 0;
    }

    @Override
    public boolean onKey(View v, int keyCode, KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_BACK) {
            close(true);
            return true;
        }
        return false;
    }

    @Override
    public void onDragStart(DragObject dragObject, DragOptions options) {
        close(true);
    }

    @Override
    public void onDragEnd() {}

    private static final class IntRange {
        int start;
        int end;

        void set(int s, int e) {
            start = s;
            end = e;
        }

        int clamp(int value) {
            return Utilities.boundToRange(value, Math.min(start, end), Math.max(start, end));
        }

        void applyDelta(boolean moveStart, boolean moveEnd, int delta, IntRange out) {
            out.start = moveStart ? start + delta : start;
            out.end = moveEnd ? end + delta : end;
        }

        int size() {
            return Math.max(0, end - start);
        }
    }
}
