/*
 * SPDX-FileCopyrightText: 2026 AuroraOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.pixelmotion.recents;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import com.android.launcher3.Launcher;
import com.android.launcher3.pixelmotion.PixelMotionPrefs;
import com.android.launcher3.pixelmotion.PrismMotionConfig;
import com.android.launcher3.views.BaseDragLayer;

import java.util.List;
import java.util.WeakHashMap;

/**
 * Manages the Overview Dock lifecycle attached to Launcher's DragLayer.
 * Driven from `LauncherRecentsView` state transitions; removes itself cleanly when disabled.
 */
public final class RecentsDockHost {
    private static final WeakHashMap<Launcher, RecentsDockHost> HOSTS = new WeakHashMap<>();

    private final Launcher mLauncher;
    @Nullable private OverviewDockView mDockView;
    @Nullable private ValueAnimator mAnimator;
    private float mProgress = 0f;
    private boolean mVisible = false;

    private RecentsDockHost(Launcher launcher) {
        mLauncher = launcher;
    }

    public static RecentsDockHost forLauncher(Launcher launcher) {
        RecentsDockHost host = HOSTS.get(launcher);
        if (host == null) {
            host = new RecentsDockHost(launcher);
            HOSTS.put(launcher, host);
        }
        return host;
    }

    public void onOverviewStateChanged(boolean showOverview, int recentsRotation) {
        Context context = mLauncher;
        if (!showOverview || !PixelMotionPrefs.recentsDockEnabled(context)) {
            hideAndDetach();
            return;
        }
        PrismMotionConfig.RecentsDock cfg = PrismMotionConfig.current().recentsDock;
        BaseDragLayer<?> host = mLauncher.getDragLayer();
        if (host == null) return;

        int edge = DockEdge.resolve(cfg.edgeMode, recentsRotation, host.getWidth(), host.getHeight());
        List<DockSelectionStore.Entry> entries = DockSelectionStore.loadEntries(context, cfg.maxIcons);
        if (entries.isEmpty()) {
            hideAndDetach();
            return;
        }

        if (mDockView == null) {
            mDockView = new OverviewDockView(context);
        }
        mDockView.bind(entries, edge, cfg);

        float density = context.getResources().getDisplayMetrics().density;
        int marginPx = Math.round(18f * density);
        Rect insets = host.getInsets();
        BaseDragLayer.LayoutParams lp = new BaseDragLayer.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = DockEdge.layoutGravity(edge);
        lp.customPosition = false;
        lp.ignoreInsets = true;
        if (edge == DockEdge.EDGE_RIGHT) {
            lp.rightMargin = marginPx + (insets != null ? insets.right : 0);
        } else {
            lp.bottomMargin = marginPx + Math.round(24f * density) + (insets != null ? insets.bottom : 0);
        }

        if (mDockView.getParent() != host) {
            if (mDockView.getParent() instanceof ViewGroup) {
                ((ViewGroup) mDockView.getParent()).removeView(mDockView);
            }
            host.addView(mDockView, lp);
        } else {
            mDockView.setLayoutParams(lp);
        }

        mVisible = true;
        animateTo(1f, cfg);
    }

    public void hideAndDetach() {
        mVisible = false;
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
        mProgress = 0f;
        if (mDockView != null) {
            mDockView.setVisibility(View.GONE);
            if (mDockView.getParent() instanceof ViewGroup) {
                ((ViewGroup) mDockView.getParent()).removeView(mDockView);
            }
        }
    }

    private void animateTo(float target, PrismMotionConfig.RecentsDock cfg) {
        if (mDockView == null) return;
        if (mAnimator != null) mAnimator.cancel();
        mAnimator = ValueAnimator.ofFloat(mProgress, target);
        mAnimator.setDuration(Math.max(150L, cfg.dockFlightMs));
        mAnimator.addUpdateListener(anim -> {
            mProgress = (float) anim.getAnimatedValue();
            if (mDockView != null && mVisible) {
                mDockView.applyRevealProgress(mProgress, cfg);
            }
        });
        mAnimator.start();
    }

    /**
     * Two-phase card entry curve: extend over {@code cardExtendRatio} (default 270/450 = 0.6),
     * then settle over the remaining 180/450.
     */
    public static float evaluateCardEntryProgress(float rawProgress, PrismMotionConfig.RecentsDock cfg) {
        float t = Math.max(0f, Math.min(1f, rawProgress));
        float split = cfg.cardExtendRatio;
        if (t <= split) {
            float u = t / Math.max(0.05f, split);
            float easeOut = 1f - (1f - u) * (1f - u);
            return easeOut * 1.035f;
        }
        float u = (t - split) / Math.max(0.05f, 1f - split);
        float settle = 1f - (1f - u) * (1f - u);
        return 1.035f - 0.035f * settle;
    }
}
