/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.wallpapers;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

import java.io.IOException;
import java.io.InputStream;

/**
 * Renders Flyme 9 Stereo V4–V6 color and depth pairs in ImageWallpaper's hardware canvas using
 * the original 4-band depth parallax + directional hole-repair Gaussian blur pipeline.
 */
final class AuroraAliveDepthRenderer {
    private static final String ASSET_PATH = "aurora_alive/stereo/";
    private static final String SHADER = """
            uniform shader photo;
            uniform shader depth;
            uniform float2 origin;
            uniform float2 extent;
            uniform float2 photoSize;
            uniform float2 depthSize;
            uniform float2 cropScale;
            uniform float2 shift;
            uniform float darkStrength;
            uniform float brightness;

            half4 sampleBand(float2 uv) {
                float2 uv1 = clamp(uv + shift * 0.4, 0.0, 1.0);
                float2 uv2 = clamp(uv + shift * 0.2, 0.0, 1.0);
                float2 uv4 = clamp(uv + shift * -0.2, 0.0, 1.0);
                float2 uv5 = clamp(uv + shift * -0.4, 0.0, 1.0);

                float d1 = depth.eval(uv1 * depthSize).r;
                half4 c1 = photo.eval(uv1 * photoSize);
                if (d1 <= 0.8 || d1 > 1.0) c1.a = 0.0;

                float d2 = depth.eval(uv2 * depthSize).r;
                half4 c2 = photo.eval(uv2 * photoSize);
                if (d2 <= 0.4 || d2 > 0.8) c2.a = 0.0;

                float d4 = depth.eval(uv4 * depthSize).r;
                half4 c4 = photo.eval(uv4 * photoSize);
                if (d4 <= 0.2 || d4 > 0.4) c4.a = 0.0;

                float d5 = depth.eval(uv5 * depthSize).r;
                half4 c5 = photo.eval(uv5 * photoSize);
                if (d5 < 0.0 || d5 > 0.2) c5.a = 0.0;

                half4 m1 = mix(c2, c1, c1.a);
                half4 m3 = mix(c4, m1, m1.a);
                half4 m4 = mix(c5, m3, m3.a);
                return clamp(m4, 0.0, 1.0);
            }

            half4 holeBlur(float2 uv) {
                float texel = 1.0 / 256.0;
                float startX = shift.x <= 0.0 ? -2.0 : 0.0;
                float startY = shift.y <= 0.0 ? -2.0 : 0.0;
                half4 acc = half4(0.0);
                for (int y = 0; y < 3; ++y) {
                    float wy = y == 1 ? 2.0 : 1.0;
                    for (int x = 0; x < 3; ++x) {
                        float wx = x == 1 ? 2.0 : 1.0;
                        float2 sampleUv = clamp(
                                uv + float2(startX + float(x), startY + float(y)) * texel,
                                0.0, 1.0);
                        acc += photo.eval(sampleUv * photoSize) * half(wx * wy);
                    }
                }
                return acc / 16.0;
            }

            half4 applyDark(half4 color) {
                if (darkStrength <= 0.0) return color;
                half s = half(darkStrength);
                half3 rgb = color.rgb * (1.0 - 0.3 * s);
                rgb = (rgb - 0.5) * (1.0 - 0.1 * s) + 0.5;
                rgb.r *= (1.0 - 0.063 * s);
                rgb.b *= (1.0 + 0.063 * s);
                half lum = dot(rgb, half3(0.2125, 0.7154, 0.0721));
                rgb = mix(half3(lum), rgb, 1.0 - 0.18 * s);
                return half4(clamp(rgb, 0.0, 1.0), color.a);
            }

            half4 main(float2 position) {
                float2 screenUv = (position - origin) / extent;
                float2 uv = (screenUv - 0.5) * cropScale + 0.5;
                half4 c = sampleBand(uv);
                bool hole = c.a == 0.0
                        || sampleBand(uv + float2(-0.001, -0.001)).a == 0.0
                        || sampleBand(uv + float2(0.001, -0.001)).a == 0.0
                        || sampleBand(uv + float2(0.001, 0.001)).a == 0.0
                        || sampleBand(uv + float2(-0.001, 0.001)).a == 0.0;
                if (hole) {
                    c = holeBlur(uv);
                }
                c = applyDark(c);
                return half4(c.rgb * half(brightness), 1.0);
            }
            """;

    private final Paint mPaint = new Paint();
    private RuntimeShader mShader;
    private int mVersion;
    private int mWidth;
    private int mHeight;

    void draw(AssetManager assets, Canvas canvas, Rect dest, int version, float lock,
            float ambient, float tiltX, float tiltY, float transition, boolean darkMode) {
        if (dest.isEmpty()) return;
        if (mShader == null || mVersion != version) load(assets, version);
        final float screenAspect = (float) dest.width() / Math.max(1, dest.height());
        final float photoAspect = (float) mWidth / Math.max(1, mHeight);
        float cropX = 0.96f;
        float cropY = 0.96f;
        if (photoAspect > screenAspect) {
            cropX *= screenAspect / photoAspect;
        } else {
            cropY *= photoAspect / screenAspect;
        }
        // Match OpenAlive StereoMotion: scale is 0.87 on lock/AOD and 1.0 on unlocked home.
        final float sceneScale = Math.max(0.80f, 1.0f - 0.13f * Math.max(lock, ambient)
                - 0.05f * transition);
        mShader.setFloatUniform("origin", dest.left, dest.top);
        mShader.setFloatUniform("extent", dest.width(), dest.height());
        mShader.setFloatUniform("cropScale", cropX * sceneScale, cropY * sceneScale);
        mShader.setFloatUniform("shift", clampTilt(tiltX) * 0.04f,
                clampTilt(tiltY) * 0.04f);
        mShader.setFloatUniform("darkStrength", darkMode ? 1f : 0f);
        mShader.setFloatUniform("brightness", 1f - 0.18f * ambient);
        mPaint.setShader(mShader);
        canvas.drawRect(dest, mPaint);
    }

    void clear() {
        mPaint.setShader(null);
        mShader = null;
        mVersion = 0;
    }

    private void load(AssetManager assets, int version) {
        final Bitmap photo = decode(assets, "mz_stereo_main_v" + version + ".webp");
        Bitmap depth = decode(assets, "mz_stereo_depth_v" + version + ".png");
        if (depth.getWidth() < photo.getWidth()) {
            final Bitmap scaled = Bitmap.createScaledBitmap(
                    depth, photo.getWidth(), photo.getHeight(), true);
            if (scaled != depth) depth.recycle();
            depth = scaled;
        }
        final RuntimeShader shader = new RuntimeShader(SHADER);
        shader.setInputShader("photo", bitmapShader(photo));
        shader.setInputBuffer("depth", bitmapShader(depth));
        shader.setFloatUniform("photoSize", photo.getWidth(), photo.getHeight());
        shader.setFloatUniform("depthSize", depth.getWidth(), depth.getHeight());
        mShader = shader;
        mVersion = version;
        mWidth = photo.getWidth();
        mHeight = photo.getHeight();
    }

    private static BitmapShader bitmapShader(Bitmap bitmap) {
        final BitmapShader shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP,
                Shader.TileMode.CLAMP);
        shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        return shader;
    }

    private static Bitmap decode(AssetManager assets, String name) {
        try (InputStream input = assets.open(ASSET_PATH + name)) {
            final BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            final Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
            if (bitmap != null) return bitmap;
            throw new IllegalStateException("Invalid stereo image: " + name);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load stereo image: " + name, e);
        }
    }

    private static float clampTilt(float value) {
        return Math.max(-1f, Math.min(1f, value));
    }
}
