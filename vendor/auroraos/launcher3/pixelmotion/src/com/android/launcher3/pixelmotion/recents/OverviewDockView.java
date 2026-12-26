/*
 * SPDX-FileCopyrightText: 2026 AuroraOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.pixelmotion.recents;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.android.launcher3.pixelmotion.PrismMotionConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Capsule dock view rendered in Overview, parameterized by Prism `system.motion.v1`
 * (`recentsDock.iconSizeDp`, `cornerRadiusDp`, `useGlass`, `edgeMode`, `dockFlightMs`,
 * `dockIconStaggerMs`, `shuffleEntranceOrder`).
 */
public final class OverviewDockView extends LinearLayout {
    private int mEdge = DockEdge.EDGE_BOTTOM;
    private int[] mStaggerOrder = new int[0];
    private final Random mRandom = new Random();

    public OverviewDockView(Context context) {
        super(context);
        setGravity(Gravity.CENTER);
        setClipToPadding(false);
        setClipChildren(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void bind(List<DockSelectionStore.Entry> entries, int edge,
            PrismMotionConfig.RecentsDock cfg) {
        mEdge = edge;
        setOrientation(DockEdge.isVerticalBar(edge) ? VERTICAL : HORIZONTAL);
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(12f * density);
        int padV = Math.round(10f * density);
        setPadding(padH, padV, padH, padV);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(cfg.cornerRadiusDp * density);
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int fill;
        if (cfg.useGlass) {
            fill = night ? Color.argb(156, 28, 30, 36) : Color.argb(176, 246, 248, 252);
            bg.setStroke(Math.max(1, Math.round(density)),
                    night ? Color.argb(56, 255, 255, 255) : Color.argb(72, 255, 255, 255));
        } else {
            fill = night ? Color.argb(232, 32, 33, 36) : Color.argb(238, 248, 249, 250);
        }
        bg.setColor(fill);
        setBackground(bg);
        setElevation(8f * density);

        removeAllViews();
        int iconPx = Math.round(cfg.iconSizeDp * density);
        int gapPx = Math.round(10f * density);
        for (int i = 0; i < entries.size(); i++) {
            DockSelectionStore.Entry entry = entries.get(i);
            ImageView iconView = new ImageView(getContext());
            iconView.setImageDrawable(entry.icon);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconView.setContentDescription(entry.label);
            iconView.setFocusable(true);
            iconView.setClickable(true);
            LayoutParams lp = new LayoutParams(iconPx, iconPx);
            if (i > 0) {
                if (DockEdge.isVerticalBar(edge)) {
                    lp.topMargin = gapPx;
                } else {
                    lp.leftMargin = gapPx;
                }
            }
            iconView.setLayoutParams(lp);
            iconView.setOnTouchListener((v, ev) -> {
                if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90).start();
                } else if (ev.getAction() == MotionEvent.ACTION_UP
                        || ev.getAction() == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                }
                return false;
            });
            iconView.setOnClickListener(v -> DockFreeformLauncher.launch(getContext(), entry.launchIntent));
            addView(iconView);
        }
        int count = getChildCount();
        mStaggerOrder = new int[count];
        List<Integer> slots = new ArrayList<>(count);
        for (int i = 0; i < count; i++) slots.add(i);
        if (cfg.shuffleEntranceOrder && count > 1) {
            Collections.shuffle(slots, mRandom);
        }
        for (int i = 0; i < count; i++) mStaggerOrder[i] = slots.get(i);
    }

    public int getEdge() {
        return mEdge;
    }

    public void applyRevealProgress(float rawProgress, PrismMotionConfig.RecentsDock cfg) {
        float clamped = Math.max(0f, Math.min(1f, rawProgress));
        float eased = cfg.entryCurve.getInterpolation(clamped);
        float density = getResources().getDisplayMetrics().density;
        float margin = 32f * density;
        float outX = DockEdge.slideOutX(mEdge, Math.max(getWidth(), 72f * density), margin);
        float outY = DockEdge.slideOutY(mEdge, Math.max(getHeight(), 72f * density), margin);
        setTranslationX(outX * (1f - eased));
        setTranslationY(outY * (1f - eased));
        setAlpha(Math.max(0f, Math.min(1f, clamped * 1.4f)));
        setVisibility(clamped > 0.01f ? View.VISIBLE : View.INVISIBLE);

        // Per-icon staggered flight overshoot (v2.6 default 15ms stagger across 450ms flight)
        int count = getChildCount();
        if (count > 0 && cfg.dockIconStaggerMs > 0 && cfg.dockFlightMs > 0) {
            float staggerFrac = Math.min(0.45f,
                    (float) cfg.dockIconStaggerMs / (float) cfg.dockFlightMs);
            float iconTravel = 18f * density;
            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                int slot = i < mStaggerOrder.length ? mStaggerOrder[i] : i;
                float start = Math.min(0.6f, slot * staggerFrac);
                float local = start >= 1f ? 1f
                        : Math.max(0f, Math.min(1f, (clamped - start) / Math.max(0.05f, 1f - start)));
                float localEased = cfg.entryCurve.getInterpolation(local);
                if (DockEdge.isVerticalBar(mEdge)) {
                    child.setTranslationX(iconTravel * (1f - localEased));
                    child.setTranslationY(0f);
                } else {
                    child.setTranslationX(0f);
                    child.setTranslationY(iconTravel * (1f - localEased));
                }
                child.setAlpha(Math.max(0f, Math.min(1f, local * 1.6f)));
            }
        }
    }
}
