/*
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.auroraaosp.keymapper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

final class EdgeBulgeView extends View {
    private final boolean mLeft;
    private final float mIntensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    EdgeBulgeView(Context context, boolean left, float intensity) {
        super(context);
        mLeft = left;
        mIntensity = Math.max(0.15f, Math.min(1f, intensity));
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int w = getWidth();
        final int h = getHeight();
        if (w == 0 || h == 0) {
            return;
        }
        final float cx = mLeft ? 0f : w;
        final float cy = h / 2f;
        final float radius = Math.max(w, h / 2f) * 1.1f;
        int alpha = (int) (255 * 0.78f * mIntensity);
        int inner = Color.argb(alpha, 0, 0, 0);
        int outer = Color.argb(0, 0, 0, 0);
        mPaint.setShader(new RadialGradient(cx, cy, radius,
                new int[]{inner, inner, outer}, new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, mPaint);
    }
}
