/*
 * SPDX-FileCopyrightText: 2026 AuroraOS
 * SPDX-License-Identifier: Apache-2.0
 *
 * Host regression vectors ported from PixelMotionSuite OpeningContentTest timing checks.
 */
package com.android.launcher3.pixelmotion;

/** Plain-JVM assertions for A10 opening timing selection and curves. */
public final class OpeningTimingHostTest {
    private static void check(boolean actual) {
        if (!actual) throw new AssertionError();
    }

    static double cubic(double t, double start, double first, double second, double end) {
        double u = 1 - t;
        return u * u * u * start + 3 * u * u * t * first + 3 * u * t * t * second + t * t * t * end;
    }

    static void near(float actual, double expected) {
        if (Math.abs(actual - expected) > .0001) {
            throw new AssertionError(actual + " vs " + expected);
        }
    }

    public static void main(String[] args) {
        OpeningTiming lower = OpeningTiming.LOWER_OR_NEAR_CENTER;
        OpeningTiming upper = OpeningTiming.UPPER;
        check(OpeningTiming.select(1500, 1548, 1200, 180) == lower);
        check(OpeningTiming.select(400, 448, 1200, 180) == upper);
        check(OpeningTiming.select(1000, 1048, 1200, 180) == lower);
        check(OpeningTiming.select(972, 1020, 1200, 180) == upper);
        check(OpeningTiming.select(973, 1021, 1200, 180) == lower);
        for (int i = 0; i <= 1000; i++) {
            double t = i / 1000.0;
            for (boolean first : new boolean[] {true, false}) {
                double x = first ? cubic(t, 0, .05, .133333, .166666)
                        : cubic(t, .166666, .225, .5, 1);
                double y = first ? cubic(t, 0, 0, .08, .4) : cubic(t, .4, .94, 1, 1);
                near(OpeningTiming.SCALE.getInterpolation((float) x), y);
                near(OpeningTiming.CROP_AND_RADIUS.getInterpolation((float) (x * 375 / 450)), y);
            }
            double x = cubic(t, 0, .2, 0, 1);
            double y = cubic(t, 0, 0, 1, 1);
            near(lower.x.getInterpolation((float) (x * 250 / 450)), y);
            near(lower.y.getInterpolation((float) x), y);
            near(upper.x.getInterpolation((float) (x * 360 / 450)), y);
            near(upper.y.getInterpolation((float) (x * 200 / 450)), y);
        }
        for (int ms = 0; ms <= 450; ms++) {
            near(lower.fade.getInterpolation(ms / 450f),
                    Math.max(0, Math.min(1, (ms - 25) / 50.0)));
            near(upper.fade.getInterpolation(ms / 450f),
                    Math.max(0, Math.min(1, (ms - 25) / 40.0)));
        }
        near(OpeningTiming.CROP_AND_RADIUS.getInterpolation(1f), 1);
        near(upper.y.getInterpolation(1f), 1);
        near(lower.x.getInterpolation(1f), 1);
        // page overshoot monotonicity smoke
        int slow = MotionCurve.pageOvershoot(1080, 200, 200f);
        int fast = MotionCurve.pageOvershoot(1080, 200, 4000f);
        check(fast >= slow);
        System.out.println("PASS: Launcher 701 timing curves and page overshoot smoke");
    }
}
