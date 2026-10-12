/*
 * AuroraOS: realtime blur backing for the floating dialer bottom bar.
 *
 * 经典快照式实时模糊（RealtimeBlurView 思路的自有精简实现）：
 * 每次 root 重绘（滚动/动画帧）在 preDraw 里把 root 内容降采样绘制到小位图，
 * onDraw 用 BlurMaskFilter 模糊后放大画回，配合 Compose 层的半透明 scrim
 * 形成"毛玻璃"。模糊半径/参数走 aurora_dialer_glass SharedPreferences，
 * 由设置页四滑杆实时调节（blur=0 时完全透明直出，此时 Compose 层给实底+阴影）。
 */
package com.android.dialer.main.impl.bottomnav;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.view.View;
import android.view.ViewTreeObserver;

public class AuroraBlurView extends View
        implements ViewTreeObserver.OnPreDrawListener, SharedPreferences.OnSharedPreferenceChangeListener {

    private static final float DOWNSAMPLE = 8f; // 降采样倍率：小位图模糊再放大

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final SharedPreferences prefs;
    private int blurDp = 28;
    private boolean dirty = true;

    public AuroraBlurView(Context context) {
        super(context);
        setWillNotDraw(false);
        paint.setAlpha(255);
        prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        blurDp = prefs.getInt(BottomNavBar.KEY_BLUR, 28);
        prefs.registerOnSharedPreferenceChangeListener(this);
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (BottomNavBar.KEY_BLUR.equals(key)) {
            blurDp = p.getInt(BottomNavBar.KEY_BLUR, 28);
            dirty = true;
            invalidate();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onPreDraw() {
        // root 每次重绘都重新采样（滚动时即实时）；静止时无重绘则零成本
        dirty = true;
        invalidate();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (blurDp <= 0 || getWidth() == 0 || getHeight() == 0 || !isAttachedToWindow()) {
            return;
        }
        View root = getRootView();
        if (root == null || root.getWidth() == 0) return;

        int bw = Math.max(1, (int) (getWidth() / DOWNSAMPLE));
        int bh = Math.max(1, (int) (getHeight() / DOWNSAMPLE));

        // 快照期间隐藏自己，避免把玻璃画进玻璃
        int selfVisibility = getVisibility();
        Bitmap bitmap = null;
        try {
            Bitmap snap = Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565);
            Canvas snapCanvas = new Canvas(snap);
            float scale = DOWNSAMPLE;
            int[] pos = new int[2];
            getLocationOnScreen(pos);
            int[] rootPos = new int[2];
            root.getLocationOnScreen(rootPos);
            snapCanvas.translate(-(pos[0] - rootPos[0]) / scale, -(pos[1] - rootPos[1]) / scale);
            snapCanvas.scale(1f / scale, 1f / scale);
            setVisibility(INVISIBLE);
            root.draw(snapCanvas);
            bitmap = snap;
        } catch (OutOfMemoryError e) {
            return;
        } finally {
            setVisibility(selfVisibility);
        }

        float radius = blurDp * getResources().getDisplayMetrics().density / DOWNSAMPLE;
        paint.setMaskFilter(new android.graphics.BlurMaskFilter(radius,
                android.graphics.BlurMaskFilter.Blur.NORMAL));
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        canvas.drawBitmap(bitmap, null,
                new android.graphics.RectF(0, 0, getWidth(), getHeight()), paint);
        bitmap.recycle();
    }
}
