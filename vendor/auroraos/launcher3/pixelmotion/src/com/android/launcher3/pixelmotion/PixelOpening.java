/*
 * SPDX-FileCopyrightText: 2026 AuroraOS
 * SPDX-License-Identifier: Apache-2.0
 *
 * Opening-curve helpers for QuickstepTransitionManager (checklist §1.1–1.2).
 */
package com.android.launcher3.pixelmotion;

import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.Interpolator;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Applies Pixel Motion Suite open timings to the stock MultiValueUpdateListener clock. */
public final class PixelOpening {
    /** Stock Android 17 open duration before the non-A10 1.27× stretch. */
    public static final int STOCK_OPEN_MS = 500;
    public static final float OPEN_DURATION_SCALE = 1.27f;
    public static final int DEFAULT_OPEN_TOTAL_MS = Math.round(STOCK_OPEN_MS * OPEN_DURATION_SCALE);

    private static final Map<ValueAnimator, Boolean> OPEN_ANIMATORS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private PixelOpening() {}

    public static OpeningTiming selectIfEligible(View icon, Rect windowTarget,
            RectF launcherIconBounds, int cellHeightPx) {
        if (!OpeningIconSource.matches(icon, windowTarget, launcherIconBounds)
                || cellHeightPx <= 0) {
            return null;
        }
        return OpeningTiming.select(launcherIconBounds.top, launcherIconBounds.centerY(),
                windowTarget.centerY(), cellHeightPx);
    }

    public static long durationMs(OpeningTiming timing) {
        return timing != null ? OpeningTiming.TOTAL_MS : DEFAULT_OPEN_TOTAL_MS;
    }

    /** Interpolators for one opening run; null timing uses stretched A11 defaults. */
    public static Curve applyFloatPropInterpolators(OpeningTiming timing) {
        return curveFor(timing);
    }

    public static Curve curveFor(OpeningTiming timing) {
        if (timing != null) {
            return new Curve(timing.x, timing.y, OpeningTiming.SCALE, OpeningTiming.CROP_AND_RADIUS,
                    OpeningTiming.CROP_AND_RADIUS, timing.fade);
        }
        int total = DEFAULT_OPEN_TOTAL_MS;
        float factor = OPEN_DURATION_SCALE;
        return new Curve(
                MotionCurve.a11Aggressive(Math.round(360 * factor), total),
                MotionCurve.a11Aggressive(Math.round(200 * factor), total),
                MotionCurve.a11Exaggerated(Math.round(450 * factor), total),
                MotionCurve.a11Exaggerated(Math.round(375 * factor), total),
                MotionCurve.a11Exaggerated(),
                null);
    }

    public static void rememberIconAnimator(ValueAnimator animator, boolean a10Matched) {
        if (animator != null) {
            OPEN_ANIMATORS.put(animator, a10Matched);
        }
    }

    public static long maybeAdvanceStart(AnimatorSet root, ValueAnimator iconAnimator) {
        if (iconAnimator != null) {
            rememberIconAnimator(iconAnimator, true);
        }
        return OpeningStart.advance(root, OPEN_ANIMATORS);
    }

    public static long maybeAdvanceStart(AnimatorSet root) {
        return maybeAdvanceStart(root, null);
    }

    public static final class Curve {
        public final Interpolator dx;
        public final Interpolator dy;
        public final Interpolator scale;
        public final Interpolator crop;
        public final Interpolator windowRadius;
        public final Interpolator iconFade;

        Curve(Interpolator dx, Interpolator dy, Interpolator scale, Interpolator crop,
                Interpolator windowRadius, Interpolator iconFade) {
            this.dx = dx;
            this.dy = dy;
            this.scale = scale;
            this.crop = crop;
            this.windowRadius = windowRadius;
            this.iconFade = iconFade;
        }
    }
}
