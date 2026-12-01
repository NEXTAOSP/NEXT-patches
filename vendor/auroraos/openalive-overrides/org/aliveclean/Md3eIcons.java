package org.aliveclean;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Crisp Material Symbols-style vector drawables rendered on Canvas,
 * requiring zero external icon dependencies or vendor DEX reflection.
 */
final class Md3eIcons {
    static final int ARROW_BACK = 1;
    static final int CHEVRON_RIGHT = 2;
    static final int SPARKLES = 3;
    static final int FRAME = 4;
    static final int LAYERS = 5;
    static final int PLANET = 6;
    static final int LIGHT_RING = 7;
    static final int TUNE = 8;
    static final int PALETTE = 9;
    static final int FONT = 10;
    static final int REFRESH = 11;
    static final int CHECK = 12;
    static final int PLAY = 13;

    static Drawable icon(int kind, int color, int sizePx) {
        return new IconDrawable(kind, color, sizePx);
    }

    private static final class IconDrawable extends Drawable {
        private final int kind;
        private final int size;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconDrawable(int kind, int color, int size) {
            this.kind = kind;
            this.size = size;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(color);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(color);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height());
            if (s <= 0) return;
            float u = s / 24f;
            float ox = b.left + (b.width() - s) / 2f;
            float oy = b.top + (b.height() - s) / 2f;
            c.save();
            c.translate(ox, oy);
            stroke.setStrokeWidth(Math.max(1.5f, 2f * u));

            switch (kind) {
                case ARROW_BACK: {
                    Path p = new Path();
                    p.moveTo(19 * u, 12 * u);
                    p.lineTo(5 * u, 12 * u);
                    p.moveTo(11.5f * u, 5.5f * u);
                    p.lineTo(5 * u, 12 * u);
                    p.lineTo(11.5f * u, 18.5f * u);
                    c.drawPath(p, stroke);
                    break;
                }
                case CHEVRON_RIGHT: {
                    Path p = new Path();
                    p.moveTo(9.5f * u, 6.5f * u);
                    p.lineTo(15 * u, 12 * u);
                    p.lineTo(9.5f * u, 17.5f * u);
                    c.drawPath(p, stroke);
                    break;
                }
                case SPARKLES: {
                    Path p = new Path();
                    p.moveTo(12 * u, 3 * u);
                    p.quadTo(12.5f * u, 11.5f * u, 21 * u, 12 * u);
                    p.quadTo(12.5f * u, 12.5f * u, 12 * u, 21 * u);
                    p.quadTo(11.5f * u, 12.5f * u, 3 * u, 12 * u);
                    p.quadTo(11.5f * u, 11.5f * u, 12 * u, 3 * u);
                    p.close();
                    c.drawPath(p, fill);
                    c.drawCircle(18.5f * u, 5.5f * u, 1.4f * u, fill);
                    break;
                }
                case FRAME: {
                    RectF r = new RectF(4 * u, 4 * u, 20 * u, 20 * u);
                    c.drawRoundRect(r, 4 * u, 4 * u, stroke);
                    c.drawCircle(9.2f * u, 9.5f * u, 1.5f * u, fill);
                    Path m = new Path();
                    m.moveTo(5.5f * u, 17.5f * u);
                    m.lineTo(10.5f * u, 12.5f * u);
                    m.lineTo(14 * u, 15.8f * u);
                    m.lineTo(16.5f * u, 13.5f * u);
                    m.lineTo(19 * u, 17.5f * u);
                    c.drawPath(m, stroke);
                    break;
                }
                case LAYERS: {
                    Path p = new Path();
                    p.moveTo(12 * u, 4 * u);
                    p.lineTo(20 * u, 8.5f * u);
                    p.lineTo(12 * u, 13 * u);
                    p.lineTo(4 * u, 8.5f * u);
                    p.close();
                    c.drawPath(p, stroke);
                    Path p2 = new Path();
                    p2.moveTo(4.5f * u, 12.8f * u);
                    p2.lineTo(12 * u, 17 * u);
                    p2.lineTo(19.5f * u, 12.8f * u);
                    p2.moveTo(4.5f * u, 16.3f * u);
                    p2.lineTo(12 * u, 20.5f * u);
                    p2.lineTo(19.5f * u, 16.3f * u);
                    c.drawPath(p2, stroke);
                    break;
                }
                case PLANET: {
                    c.drawCircle(12 * u, 12 * u, 5.2f * u, stroke);
                    c.save();
                    c.rotate(-24f, 12 * u, 12 * u);
                    RectF ring = new RectF(2.5f * u, 9.2f * u, 21.5f * u, 14.8f * u);
                    c.drawOval(ring, stroke);
                    c.restore();
                    break;
                }
                case LIGHT_RING: {
                    c.drawCircle(12 * u, 12 * u, 5.5f * u, stroke);
                    c.drawCircle(12 * u, 12 * u, 2f * u, fill);
                    for (int i = 0; i < 4; i++) {
                        c.save();
                        c.rotate(i * 90f, 12 * u, 12 * u);
                        c.drawLine(12 * u, 2.8f * u, 12 * u, 4.4f * u, stroke);
                        c.restore();
                    }
                    break;
                }
                case TUNE: {
                    c.drawLine(4 * u, 7.5f * u, 20 * u, 7.5f * u, stroke);
                    c.drawCircle(9 * u, 7.5f * u, 2.1f * u, fill);
                    c.drawLine(4 * u, 16.5f * u, 20 * u, 16.5f * u, stroke);
                    c.drawCircle(15 * u, 16.5f * u, 2.1f * u, fill);
                    break;
                }
                case PALETTE: {
                    c.drawCircle(12 * u, 12 * u, 7.8f * u, stroke);
                    c.drawCircle(9 * u, 10 * u, 1.3f * u, fill);
                    c.drawCircle(13 * u, 8.5f * u, 1.3f * u, fill);
                    c.drawCircle(15.5f * u, 12 * u, 1.3f * u, fill);
                    break;
                }
                case FONT: {
                    Path p = new Path();
                    p.moveTo(6 * u, 18.5f * u);
                    p.lineTo(12 * u, 5 * u);
                    p.lineTo(18 * u, 18.5f * u);
                    p.moveTo(8.3f * u, 14 * u);
                    p.lineTo(15.7f * u, 14 * u);
                    c.drawPath(p, stroke);
                    break;
                }
                case REFRESH: {
                    RectF arc = new RectF(5 * u, 5 * u, 19 * u, 19 * u);
                    c.drawArc(arc, -40f, 290f, false, stroke);
                    Path arrow = new Path();
                    arrow.moveTo(16.5f * u, 4.8f * u);
                    arrow.lineTo(19.2f * u, 7.5f * u);
                    arrow.lineTo(15.5f * u, 8.8f * u);
                    c.drawPath(arrow, stroke);
                    break;
                }
                case CHECK: {
                    Path p = new Path();
                    p.moveTo(5.5f * u, 12.5f * u);
                    p.lineTo(10 * u, 17 * u);
                    p.lineTo(18.5f * u, 7.5f * u);
                    c.drawPath(p, stroke);
                    break;
                }
                case PLAY: {
                    Path p = new Path();
                    p.moveTo(8 * u, 6 * u);
                    p.lineTo(18.5f * u, 12 * u);
                    p.lineTo(8 * u, 18 * u);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                }
                default:
                    break;
            }
            c.restore();
        }

        @Override public void setAlpha(int alpha) {
            stroke.setAlpha(alpha);
            fill.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter colorFilter) {
            stroke.setColorFilter(colorFilter);
            fill.setColorFilter(colorFilter);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
