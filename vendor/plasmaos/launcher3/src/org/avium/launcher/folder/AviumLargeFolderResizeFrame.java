/*
 * Copyright (C) 2026 The AviumUI Project / PlasmaAOSP
 *
 * Faithful AxionOS FolderResizeTarget port (AppWidgetResizeFrame.kt):
 * bottom-right arc L-handle, outline on folder background+label, live
 * createAreaForResize, 150ms snap, commit on detach.
 *
 * Licensed under the Apache License, Version 2.0.
 */

package org.avium.launcher.folder;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

import static com.android.launcher3.AbstractFloatingView.TYPE_ACTION_POPUP;
import static com.android.launcher3.AbstractFloatingView.TYPE_WIDGET_RESIZE_FRAME;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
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
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherAnimUtils;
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

import java.util.ArrayList;
import java.util.List;

/**
 * PlasmaOS: Axion flexible folder resize drag UI (not widget 4-handle frame).
 */
public class AviumLargeFolderResizeFrame extends AbstractFloatingView
        implements View.OnKeyListener, DragListener {

    private static final float RESIZE_THRESHOLD = 0.66f;
    private static final float CORNER_MIDPOINT_INSET_FACTOR = 0.2929f;
    private static final int SNAP_DURATION_MS = 150;
    // Axion colors (translucent outline, solid handle)
    private static final int FOLDER_RESIZE_OUTLINE_DARK_COLOR = 0x33000000;
    private static final int FOLDER_RESIZE_OUTLINE_BRIGHT_COLOR = 0x99FFFFFF;
    private static final int FOLDER_RESIZE_HANDLE_DARK_COLOR = 0xFF808080;
    private static final int FOLDER_RESIZE_HANDLE_BRIGHT_COLOR = 0xFFFFFFFF;

    private final Launcher mLauncher;
    private final Rect mTempRect = new Rect();
    private final Rect mBgBounds = new Rect();
    private final IntRange mTempRange1 = new IntRange();
    private final IntRange mTempRange2 = new IntRange();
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
    private final RectF mCornerBounds = new RectF();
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

    private int mMinSpanX = 1;
    private int mMinSpanY = 1;
    private int mMaxSpanX = 1;
    private int mMaxSpanY = 1;

    private boolean mRightBorderActive;
    private boolean mBottomBorderActive;
    private boolean mDragging;
    private int mDeltaX;
    private int mDeltaY;
    private int mDeltaXAddOn;
    private int mDeltaYAddOn;
    private int mRunningHInc;
    private int mRunningVInc;
    private int mXDown;
    private int mYDown;
    private boolean mCommitPending = true;

    public AviumLargeFolderResizeFrame(Context context) {
        super(context, null);
        mLauncher = Launcher.getLauncher(context);
        mBackgroundPadding = getResources().getDimensionPixelSize(
                R.dimen.resize_frame_background_padding);
        mTouchTargetWidth = 2 * mBackgroundPadding;
        float density = getResources().getDisplayMetrics().density;
        // Axion dimens: handle_length 32dp, handle_touch_size 48dp, stroke 8dp / 2dp
        mHandleLength = 32f * density;
        mHandleTouchRadius = 24f * density;
        mOutlinePaint.setStyle(Paint.Style.STROKE);
        mOutlinePaint.setStrokeWidth(2f * density);
        mHandlePaint.setStyle(Paint.Style.STROKE);
        mHandlePaint.setStrokeWidth(8f * density);
        mHandlePaint.setStrokeCap(Paint.Cap.ROUND);
        mHandlePaint.setStrokeJoin(Paint.Join.ROUND);
        setWillNotDraw(false);
        setFocusableInTouchMode(true);
        setOnKeyListener(this);
        setLayoutParams(new BaseDragLayer.LayoutParams(MATCH_PARENT, MATCH_PARENT));
        mLauncher.getDragController().addDragListener(this);
    }

    /** Show Axion-style resize UI for any desktop folder. */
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
        frame.post(() -> frame.snapToFolder(false));
    }

    private void setupForFolder(FolderIcon folderIcon, CellLayout cellLayout, DragLayer dragLayer) {
        mFolderIcon = folderIcon;
        mFolderInfo = folderIcon.mInfo;
        mCellLayout = cellLayout;
        mDragLayer = dragLayer;
        mWorkspace = mLauncher.getWorkspace();

        resetFolderScale(folderIcon);

        CellLayoutLayoutParams lp = (CellLayoutLayoutParams) folderIcon.getLayoutParams();
        List<Point> allowed = new ArrayList<>(mWorkspace.getAllowedFolderSizes(folderIcon));
        if (allowed.stream().noneMatch(p -> p.x == lp.cellHSpan && p.y == lp.cellVSpan)) {
            allowed.add(new Point(lp.cellHSpan, lp.cellVSpan));
        }
        mMinSpanX = allowed.stream().mapToInt(p -> p.x).min().orElse(1);
        mMinSpanY = allowed.stream().mapToInt(p -> p.y).min().orElse(1);
        mMaxSpanX = allowed.stream().mapToInt(p -> p.x).max().orElse(1);
        mMaxSpanY = allowed.stream().mapToInt(p -> p.y).max().orElse(1);

        cellLayout.markCellsAsUnoccupiedForView(folderIcon);

        boolean bright = Themes.getAttrBoolean(getContext(), R.attr.isWorkspaceDarkText);
        mOutlinePaint.setColor(
                bright ? FOLDER_RESIZE_OUTLINE_BRIGHT_COLOR : FOLDER_RESIZE_OUTLINE_DARK_COLOR);
        mHandlePaint.setColor(
                bright ? FOLDER_RESIZE_HANDLE_BRIGHT_COLOR : FOLDER_RESIZE_HANDLE_DARK_COLOR);
        setAlpha(1f);
    }

    private static void resetFolderScale(FolderIcon folderIcon) {
        folderIcon.setScaleX(folderIcon.getReorderBounceScale());
        folderIcon.setScaleY(folderIcon.getReorderBounceScale());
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
        // Outline follows folder background (Avium large or stock preview), plus label.
        AviumLargeFolderManager.getFolderBackgroundBounds(mFolderIcon, mBgBounds);
        float cornerRadius = AviumLargeFolderManager.getFolderCornerRadius(mFolderIcon);

        BubbleTextLabelMetrics label = measureFolderLabel(mFolderIcon);
        float bottom = mBgBounds.bottom;
        if (label.show) {
            bottom = Math.min(mFolderIcon.getHeight(),
                    mBgBounds.bottom + label.gap + label.height + label.bottomPad);
        }

        mOutlineBounds.set(
                mBgBounds.left,
                mBgBounds.top,
                mBgBounds.right,
                bottom);

        mOutlinePath.reset();
        mOutlinePath.addRoundRect(mOutlineBounds, cornerRadius, cornerRadius, Path.Direction.CW);
        updateHandlePath(cornerRadius);
    }

    private void updateHandlePath(float cornerRadius) {
        float right = mOutlineBounds.right;
        float bottom = mOutlineBounds.bottom;
        float halfLength = mHandleLength / 2f;

        mHandlePath.reset();

        float centerInset = cornerRadius * CORNER_MIDPOINT_INSET_FACTOR;
        float centerX = mBackgroundPadding + right - centerInset;
        float centerY = mBackgroundPadding + bottom - centerInset;
        mHandleTouchRect.set(
                Math.round(centerX - mHandleTouchRadius),
                Math.round(centerY - mHandleTouchRadius),
                Math.round(centerX + mHandleTouchRadius),
                Math.round(centerY + mHandleTouchRadius));

        if (cornerRadius == 0f) {
            mHandlePath.moveTo(right, bottom - halfLength);
            mHandlePath.lineTo(right, bottom);
            mHandlePath.lineTo(right - halfLength, bottom);
            return;
        }

        float quarterArcLength = (float) (Math.PI * cornerRadius / 2f);
        mCornerBounds.set(
                right - 2f * cornerRadius,
                bottom - 2f * cornerRadius,
                right,
                bottom);

        if (mHandleLength <= quarterArcLength) {
            float halfSweep = (float) Math.toDegrees(halfLength / cornerRadius);
            mHandlePath.arcTo(mCornerBounds, 45f - halfSweep, 2f * halfSweep);
        } else {
            float straightLength = (mHandleLength - quarterArcLength) / 2f;
            mHandlePath.moveTo(right, bottom - cornerRadius - straightLength);
            mHandlePath.lineTo(right, bottom - cornerRadius);
            mHandlePath.arcTo(mCornerBounds, 0f, 90f);
            mHandlePath.lineTo(right - cornerRadius - straightLength, bottom);
        }
    }

    private void snapToFolder(boolean animate) {
        mDragLayer.getDescendantRectRelativeToSelf(mFolderIcon, mTempRect);
        int newWidth = mTempRect.width() + 2 * mBackgroundPadding;
        int newHeight = mTempRect.height() + 2 * mBackgroundPadding;
        int newX = mTempRect.left - mBackgroundPadding;
        int newY = mTempRect.top - mBackgroundPadding;

        BaseDragLayer.LayoutParams lp = (BaseDragLayer.LayoutParams) getLayoutParams();
        if (!animate) {
            lp.width = newWidth;
            lp.height = newHeight;
            lp.x = newX;
            lp.y = newY;
            requestLayout();
            invalidate();
            return;
        }

        ObjectAnimator oa = ObjectAnimator.ofPropertyValuesHolder(
                lp,
                PropertyValuesHolder.ofInt(LauncherAnimUtils.LAYOUT_WIDTH, lp.width, newWidth),
                PropertyValuesHolder.ofInt(LauncherAnimUtils.LAYOUT_HEIGHT, lp.height, newHeight),
                PropertyValuesHolder.ofInt(BaseDragLayer.LAYOUT_X, lp.x, newX),
                PropertyValuesHolder.ofInt(BaseDragLayer.LAYOUT_Y, lp.y, newY));
        oa.addUpdateListener(a -> {
            requestLayout();
            invalidate();
        });
        AnimatorSet set = new AnimatorSet();
        set.play(oa);
        set.setDuration(SNAP_DURATION_MS);
        set.start();
    }

    @Override
    public boolean onControllerInterceptTouchEvent(MotionEvent ev) {
        if (mDragging) {
            return true;
        }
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
                return true;
            default:
                return false;
        }
    }

    private boolean beginResizeIfPointInRegion(int x, int y) {
        updateGeometry();

        boolean handleActive = mHandleTouchRect.contains(x, y);
        boolean rightBorderActive =
                x > mOutlineBounds.right + mBackgroundPadding - mTouchTargetWidth
                        && y >= mOutlineBounds.top + mBackgroundPadding
                        && y <= mOutlineBounds.bottom + mBackgroundPadding;
        boolean bottomBorderActive =
                y > mOutlineBounds.bottom + mBackgroundPadding - mTouchTargetWidth
                        && x >= mOutlineBounds.left + mBackgroundPadding
                        && x <= mOutlineBounds.right + mBackgroundPadding;

        mRightBorderActive = handleActive || rightBorderActive;
        mBottomBorderActive = handleActive || bottomBorderActive;
        if (!mRightBorderActive && !mBottomBorderActive) {
            return false;
        }

        mDragging = true;
        BaseDragLayer.LayoutParams lp = (BaseDragLayer.LayoutParams) getLayoutParams();
        if (mRightBorderActive) {
            mDeltaXRange.set(2 * mTouchTargetWidth - lp.width, mDragLayer.getWidth() - lp.x);
        } else {
            mDeltaXRange.set(0, 0);
        }
        if (mBottomBorderActive) {
            mDeltaYRange.set(2 * mTouchTargetWidth - lp.height, mDragLayer.getHeight() - lp.y);
        } else {
            mDeltaYRange.set(0, 0);
        }
        mBaselineXRange.set(lp.x, lp.x + lp.width);
        mBaselineYRange.set(lp.y, lp.y + lp.height);
        mRunningHInc = 0;
        mRunningVInc = 0;
        mDeltaXAddOn = 0;
        mDeltaYAddOn = 0;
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

    private static int getSpanIncrement(float deltaFrac) {
        return Math.abs(deltaFrac) > RESIZE_THRESHOLD ? Math.round(deltaFrac) : 0;
    }

    private boolean resizeFolderIfNeeded(boolean onDismiss) {
        DeviceProfile dp = mLauncher.getDeviceProfile();
        Point border = dp.getWorkspaceProfile().getCellLayoutBorderSpacePx();
        float xThreshold = mCellLayout.getCellWidth() + border.x;
        float yThreshold = mCellLayout.getCellHeight() + border.y;

        int hSpanInc = mRightBorderActive
                ? getSpanIncrement((mDeltaX + mDeltaXAddOn) / xThreshold - mRunningHInc)
                : 0;
        int vSpanInc = mBottomBorderActive
                ? getSpanIncrement((mDeltaY + mDeltaYAddOn) / yThreshold - mRunningVInc)
                : 0;
        if (!onDismiss && hSpanInc == 0 && vSpanInc == 0) {
            return false;
        }

        CellLayoutLayoutParams lp = (CellLayoutLayoutParams) mFolderIcon.getLayoutParams();
        int oldSpanX = lp.cellHSpan;
        int oldSpanY = lp.cellVSpan;
        int startCellX = lp.useTmpCoords ? lp.getTmpCellX() : lp.getCellX();
        int startCellY = lp.useTmpCoords ? lp.getTmpCellY() : lp.getCellY();

        mTempRange1.set(startCellX, oldSpanX + startCellX);
        mTempRange1.applyDeltaAndBound(
                false, mRightBorderActive, hSpanInc,
                mMinSpanX, mMaxSpanX, mCellLayout.getCountX(), mTempRange2);
        int cellX = mTempRange2.start;
        int spanX = mTempRange2.size();

        mTempRange1.set(startCellY, oldSpanY + startCellY);
        mTempRange1.applyDeltaAndBound(
                false, mBottomBorderActive, vSpanInc,
                mMinSpanY, mMaxSpanY, mCellLayout.getCountY(), mTempRange2);
        int cellY = mTempRange2.start;
        int spanY = mTempRange2.size();

        // Axion FolderResizeTarget: origin stays fixed.
        cellX = lp.getCellX();
        cellY = lp.getCellY();

        int actualHDelta = spanX - oldSpanX;
        int actualVDelta = spanY - oldSpanY;
        if (!onDismiss && actualHDelta == 0 && actualVDelta == 0) {
            return false;
        }

        // Axion: always RIGHT+BOTTOM while dragging folders.
        mDirectionVector[0] = 1;
        mDirectionVector[1] = 1;
        if (onDismiss) {
            System.arraycopy(mLastDirectionVector, 0, mDirectionVector, 0, 2);
        } else {
            System.arraycopy(mDirectionVector, 0, mLastDirectionVector, 0, 2);
        }

        boolean can = (spanX == oldSpanX && spanY == oldSpanY)
                || mWorkspace.canResizeFolderTo(mFolderIcon, cellX, cellY, spanX, spanY);
        if (!can) {
            return false;
        }

        if (!mCellLayout.createAreaForResize(
                cellX, cellY, spanX, spanY, mFolderIcon, mDirectionVector, onDismiss)) {
            return false;
        }

        if (lp.cellHSpan != spanX || lp.cellVSpan != spanY) {
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        }

        lp.setTmpCellX(cellX);
        lp.setTmpCellY(cellY);
        lp.cellHSpan = spanX;
        lp.cellVSpan = spanY;
        mRunningHInc += actualHDelta;
        mRunningVInc += actualVDelta;

        onResizeApplied(spanX, spanY, onDismiss);
        mFolderIcon.requestLayout();
        return true;
    }

    private void onResizeApplied(int spanX, int spanY, boolean committed) {
        CellLayoutLayoutParams lp = (CellLayoutLayoutParams) mFolderIcon.getLayoutParams();
        lp.cellHSpan = spanX;
        lp.cellVSpan = spanY;
        if (mFolderInfo != null) {
            mFolderInfo.spanX = spanX;
            mFolderInfo.spanY = spanY;
        }
        mCellLayout.getShortcutsAndWidgets().setupLp(mFolderIcon);
        mFolderIcon.measure(
                View.MeasureSpec.makeMeasureSpec(lp.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(lp.height, View.MeasureSpec.EXACTLY));
        mFolderIcon.layout(
                mFolderIcon.getLeft(),
                mFolderIcon.getTop(),
                mFolderIcon.getLeft() + lp.width,
                mFolderIcon.getTop() + lp.height);

        boolean large = spanX > 1 || spanY > 1;
        if (mFolderInfo != null) {
            mFolderInfo.setOption(AviumLargeFolderManager.FLAG_LARGE_FOLDER, large, null);
        }
        AviumLargeFolderManager.syncIconState(mFolderIcon);
        mFolderIcon.getPreviewItemManager().recomputePreviewDrawingParams();
        mFolderIcon.invalidate();

        if (committed && mFolderInfo != null) {
            mFolderInfo.minSpanX = spanX;
            mFolderInfo.minSpanY = spanY;
            mWorkspace.resizeFolder(
                    mFolderIcon,
                    new CellAndSpan(lp.getCellX(), lp.getCellY(), spanX, spanY),
                    new int[]{0, 0});
            mCommitPending = false;
        }
    }

    private void onTouchUp() {
        mDragging = false;
        DeviceProfile dp = mLauncher.getDeviceProfile();
        Point border = dp.getWorkspaceProfile().getCellLayoutBorderSpacePx();
        int xThreshold = mCellLayout.getCellWidth() + border.x;
        int yThreshold = mCellLayout.getCellHeight() + border.y;
        mDeltaXAddOn = mRunningHInc * xThreshold;
        mDeltaYAddOn = mRunningVInc * yThreshold;
        mDeltaX = 0;
        mDeltaY = 0;
        mRightBorderActive = false;
        mBottomBorderActive = false;
        // Axion: commit happens on detach; only snap here.
        post(() -> snapToFolder(true));
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mLauncher.getDragController().removeDragListener(this);
        if (mCommitPending && mFolderIcon != null && mCellLayout != null && mWorkspace != null) {
            resizeFolderIfNeeded(true);
        }
    }

    @Override
    protected void handleClose(boolean animate) {
        if (!mIsOpen) {
            return;
        }
        mIsOpen = false;
        mLauncher.getDragController().removeDragListener(this);
        // Commit via onDetachedFromWindow (Axion), not twice here.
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
        if (event.getAction() == KeyEvent.ACTION_UP
                && (keyCode == KeyEvent.KEYCODE_BACK
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_DPAD_UP
                || keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) {
            close(false);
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

    private static BubbleTextLabelMetrics measureFolderLabel(FolderIcon folderIcon) {
        BubbleTextLabelMetrics m = new BubbleTextLabelMetrics();
        var name = folderIcon.getFolderName();
        if (name == null || !name.shouldShowLabel() || name.getVisibility() != View.VISIBLE) {
            return m;
        }
        m.show = true;
        android.graphics.Paint.FontMetrics fm = name.getPaint().getFontMetrics();
        int textHeight = (int) Math.ceil(fm.bottom - fm.top);
        int measured = name.getMeasuredHeight();
        m.height = Math.max(textHeight, measured);
        float density = folderIcon.getResources().getDisplayMetrics().density;
        // Axion: gap ~6dp * (icon/60), bottomPad 4dp * density factor
        DeviceProfile dp = Launcher.getLauncher(folderIcon.getContext()).getDeviceProfile();
        float iconDensity = dp.getWorkspaceProfile().getIconSizePx() / 60f;
        m.gap = Math.round(6f * iconDensity);
        m.bottomPad = Math.round(4f * iconDensity);
        return m;
    }

    private static final class BubbleTextLabelMetrics {
        boolean show;
        int height;
        int gap;
        int bottomPad;
    }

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

        void applyDeltaAndBound(
                boolean moveStart,
                boolean moveEnd,
                int delta,
                int minSize,
                int maxSize,
                int maxEnd,
                IntRange out) {
            applyDelta(moveStart, moveEnd, delta, out);
            if (out.size() < minSize) {
                if (moveStart) {
                    out.start = out.end - minSize;
                } else {
                    out.end = out.start + minSize;
                }
            }
            if (out.size() > maxSize) {
                if (moveStart) {
                    out.start = out.end - maxSize;
                } else {
                    out.end = out.start + maxSize;
                }
            }
            if (out.start < 0) {
                out.end -= out.start;
                out.start = 0;
            }
            if (out.end > maxEnd) {
                out.start -= (out.end - maxEnd);
                out.end = maxEnd;
            }
            if (out.start < 0) {
                out.start = 0;
            }
            if (out.size() < minSize) {
                out.end = Math.min(maxEnd, out.start + minSize);
            }
        }

        int size() {
            return Math.max(0, end - start);
        }
    }
}
