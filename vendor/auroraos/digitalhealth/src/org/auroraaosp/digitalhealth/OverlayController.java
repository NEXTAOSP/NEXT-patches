// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.digitalhealth;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.PixelFormat;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

final class OverlayController {
    interface PromptListener {
        void onConfirm(String purpose);
        void onCancel();
    }

    interface ChipListener {
        void onClose();
        void onEdit();
    }

    private final Context mContext;
    private final WindowManager mWindowManager;
    private final LayoutInflater mInflater;
    private final int mTouchSlop;

    private View mPromptView;
    private View mChipView;
    private WindowManager.LayoutParams mChipParams;
    private boolean mDragging;
    private float mLastRawX;
    private float mLastRawY;

    OverlayController(Context context) {
        mContext = new ContextThemeWrapper(context, R.style.Theme_AuroraDigitalHealth);
        mWindowManager = context.getSystemService(WindowManager.class);
        mInflater = LayoutInflater.from(mContext);
        mTouchSlop = ViewConfiguration.get(mContext).getScaledTouchSlop();
    }

    boolean isPromptShowing() {
        return mPromptView != null;
    }

    void showPrompt(String appLabel, String preset, PromptListener listener) {
        hidePrompt();
        hideChip();
        mPromptView = mInflater.inflate(R.layout.overlay_prompt, null);
        TextView subtitle = mPromptView.findViewById(R.id.prompt_subtitle);
        EditText purpose = mPromptView.findViewById(R.id.purpose);
        Button confirm = mPromptView.findViewById(R.id.confirm);
        Button cancel = mPromptView.findViewById(R.id.cancel);
        subtitle.setText(mContext.getString(R.string.prompt_subtitle, appLabel));
        if (!TextUtils.isEmpty(preset)) {
            purpose.setText(preset);
            purpose.setSelection(preset.length());
        }
        confirm.setEnabled(!TextUtils.isEmpty(textOf(purpose)));
        purpose.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                confirm.setEnabled(!TextUtils.isEmpty(s.toString().trim()));
            }
        });
        confirm.setOnClickListener(v -> listener.onConfirm(textOf(purpose)));
        cancel.setOnClickListener(v -> listener.onCancel());
        mWindowManager.addView(mPromptView, promptParams());
        purpose.requestFocus();
        InputMethodManager imm = mContext.getSystemService(InputMethodManager.class);
        if (imm != null) {
            imm.showSoftInput(purpose, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    void hidePrompt() {
        if (mPromptView != null) {
            InputMethodManager imm = mContext.getSystemService(InputMethodManager.class);
            if (imm != null) {
                imm.hideSoftInputFromWindow(mPromptView.getWindowToken(), 0);
            }
            if (mPromptView.isAttachedToWindow()) {
                mWindowManager.removeView(mPromptView);
            }
            mPromptView = null;
        }
    }

    void showChip(String purpose, ChipListener listener) {
        hidePrompt();
        if (mChipView == null) {
            mChipView = mInflater.inflate(R.layout.overlay_chip, null);
            mChipParams = chipParams();
            mChipView.setOnTouchListener((view, event) -> onChipTouch(event, listener));
            ImageButton close = mChipView.findViewById(R.id.close);
            close.setOnClickListener(v -> listener.onClose());
            mWindowManager.addView(mChipView, mChipParams);
        }
        TextView label = mChipView.findViewById(R.id.purpose);
        label.setText(purpose);
        if (mChipView.isAttachedToWindow()) {
            mWindowManager.updateViewLayout(mChipView, mChipParams);
        }
        mChipView.setVisibility(View.VISIBLE);
    }

    void hideChip() {
        if (mChipView != null) {
            if (mChipView.isAttachedToWindow()) {
                mWindowManager.removeView(mChipView);
            }
            mChipView = null;
            mChipParams = null;
            mDragging = false;
        }
    }

    void release() {
        hidePrompt();
        hideChip();
    }

    private boolean onChipTouch(MotionEvent event, ChipListener listener) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDragging = false;
                mLastRawX = event.getRawX();
                mLastRawY = event.getRawY();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - mLastRawX;
                float dy = event.getRawY() - mLastRawY;
                if (!mDragging && Math.hypot(dx, dy) > mTouchSlop) {
                    mDragging = true;
                }
                if (mDragging) {
                    mChipParams.x += Math.round(dx);
                    mChipParams.y += Math.round(dy);
                    clampChip();
                    mWindowManager.updateViewLayout(mChipView, mChipParams);
                    mLastRawX = event.getRawX();
                    mLastRawY = event.getRawY();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mDragging) {
                    WatchlistStore.setChipPosition(mContext, mChipParams.x, mChipParams.y);
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    listener.onEdit();
                }
                mDragging = false;
                return true;
            default:
                return false;
        }
    }

    private void clampChip() {
        DisplayMetrics metrics = Resources.getSystem().getDisplayMetrics();
        int width = mChipView.getWidth() > 0 ? mChipView.getWidth() : dp(160);
        int height = mChipView.getHeight() > 0 ? mChipView.getHeight() : dp(48);
        mChipParams.x = clamp(mChipParams.x, 0, Math.max(0, metrics.widthPixels - width));
        mChipParams.y = clamp(mChipParams.y, 0, Math.max(0, metrics.heightPixels - height));
    }

    private WindowManager.LayoutParams promptParams() {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
        params.setTitle("AuroraDigitalHealthPrompt");
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        return params;
    }

    private WindowManager.LayoutParams chipParams() {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = WatchlistStore.chipX(mContext, dp(20));
        params.y = WatchlistStore.chipY(mContext, dp(160));
        params.setTitle("AuroraDigitalHealthChip");
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return params;
    }

    private static String textOf(EditText view) {
        Editable text = view.getText();
        return text == null ? "" : text.toString().trim();
    }

    private int dp(int value) {
        return Math.round(value * Resources.getSystem().getDisplayMetrics().density);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
