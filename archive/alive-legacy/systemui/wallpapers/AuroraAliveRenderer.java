/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.wallpapers;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.view.animation.PathInterpolator;

/** Draws Alive-inspired transitions, sensor parallax/grating/sheen, and fluid touch ripples. */
final class AuroraAliveRenderer {
    static final String STYLE_SETTING = AuroraAliveMotion.STYLE_SETTING;

    enum Style {
        OFF(0, 0, false, false),
        SAIL(1, 480, false, false),
        FRAME(2, 530, false, false),
        MOON(3, 560, false, false),
        DOOR(4, 680, false, false),
        RIDGE(5, 700, false, false),
        GALAXY(6, 820, false, false),
        LIQUID(7, 660, true, true),
        GRATING(8, 620, true, false),
        FLASH_CARD(9, 530, true, true),
        AURORA(10, 680, false, false),
        PARALLAX(11, 590, true, false),
        DUNES(12, 680, false, false),
        OPEN_SEA(13, 680, false, false),
        STREAM(14, 720, false, true),
        UNDERTOW(15, 770, false, true),
        RIPPLE(16, 660, false, true),
        BUBBLES(17, 650, true, true),
        STEREO_V4(18, 620, true, false),
        STEREO_V5(19, 620, true, false),
        STEREO_V6(20, 620, true, false),
        SCENE_MOON(21, 0, false, false),
        SCENE_SNOW(22, 0, false, false),
        SCENE_GEOMETRY(23, 0, false, false),
        SCENE_SATURN(24, 0, false, false),
        SCENE_EARTH(25, 0, false, false),
        SCENE_MARS(26, 0, false, false);

        final int id;
        final int duration;
        final boolean usesSensor;
        final boolean usesTouch;

        Style(int id, int duration, boolean usesSensor, boolean usesTouch) {
            this.id = id;
            this.duration = duration;
            this.usesSensor = usesSensor;
            this.usesTouch = usesTouch;
        }

        String xiaomiFamily() {
            return switch (this) {
                case SCENE_MOON -> "Moon";
                case SCENE_SNOW -> "Snowmountain";
                case SCENE_GEOMETRY -> "Geometry";
                case SCENE_SATURN -> "Saturn";
                case SCENE_EARTH -> "Earth";
                case SCENE_MARS -> "Mars";
                default -> null;
            };
        }

        int stereoVersion() {
            return switch (this) {
                case STEREO_V4 -> 4;
                case STEREO_V5 -> 5;
                case STEREO_V6 -> 6;
                default -> 0;
            };
        }

        boolean isWaterMesh() {
            return this == LIQUID || this == STREAM || this == UNDERTOW || this == RIPPLE;
        }

        static Style fromId(int id) {
            for (Style style : values()) {
                if (style.id == id) return style;
            }
            return OFF;
        }
    }

    private static final PathInterpolator EASE = new PathInterpolator(.23f, 0f, .25f, 1f);
    private static final PathInterpolator SAIL_EXPAND = new PathInterpolator(.13f, .04f, 0f, 1f);
    private static final PathInterpolator SAIL_DIRECT_EXPAND = new PathInterpolator(0f, 0f, 0f, 1f);
    private static final PathInterpolator SAIL_COLLAPSE = new PathInterpolator(.37f, .04f, .04f, 1f);
    private static final PathInterpolator SAIL_DISTORT = new PathInterpolator(0f, .5f, 0f, 1f);
    private static final PathInterpolator SAIL_DECOR = new PathInterpolator(.33f, 0f, .67f, 1f);
    private static final PathInterpolator SAIL_BLUR_IN = new PathInterpolator(.17f, 0f, .83f, 1f);
    private static final int MESH_COLUMNS = 16;
    private static final int MESH_ROWS = 24;
    private static final int[] AURORA_COLORS = {0xff7b3cbd, 0xff39b996, 0xff142d75};
    private static final int[] DUNE_COLORS = {0xff844c44, 0xffd8a16e, 0xff625055};
    private static final int[] SEA_COLORS = {0xff246da9, 0xff64a1b3, 0xff142a53};
    private static final int[] SHEEN_COLORS = {
        0x00ffffff, 0x38bfe6ff, 0x7affffff, 0x38ffd6f5, 0x00ffffff
    };
    private static final float[] SHEEN_STOPS = {0f, 0.34f, 0.50f, 0.66f, 1f};

    // Build the lens from the user's wallpaper. Keep all distances in surface pixels
    // so a wide or tall crop does not stretch the circular refraction.
    private static final String SAIL_SHADER = """
            uniform shader photo;
            uniform float2 center;
            uniform float radius;
            uniform float ambient;
            uniform float refractionAmount;
            uniform float blurAmount;
            uniform float decoration;
            uniform float phase;
            uniform float motion;

            half4 main(float2 p) {
                float2 offset = p - center;
                float dist = length(offset);
                float r = dist / radius;
                float aa = 1.4 / radius;
                half3 outside = photo.eval(p).rgb * half(1.0 - ambient);
                if (r >= 1.0 + aa) return half4(outside, 1.0);
                float coverage = 1.0 - smoothstep(1.0 - aa, 1.0 + aa, r);
                float movingRing = 1.0 - smoothstep(0.0, 0.15,
                        abs(r - (0.26 + 0.38 * motion)));
                // Flyme's reference pose uses lens scale .22 and distortion 9 / .22.
                // Express the radial term in lens units so rotation preserves the optics.
                float lensScale = (2.0 - 1.98 * min(r * r, 1.0)) / 0.88;
                float refraction = mix(1.0, lensScale, refractionAmount);
                float2 sampleAt = center + offset * (refraction
                        + movingRing * motion * (1.0 - ambient) * 0.06);
                // Gaussian sample weights (1, 2, 1) in each axis, applied before grading.
                float spread = blurAmount * min(radius * 0.075, 22.0);
                float2 dx = float2(spread, 0.0);
                float2 dy = float2(0.0, spread);
                half3 refracted = photo.eval(sampleAt).rgb;
                if (spread > 0.1) {
                    refracted = refracted * 0.25
                            + (photo.eval(sampleAt + dx).rgb + photo.eval(sampleAt - dx).rgb
                            + photo.eval(sampleAt + dy).rgb + photo.eval(sampleAt - dy).rgb) * 0.125
                            + (photo.eval(sampleAt + dx + dy).rgb
                            + photo.eval(sampleAt + dx - dy).rgb
                            + photo.eval(sampleAt - dx + dy).rgb
                            + photo.eval(sampleAt - dx - dy).rgb) * 0.0625;
                }
                half luminance = dot(refracted, half3(0.2125, 0.7154, 0.0721));
                refracted = clamp(mix(half3(luminance), refracted,
                        half(1.0 + 0.5 * decoration)), 0.0, 1.0);
                float2 direction = offset / max(dist, 0.001);
                float2 light = float2(cos(phase), sin(phase));
                float facing = clamp(dot(direction, light) * 0.5 + 0.5, 0.0, 1.0);
                float rim = smoothstep(0.87, 0.99, r) * coverage;
                float glint = pow(facing, 9.0) * rim;
                float reflection = pow(1.0 - facing, 6.0)
                        * smoothstep(0.71, 0.91, r) * (1.0 - smoothstep(0.91, 1.0, r));
                half3 lens = refracted * half(1.0 - decoration * rim * 0.38)
                        + half3(0.72, 0.86, 1.0) * half(decoration * glint * 0.52)
                        + half3(0.44, 0.64, 0.82) * half(decoration * reflection * 0.27);
                float ripple = pow(max(0.0, 1.0 - abs(r - 0.88) * 10.0), 2.0) * 0.14;
                lens += half3(ripple * motion * coverage);
                return half4(mix(outside, lens, half(coverage)), 1.0);
            }
            """;

    private final Paint mSailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RuntimeShader mSailShader;
    private Bitmap mSailPhoto;
    private final Rect mSailPhotoBounds = new Rect();
    private final RectF mSailWindow = new RectF();

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path mMask = new Path();
    private final Path mSlatPath = new Path();
    private final RectF mCard = new RectF();
    private final Matrix mImageMatrix = new Matrix();
    private final Matrix mGradientMatrix = new Matrix();
    private final float[] mMesh = new float[2 * (MESH_COLUMNS + 1) * (MESH_ROWS + 1)];

    private final LinearGradient mAuroraGradient = new LinearGradient(
            0f, 1f, 1f, 0f, AURORA_COLORS, null, Shader.TileMode.CLAMP);
    private final LinearGradient mDuneGradient = new LinearGradient(
            0f, 1f, 1f, 0f, DUNE_COLORS, null, Shader.TileMode.CLAMP);
    private final LinearGradient mSeaGradient = new LinearGradient(
            0f, 1f, 1f, 0f, SEA_COLORS, null, Shader.TileMode.CLAMP);
    private final LinearGradient mSheenGradient = new LinearGradient(
            0f, 0f, 1f, 0.42f, SHEEN_COLORS, SHEEN_STOPS, Shader.TileMode.CLAMP);

    private Bitmap mCachedBitmap;
    private BitmapShader mCachedShader;

    static float ease(float fraction) {
        return EASE.getInterpolation(fraction);
    }

    void onBitmapUnloaded() {
        mCachedBitmap = null;
        mCachedShader = null;
        mSailPaint.setShader(null);
        mSailShader = null;
        mSailPhoto = null;
        mSailPhotoBounds.setEmpty();
    }

    private BitmapShader obtainBitmapShader(Bitmap bitmap) {
        if (mCachedBitmap != bitmap || mCachedShader == null) {
            mCachedBitmap = bitmap;
            mCachedShader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        return mCachedShader;
    }

    private static boolean hasInteractiveMotion(Style style, AuroraAliveMotion alive) {
        if (alive == null) return false;
        if (style.usesTouch && alive.activeRipples() > 0) return true;
        if (Math.abs(alive.swipeWave()) > 1e-3f) return true;
        if (style.usesSensor && (Math.abs(alive.tiltX()) > 1e-3f
                || Math.abs(alive.tiltY()) > 1e-3f)) {
            return true;
        }
        return (style == Style.PARALLAX || style == Style.GRATING || style == Style.FLASH_CARD)
                && Math.abs(alive.pageOffset()) > 5e-3f;
    }

    void drawCenterCropBitmap(Canvas canvas, Bitmap bitmap, Rect dest, Paint paint) {
        if (bitmap == null || bitmap.isRecycled() || dest.isEmpty()) return;
        final int bw = Math.max(1, bitmap.getWidth());
        final int bh = Math.max(1, bitmap.getHeight());
        final float dw = dest.width();
        final float dh = dest.height();
        final float scale = Math.max(dw / bw, dh / bh);
        final float tx = dest.left + (dw - bw * scale) * 0.5f;
        final float ty = dest.top + (dh - bh * scale) * 0.5f;
        mImageMatrix.setScale(scale, scale);
        mImageMatrix.postTranslate(tx, ty);
        canvas.drawBitmap(bitmap, mImageMatrix, paint != null ? paint : mPaint);
    }

    void drawSail(Canvas canvas, Bitmap bitmap, Rect dest, float ambient, float motion,
            float phase, int offsetX, int offsetY, RectF clockBounds,
            float refraction, float blur, float decoration) {
        if (bitmap == null || bitmap.isRecycled() || dest.isEmpty()) return;
        if (!canvas.isHardwareAccelerated() || (ambient <= 0f && motion <= 0f)) {
            drawCenterCropBitmap(canvas, bitmap, dest, null);
            if (ambient > 0f) canvas.drawColor(Color.argb(ambient * .78f, 0f, 0f, 0f));
            return;
        }

        final float width = dest.width();
        final float height = dest.height();
        if (mSailShader == null) mSailShader = new RuntimeShader(SAIL_SHADER);
        if (mSailPhoto != bitmap || !mSailPhotoBounds.equals(dest)) {
            final float scale = Math.max(width / bitmap.getWidth(), height / bitmap.getHeight());
            final BitmapShader photo = new BitmapShader(bitmap, Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP);
            photo.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            mImageMatrix.setScale(scale, scale);
            mImageMatrix.postTranslate(dest.exactCenterX() - bitmap.getWidth() * scale * .5f,
                    dest.exactCenterY() - bitmap.getHeight() * scale * .5f);
            photo.setLocalMatrix(mImageMatrix);
            mSailShader.setInputShader("photo", photo);
            mSailPhoto = bitmap;
            mSailPhotoBounds.set(dest);
        }
        resolveSailWindow(dest, clockBounds, offsetX, offsetY, mSailWindow);
        final float aodRadius = mSailWindow.width() / 2f;
        if (aodRadius == 0f && ambient >= 1f) {
            canvas.drawColor(Color.BLACK);
            return;
        }
        mSailShader.setFloatUniform("center",
                dest.exactCenterX() + (mSailWindow.centerX() - dest.exactCenterX()) * ambient,
                dest.exactCenterY() + (mSailWindow.centerY() - dest.exactCenterY()) * ambient);
        final float expanded = (float) Math.hypot(width, height) * .52f;
        mSailShader.setFloatUniform("radius",
                Math.max(.01f, expanded + (aodRadius - expanded) * ambient));
        mSailShader.setFloatUniform("ambient", ambient);
        mSailShader.setFloatUniform("refractionAmount", refraction);
        mSailShader.setFloatUniform("blurAmount", blur);
        mSailShader.setFloatUniform("decoration", decoration);
        mSailShader.setFloatUniform("phase", phase);
        mSailShader.setFloatUniform("motion", motion);
        mSailPaint.setShader(mSailShader);
        canvas.drawRect(dest, mSailPaint);
    }

    static void resolveSailWindow(Rect dest, RectF clockBounds, int offsetX, int offsetY,
            RectF result) {
        final float radius = Math.min(dest.width(), dest.height()) * .22f;
        final float targetX = dest.exactCenterX() + offsetX;
        final float targetY = dest.top + dest.height() * .335f + offsetY;
        final float gap = radius * .08f;
        float bestRadius = -1f;
        float bestDistance = Float.POSITIVE_INFINITY;
        final boolean avoidClock = clockBounds != null && !clockBounds.isEmpty();
        for (int side = 0; side < (avoidClock ? 4 : 1); side++) {
            float left = dest.left;
            float top = dest.top;
            float right = dest.right;
            float bottom = dest.bottom;
            if (avoidClock) {
                switch (side) {
                    case 0 -> bottom = dest.top + dest.height() * clockBounds.top - gap;
                    case 1 -> top = dest.top + dest.height() * clockBounds.bottom + gap;
                    case 2 -> right = dest.left + dest.width() * clockBounds.left - gap;
                    case 3 -> left = dest.left + dest.width() * clockBounds.right + gap;
                    default -> { }
                }
            }
            final float fit = Math.min(radius, Math.min(right - left, bottom - top) / 2f);
            if (fit <= 0f) continue;
            final float x = Math.max(left + fit, Math.min(right - fit, targetX));
            final float y = Math.max(top + fit, Math.min(bottom - fit, targetY));
            final float distance = (x - targetX) * (x - targetX) + (y - targetY) * (y - targetY);
            if (fit > bestRadius || (fit == bestRadius && distance < bestDistance)) {
                bestRadius = fit;
                bestDistance = distance;
                result.set(x - fit, y - fit, x + fit, y + fit);
            }
        }
        if (bestRadius <= 0f) {
            // No visible area remains around the clock. Keep the AOD background black.
            result.set(dest.exactCenterX(), dest.exactCenterY(),
                    dest.exactCenterX(), dest.exactCenterY());
        }
    }

    static float sailGeometryProgress(float progress, boolean collapsing, boolean toLock) {
        return (collapsing ? SAIL_COLLAPSE : toLock ? SAIL_EXPAND : SAIL_DIRECT_EXPAND)
                .getInterpolation(progress);
    }

    static float sailRefractionProgress(float progress, boolean collapsing, boolean toLock) {
        return collapsing ? SAIL_DECOR.getInterpolation(progress)
                : SAIL_DISTORT.getInterpolation(Math.min(1f, progress * (toLock ? 950f / 800f
                        : 1000f / 900f)));
    }

    static float sailBlurProgress(float progress, boolean collapsing, boolean toLock) {
        return collapsing ? SAIL_BLUR_IN.getInterpolation(progress)
                : SAIL_DECOR.getInterpolation(Math.min(1f,
                        progress * (toLock ? 950f : 1000f) / 183f));
    }

    static float sailDecorationProgress(float progress, boolean collapsing, boolean toLock) {
        return SAIL_DECOR.getInterpolation(collapsing ? progress : Math.min(1f,
                progress * (toLock ? 950f : 1000f) / 33f));
    }

    static int sailTransitionDuration(float fromAod, float toAod, boolean fromLock,
            boolean toLock) {
        if (toAod > fromAod) return 650;
        if (toAod < fromAod) return toLock ? 950 : 1000;
        return fromLock ? 650 : 300;
    }

    void draw(Canvas canvas, Bitmap bitmap, Rect dest, Style style, float lock, float ambient,
            float motion, AuroraAliveMotion alive, int displayWidth, int displayHeight) {
        final boolean interactive = hasInteractiveMotion(style, alive);
        if (style == Style.OFF) {
            canvas.drawBitmap(bitmap, null, dest, null);
            return;
        }
        if (lock == 0f && ambient == 0f && motion == 0f && !interactive) {
            drawCenterCropBitmap(canvas, bitmap, dest, null);
            return;
        }

        final float tiltX = alive != null && style.usesSensor ? alive.tiltX() : 0f;
        final float tiltY = alive != null && style.usesSensor ? alive.tiltY() : 0f;
        final float pageOffset = alive != null ? alive.pageOffset() : 0f;
        final float swipeWave = alive != null ? alive.swipeWave() : 0f;
        final boolean hasRipples = alive != null && style.usesTouch && alive.activeRipples() > 0;

        final float cx = dest.exactCenterX();
        final float cy = dest.exactCenterY();
        final float width = displayWidth > 0 ? Math.min(dest.width(), displayWidth) : dest.width();
        final float height = displayHeight > 0
                ? Math.min(dest.height(), displayHeight) : dest.height();
        // OpenAlive transitions from framed shape (AOD) to full-screen wallpaper (Lock & Home).
        // On Lock screen (ambient == 0, lock == 1), only transition motion or interactive styles
        // draw overlays; the dark mask cutout belongs to AOD (ambient > 0) and wake/sleep morphs.
        final float shape = Math.min(1f, ambient);
        final int save = canvas.save();
        try {
            final boolean waterActive = style.isWaterMesh()
                    && (motion > 0f || hasRipples || Math.abs(swipeWave) > 1e-3f
                            || (style == Style.LIQUID
                                    && (Math.abs(tiltX) > 1e-3f || Math.abs(tiltY) > 1e-3f)));
            if (waterActive) {
                drawWater(canvas, bitmap, dest, style, motion, tiltX, tiltY, swipeWave, alive);
            } else {
                drawBackdrop(canvas, bitmap, dest, style, lock, motion, tiltX, tiltY, pageOffset,
                        width, height, cx, cy);
            }

            if (shape <= 0f) {
                drawHomeInteractiveOverlay(canvas, bitmap, dest, style, lock, motion, tiltX, tiltY,
                        pageOffset, alive);
                return;
            }

            final float shade = .78f * shape;
            canvas.drawColor(Color.argb(shade, 0f, 0f, 0f));

            final float reveal = Math.max(0f, shape - .18f * motion);
            final float x = cx;
            final float y = cy - height * (.04f + .06f * ambient);
            final float size = Math.min(width, height * .8f) * (.38f - .10f * ambient + .18f * (1f - shape));
            final BitmapShader image = obtainBitmapShader(bitmap);

            if (style == Style.GRATING) {
                drawLenticularGrating(canvas, bitmap, dest, image, x, y, size, reveal, ambient,
                        motion, tiltX, pageOffset);
                return;
            }
            if (style == Style.BUBBLES) {
                drawBubbles(canvas, bitmap, dest, image, x, y, size, reveal, ambient, motion,
                        tiltX, tiltY, alive);
                return;
            }

            mMask.rewind();
            switch (style) {
                case FRAME, FLASH_CARD -> {
                    final float cardWidth = size * (style == Style.FRAME ? .88f : .96f);
                    mCard.set(x - cardWidth, y - size * 1.12f, x + cardWidth, y + size * 1.12f);
                    mMask.addRoundRect(mCard, size * .12f, size * .12f, Path.Direction.CW);
                }
                case MOON -> mMask.addCircle(x, y, size, Path.Direction.CW);
                case DOOR -> {
                    final float edge = size * (.64f + .5f * motion);
                    mCard.set(x - edge, y - size * 1.26f, x + edge, y + size * 1.26f);
                    mMask.addRoundRect(mCard, edge, edge, Path.Direction.CW);
                }
                case RIDGE -> {
                    mMask.moveTo(x - size, y + size * .65f);
                    mMask.lineTo(x - size * .36f, y - size * .58f);
                    mMask.lineTo(x - size * .08f, y - size * .27f);
                    mMask.lineTo(x + size * .42f, y - size * .88f);
                    mMask.lineTo(x + size, y + size * .65f);
                    mMask.close();
                }
                case GALAXY -> {
                    mCard.set(x - size * 1.16f, y - size * .61f,
                            x + size * 1.16f, y + size * .61f);
                    mMask.addOval(mCard, Path.Direction.CW);
                }
                case LIQUID, STREAM, UNDERTOW, RIPPLE -> {
                    final float sloshX = style == Style.LIQUID ? size * .10f * tiltX : 0f;
                    final float sloshY = style == Style.LIQUID ? size * .08f * tiltY : 0f;
                    mMask.moveTo(x - size + sloshX, y + sloshY);
                    mMask.cubicTo(x - size, y - size * 1.4f + sloshY, x + size * 1.3f + sloshX,
                            y - size * .92f, x + size + sloshX, y + size * .12f - sloshY);
                    mMask.cubicTo(x + size * .8f - sloshX, y + size * 1.44f + sloshY,
                            x - size * 1.2f, y + size * .85f - sloshY,
                            x - size + sloshX, y + sloshY);
                    mMask.close();
                }
                case AURORA, DUNES, OPEN_SEA -> {
                    mMask.moveTo(x - size * 1.18f, y + size * .78f);
                    mMask.cubicTo(x - size * .54f, y - size * 1.6f, x + size * .38f,
                            y + size * .32f, x + size * 1.16f, y - size * .6f);
                    mMask.cubicTo(x + size * .78f, y + size * 1.1f, x - size * .18f,
                            y - size * .5f, x - size * 1.18f, y + size * .78f);
                    mMask.close();
                }
                case PARALLAX -> {
                    mCard.set(x - size, y - size * 1.1f, x + size, y + size * 1.1f);
                    mMask.addRoundRect(mCard, size * .28f, size * .28f, Path.Direction.CW);
                }
                default -> { return; }
            }

            switch (style) {
                case MOON -> canvas.scale(1f - .23f * motion, 1f - .23f * motion, x, y);
                case DOOR -> canvas.scale(1f + .28f * motion, 1f, x, y);
                case RIDGE -> canvas.translate(0f, size * .43f * motion);
                case GALAXY -> canvas.scale(1f + .30f * motion, 1f + .30f * motion, x, y);
                default -> { }
            }
            if (style == Style.FRAME || style == Style.FLASH_CARD || style == Style.GALAXY) {
                final float angle = switch (style) {
                    case FRAME -> -5f;
                    case GALAXY -> -27f;
                    default -> 8f + 12f * motion + 6.5f * tiltX;
                };
                canvas.rotate(angle * reveal, x, y);
            }
            if (style == Style.FLASH_CARD && (Math.abs(tiltX) > 1e-3f || Math.abs(tiltY) > 1e-3f)) {
                canvas.translate(width * .022f * tiltX * reveal, height * .016f * tiltY * reveal);
                canvas.skew(0.035f * tiltX * reveal, 0.022f * tiltY * reveal);
            }
            if (style == Style.PARALLAX) {
                canvas.translate(
                        -width * (.035f * motion + .042f * tiltX + .022f * pageOffset) * reveal,
                        -height * (.030f * tiltY) * reveal);
            }

            configureImageShader(bitmap, dest, image,
                    style == Style.PARALLAX ? width * .018f * tiltX : 0f,
                    style == Style.PARALLAX ? height * .014f * tiltY : 0f);
            mPaint.setShader(image);
            mPaint.setAlpha(Math.round(255f * reveal * (1f - .18f * ambient)));
            canvas.drawPath(mMask, mPaint);

            if (style == Style.FRAME || style == Style.FLASH_CARD || style == Style.PARALLAX) {
                mPaint.setShader(null);
                mPaint.setColor(Color.WHITE);
                final float rimBoost = style == Style.FLASH_CARD
                        ? 1f + .22f * Math.min(1f, (float) Math.hypot(tiltX, tiltY))
                        : (style == Style.PARALLAX ? .55f : 1f);
                mPaint.setAlpha(Math.min(255,
                        Math.round(185f * rimBoost * reveal * (1f - .25f * ambient))));
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(Math.max(1f, size * (style == Style.PARALLAX ? .018f : .038f)));
                canvas.drawPath(mMask, mPaint);
                mPaint.setStyle(Paint.Style.FILL);
            }

            if (style == Style.FLASH_CARD) {
                drawFlashSheen(canvas, mMask, x, y, size * 2.2f, reveal * (1f - .25f * ambient),
                        motion, tiltX, tiltY, pageOffset, alive);
            }

            final LinearGradient palette = switch (style) {
                case AURORA -> mAuroraGradient;
                case DUNES -> mDuneGradient;
                case OPEN_SEA -> mSeaGradient;
                default -> null;
            };
            if (palette != null) {
                final float drift = size * (.55f * motion + .42f * pageOffset);
                final float span = Math.max(1f, size * 2f);
                mGradientMatrix.setScale(span, span);
                mGradientMatrix.postTranslate(x - size + drift, y - size);
                palette.setLocalMatrix(mGradientMatrix);
                mPaint.setShader(palette);
                mPaint.setAlpha(Math.round(135f * reveal * (1f - .20f * ambient)));
                canvas.drawPath(mMask, mPaint);
            }
        } finally {
            mPaint.setShader(null);
            mPaint.setAlpha(255);
            mPaint.setStyle(Paint.Style.FILL);
            canvas.restoreToCount(save);
        }
    }

    private void drawBackdrop(Canvas canvas, Bitmap bitmap, Rect dest, Style style, float lock,
            float motion, float tiltX, float tiltY, float pageOffset, float width, float height,
            float cx, float cy) {
        float tx = 0f;
        float ty = 0f;
        float baseMargin = 1f;
        if (style == Style.PARALLAX) {
            tx = width * (.022f * motion + .032f * tiltX - .025f * pageOffset);
            ty = height * (.022f * tiltY);
            baseMargin = 1.07f;
        } else if (style == Style.FLASH_CARD || style == Style.GRATING) {
            tx = width * (.016f * tiltX - .015f * pageOffset);
            ty = height * (.012f * tiltY);
            baseMargin = 1.04f;
        } else if (Math.abs(pageOffset) > 5e-3f) {
            tx = -width * .018f * pageOffset;
            baseMargin = 1.02f;
        }
        // Use a constant margin per style rather than a dynamic zoom computed from |tx|/|ty| so the
        // wallpaper never pumps in and out when tilting or swiping pages.
        final float zoom = Math.max(baseMargin, 1f + .04f * lock + .05f * motion);
        if (zoom <= 1.0005f && Math.abs(tx) < 0.25f && Math.abs(ty) < 0.25f) {
            drawCenterCropBitmap(canvas, bitmap, dest, null);
            return;
        }
        canvas.save();
        canvas.translate(tx, ty);
        canvas.scale(zoom, zoom, cx, cy);
        drawCenterCropBitmap(canvas, bitmap, dest, mPaint);
        canvas.restore();
    }

    private void drawHomeInteractiveOverlay(Canvas canvas, Bitmap bitmap, Rect dest, Style style,
            float lock, float motion, float tiltX, float tiltY, float pageOffset,
            AuroraAliveMotion alive) {
        if (style == Style.BUBBLES && (lock > 0f || motion > 0f
                || Math.abs(tiltX) > 1e-3f || Math.abs(tiltY) > 1e-3f
                || (alive != null && alive.activeRipples() > 0))) {
            final float cx = dest.exactCenterX();
            final float cy = dest.exactCenterY();
            final float size = Math.min(dest.width(), dest.height() * .8f) * .36f;
            final float reveal = Math.min(1f, Math.max(lock, motion * 1.4f
                    + (float) Math.hypot(tiltX, tiltY) * 0.65f
                    + (alive != null && alive.activeRipples() > 0 ? 0.55f : 0f)));
            if (reveal > 0.02f) {
                drawBubbles(canvas, bitmap, dest, obtainBitmapShader(bitmap), cx, cy, size,
                        reveal, 0f, motion, tiltX, tiltY, alive);
            }
            return;
        }
        if (style == Style.GRATING && (Math.abs(tiltX) > 0.01f || Math.abs(pageOffset) > 0.01f
                || motion > 0f)) {
            final int slats = 20;
            final float slatW = (float) dest.width() / slats;
            final BitmapShader image = obtainBitmapShader(bitmap);
            for (int i = 0; i < slats; i++) {
                final float phase = (i * 0.55f) - tiltX * 3.4f - pageOffset * 2.2f;
                final float shiftX = (float) Math.sin(phase) * slatW * 0.65f
                        * Math.min(1f, Math.abs(tiltX) * 1.3f + Math.abs(pageOffset) + motion);
                configureImageShader(bitmap, dest, image, shiftX, 0f);
                mPaint.setShader(image);
                mPaint.setAlpha(255);
                canvas.drawRect(dest.left + i * slatW, dest.top,
                        dest.left + (i + 1f) * slatW, dest.bottom, mPaint);
            }
            mPaint.setShader(null);
            return;
        }
        if (style == Style.FLASH_CARD) {
            final float strength = Math.min(1f,
                    (float) Math.hypot(tiltX, tiltY) * .65f + motion * 0.6f
                            + (alive != null && alive.activeRipples() > 0 ? .25f : 0f));
            if (strength <= 0.02f) return;
            mMask.rewind();
            mCard.set(dest);
            mMask.addRect(mCard, Path.Direction.CW);
            drawFlashSheen(canvas, mMask, dest.exactCenterX(), dest.exactCenterY(),
                    Math.max(dest.width(), dest.height()), strength * 0.28f, motion, tiltX, tiltY,
                    pageOffset, alive);
            return;
        }
        final LinearGradient palette = switch (style) {
            case AURORA -> mAuroraGradient;
            case DUNES -> mDuneGradient;
            case OPEN_SEA -> mSeaGradient;
            default -> null;
        };
        if (palette != null && (lock > 0f || motion > 0f || Math.abs(pageOffset) > 0.01f)) {
            final float span = Math.max(dest.width(), dest.height());
            final float drift = dest.width() * (.35f * motion + .28f * pageOffset);
            mGradientMatrix.setScale(span, span);
            mGradientMatrix.postTranslate(dest.left + drift, dest.top);
            palette.setLocalMatrix(mGradientMatrix);
            mPaint.setShader(palette);
            mPaint.setAlpha(Math.round(72f * Math.min(1f, 0.35f + 0.45f * lock + 0.55f * motion)));
            canvas.drawRect(dest, mPaint);
            mPaint.setShader(null);
        }
    }

    private void drawLenticularGrating(Canvas canvas, Bitmap bitmap, Rect dest, BitmapShader image,
            float x, float y, float size, float reveal, float ambient, float motion, float tiltX,
            float pageOffset) {
        final int save = canvas.save();
        canvas.rotate((-12f + 4.5f * tiltX) * reveal, x, y);
        final float baseAlpha = 255f * reveal * (1f - .20f * ambient);
        for (int i = -3; i <= 3; i++) {
            final float center = x + i * size * .29f;
            final float panel = size * (1.1f - Math.abs(i) * .15f);
            mCard.set(center - size * .104f, y - panel, center + size * .104f, y + panel);
            mSlatPath.rewind();
            mSlatPath.addRoundRect(mCard, size * .08f, size * .08f, Path.Direction.CW);

            final float slatPhase = (i * 0.72f) - tiltX * 2.8f - pageOffset * 1.8f;
            final float sampleShift = ((i * 0.16f) + tiltX * 0.85f + pageOffset * 0.5f
                    + ((i & 1) == 0 ? 0.18f : -0.18f) * motion) * size * 0.22f;
            configureImageShader(bitmap, dest, image, sampleShift, 0f);
            mPaint.setShader(image);
            mPaint.setAlpha(Math.round(baseAlpha));
            canvas.drawPath(mSlatPath, mPaint);

            final float ridge = Math.max(0f, (float) Math.cos(slatPhase));
            if (ridge > 0.05f) {
                mPaint.setShader(null);
                mPaint.setColor(Color.WHITE);
                mPaint.setAlpha(Math.round(48f * ridge * reveal * (1f - .25f * ambient)));
                canvas.drawPath(mSlatPath, mPaint);
            }
        }
        canvas.restoreToCount(save);
    }

    private void drawBubbles(Canvas canvas, Bitmap bitmap, Rect dest, BitmapShader image,
            float x, float y, float size, float reveal, float ambient, float motion,
            float tiltX, float tiltY, AuroraAliveMotion alive) {
        final float[] bx = {x - size * .45f, x + size * .37f, x + size * .68f};
        final float[] by = {
            y + size * (.37f - .24f * motion),
            y - size * (.37f + .36f * motion),
            y + size * .64f
        };
        final float[] br = {size * .49f, size * .61f, size * .23f};
        final float[] depth = {0.70f, 1.05f, 1.40f};

        for (int b = 0; b < 3; b++) {
            float cx = bx[b] - size * 0.20f * tiltX * depth[b];
            float cy = by[b] - size * 0.16f * tiltY * depth[b];
            if (alive != null && alive.activeRipples() > 0 && dest.width() > 0
                    && dest.height() > 0) {
                for (int r = 0; r < alive.rippleCapacity(); r++) {
                    if (!alive.isRippleActive(r)) continue;
                    final float rx = dest.left + alive.rippleX(r) * dest.width();
                    final float ry = dest.top + alive.rippleY(r) * dest.height();
                    final float dx = cx - rx;
                    final float dy = cy - ry;
                    final float dist = Math.max(size * 0.2f, (float) Math.hypot(dx, dy));
                    final float p = alive.rippleProgress(r);
                    final float impulse = (1f - p) * (1f - p) * alive.rippleStrength(r)
                            * Math.max(0f, 1f - dist / (size * 2.2f)) * size * 0.22f;
                    cx += (dx / dist) * impulse;
                    cy += (dy / dist) * impulse;
                }
            }
            mSlatPath.rewind();
            mSlatPath.addCircle(cx, cy, br[b], Path.Direction.CW);
            configureImageShader(bitmap, dest, image,
                    size * 0.08f * tiltX * depth[b], size * 0.06f * tiltY * depth[b]);
            mPaint.setShader(image);
            mPaint.setAlpha(Math.round(255f * reveal * (1f - .20f * ambient)));
            canvas.drawPath(mSlatPath, mPaint);

            mPaint.setShader(null);
            mPaint.setColor(Color.WHITE);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(Math.max(1f, br[b] * 0.045f));
            mPaint.setAlpha(Math.round(92f * reveal * (1f - .25f * ambient)));
            canvas.drawPath(mSlatPath, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawFlashSheen(Canvas canvas, Path targetMask, float cx, float cy, float span,
            float visibility, float motion, float tiltX, float tiltY, float pageOffset,
            AuroraAliveMotion alive) {
        float touchPulse = 0f;
        if (alive != null && alive.activeRipples() > 0) {
            for (int i = 0; i < alive.rippleCapacity(); i++) {
                if (alive.isRippleActive(i)) {
                    final float p = alive.rippleProgress(i);
                    touchPulse = Math.max(touchPulse, (1f - p) * alive.rippleStrength(i));
                }
            }
        }
        final float sweep = tiltX * 0.72f + tiltY * 0.38f + pageOffset * 0.65f + motion * 0.55f
                + touchPulse * 0.35f;
        final float intensity = Math.min(1f,
                Math.abs(tiltX) * 0.9f + Math.abs(tiltY) * 0.7f + motion * 0.6f + touchPulse * 0.8f);
        if (intensity <= 0.02f || visibility <= 0.01f) return;
        final float width = Math.max(1f, span * 1.35f);
        mGradientMatrix.setScale(width, width);
        mGradientMatrix.postTranslate(cx - width * 0.5f + sweep * span * 0.62f, cy - width * 0.5f);
        mSheenGradient.setLocalMatrix(mGradientMatrix);
        mPaint.setShader(mSheenGradient);
        mPaint.setAlpha(Math.min(220, Math.round(175f * visibility * intensity)));
        canvas.drawPath(targetMask, mPaint);
        mPaint.setShader(null);
    }

    private void configureImageShader(Bitmap bitmap, Rect dest, BitmapShader shader,
            float sampleShiftX, float sampleShiftY) {
        final int bw = Math.max(1, bitmap.getWidth());
        final int bh = Math.max(1, bitmap.getHeight());
        final float dw = dest.width();
        final float dh = dest.height();
        final float scale = Math.max(dw / bw, dh / bh);
        final float tx = dest.left + (dw - bw * scale) * 0.5f + sampleShiftX;
        final float ty = dest.top + (dh - bh * scale) * 0.5f + sampleShiftY;
        mImageMatrix.setScale(scale, scale);
        mImageMatrix.postTranslate(tx, ty);
        shader.setLocalMatrix(mImageMatrix);
    }

    private void drawWater(Canvas canvas, Bitmap bitmap, Rect dest, Style style, float motion,
            float tiltX, float tiltY, float swipeWave, AuroraAliveMotion alive) {
        final float sloshAmp = style == Style.LIQUID
                ? Math.min(1f, (float) Math.hypot(tiltX, tiltY)) : 0f;
        final float baseEnergy = motion + 0.55f * sloshAmp + 0.45f * Math.abs(swipeWave);
        final int rippleCap = alive != null && style.usesTouch ? alive.rippleCapacity() : 0;
        final boolean anyRipples = alive != null && style.usesTouch && alive.activeRipples() > 0;
        final float aspect = dest.height() > 0 ? (float) dest.height() / Math.max(1, dest.width())
                : 1.8f;

        int vertex = 0;
        for (int row = 0; row <= MESH_ROWS; row++) {
            final float y = (float) row / MESH_ROWS;
            for (int column = 0; column <= MESH_COLUMNS; column++) {
                final float x = (float) column / MESH_COLUMNS;
                // Pin the outer border to the exact surface frame so displacement never tears.
                final float borderPin = x * (1f - x) * y * (1f - y) * 16f;
                float dx = 0f;
                float dy = 0f;

                if (baseEnergy > 1e-4f) {
                    final float drift = motion + 0.45f * swipeWave
                            + (style == Style.LIQUID ? (tiltX * 0.42f + tiltY * 0.28f) : 0f);
                    final double phase = switch (style) {
                        case STREAM -> (y * 2.6f + x * .6f - drift) * 2.0 * Math.PI;
                        case UNDERTOW -> (y * 1.4f - x * 1.8f + drift) * 2.0 * Math.PI;
                        case RIPPLE -> (Math.hypot(x - .5f, y - .48f) * 6.0 - drift)
                                * 2.0 * Math.PI;
                        default -> (y * 2.1f + x * (1f + 0.35f * tiltX)
                                - drift - 0.30f * tiltY) * 2.0 * Math.PI;
                    };
                    final float env = borderPin * Math.min(1.25f, baseEnergy);
                    dx += (float) Math.sin(phase) * .030f * env + swipeWave * .014f * borderPin;
                    dy += (float) Math.cos(phase) * .018f * env
                            + (style == Style.LIQUID ? tiltY * .012f * borderPin : 0f);
                }

                if (anyRipples && borderPin > 0f) {
                    for (int r = 0; r < rippleCap; r++) {
                        if (!alive.isRippleActive(r)) continue;
                        final float rx = x - alive.rippleX(r);
                        final float ry = (y - alive.rippleY(r)) * aspect;
                        final float dist = (float) Math.hypot(rx, ry);
                        final float p = alive.rippleProgress(r);
                        final float front = p * 0.92f;
                        final float band = dist - front;
                        if (Math.abs(band) > 0.28f) continue;
                        final float falloff = (1f - Math.abs(band) / 0.28f)
                                * (1f - p) * (1f - p) * alive.rippleStrength(r);
                        final float wave = (float) Math.sin(band * 26.0) * 0.026f * falloff
                                * borderPin;
                        final float inv = dist > 1e-4f ? 1f / dist : 0f;
                        dx += rx * inv * wave;
                        dy += (ry / aspect) * inv * wave;
                    }
                }

                mMesh[vertex++] = dest.left + (x + dx) * dest.width();
                mMesh[vertex++] = dest.top + (y + dy) * dest.height();
            }
        }
        final int bw = Math.max(1, bitmap.getWidth());
        final int bh = Math.max(1, bitmap.getHeight());
        final float dw = dest.width();
        final float dh = dest.height();
        // Map center-cropped image UVs onto the mesh vertices by scaling/translating the mesh
        // coordinates when the bitmap aspect ratio differs from dest.
        final float scale = Math.max(dw / bw, dh / bh);
        final float cropW = bw * scale;
        final float cropH = bh * scale;
        if (Math.abs(cropW - dw) > 1f || Math.abs(cropH - dh) > 1f) {
            final float offX = (dw - cropW) * 0.5f;
            final float offY = (dh - cropH) * 0.5f;
            final float sx = cropW / Math.max(1f, dw);
            final float sy = cropH / Math.max(1f, dh);
            for (int i = 0; i < mMesh.length; i += 2) {
                mMesh[i] = dest.left + offX + (mMesh[i] - dest.left) * sx;
                mMesh[i + 1] = dest.top + offY + (mMesh[i + 1] - dest.top) * sy;
            }
        }
        canvas.drawBitmapMesh(bitmap, MESH_COLUMNS, MESH_ROWS, mMesh, 0, null, 0, mPaint);
    }
}
