/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.avium.launcher.anim;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.view.View;

import com.android.launcher3.Launcher;
import com.android.launcher3.Workspace;
import com.android.launcher3.uioverrides.QuickstepLauncher;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

public class WorkspaceAnimator {

    private static final float BLUR_RADIUS = 60f;
    private static final float WALLPAPER_DEPTH = 0.7f;
    private static final float WORKSPACE_SCALE = 0.92f;
    private static final int ANIM_DURATION = 200;

    private final Launcher mLauncher;
    private ValueAnimator mAnimator;

    public WorkspaceAnimator(Launcher launcher) {
        mLauncher = launcher;
    }

    public void animate(boolean show, Runnable onEnd) {
        animate(show, onEnd, true);
    }

    public void animateBlur(boolean show, Runnable onEnd) {
        animate(show, onEnd, false);
    }

    private void animate(boolean show, Runnable onEnd, boolean scaleWorkspace) {
        Workspace<?> workspace = mLauncher.getWorkspace();
        if (workspace == null) return;

        if (mAnimator != null && mAnimator.isRunning()) {
            mAnimator.cancel();
        }

        float targetScale = show ? WORKSPACE_SCALE : 1f;
        float startScale = workspace.getScaleX();
        float targetDepth = show ? WALLPAPER_DEPTH : 0f;

        mAnimator = ValueAnimator.ofFloat(0f, 1f);
        mAnimator.setDuration(ANIM_DURATION);
        mAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        mAnimator.addUpdateListener(anim -> {
            float fraction = anim.getAnimatedFraction();
            if (scaleWorkspace) {
                float scale = startScale + (targetScale - startScale) * fraction;
                workspace.setScaleX(scale);
                workspace.setScaleY(scale);
            }

            float depth = show ? (targetDepth * fraction) : (WALLPAPER_DEPTH * (1f - fraction));
            setWallpaperDepth(depth);

            float blurRadius = show ? (BLUR_RADIUS * fraction) : (BLUR_RADIUS * (1f - fraction));
            applyBlur(blurRadius);
        });

        mAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!show) {
                    applyBlur(0f);
                    setWallpaperDepth(0f);
                }
                if (onEnd != null) {
                    onEnd.run();
                }
            }
        });

        mAnimator.start();
    }

    public void cancel() {
        if (mAnimator != null && mAnimator.isRunning()) {
            mAnimator.cancel();
        }
    }

    private void setWallpaperDepth(float depth) {
        // Voltage: LauncherDepthController.stateDepth; Rising/Axion: DepthController.stateDepth
        if (!(mLauncher instanceof QuickstepLauncher)) {
            return;
        }
        Object depthController = ((QuickstepLauncher) mLauncher).getDepthController();
        if (depthController == null) {
            return;
        }
        try {
            Field stateDepthField = null;
            Class<?> cls = depthController.getClass();
            while (cls != null && stateDepthField == null) {
                try {
                    stateDepthField = cls.getDeclaredField("stateDepth");
                } catch (NoSuchFieldException e) {
                    cls = cls.getSuperclass();
                }
            }
            if (stateDepthField == null) {
                return;
            }
            stateDepthField.setAccessible(true);
            Object stateDepth = stateDepthField.get(depthController);
            if (stateDepth == null) {
                return;
            }
            Method setValue = stateDepth.getClass().getMethod("setValue", float.class);
            setValue.invoke(stateDepth, depth);
        } catch (ReflectiveOperationException ignored) {
            // Depth API unavailable on this launcher build
        }
    }

    @SuppressWarnings("unchecked")
    private List<View> depthBlurTargets() {
        // Voltage Launcher exposes getDepthBlurTargets(); Rising/Axion may not.
        try {
            Method m = mLauncher.getClass().getMethod("getDepthBlurTargets");
            Object result = m.invoke(mLauncher);
            if (result instanceof List) {
                return (List<View>) result;
            }
        } catch (ReflectiveOperationException ignored) {
            // Axion/Rising: no blur targets API
        }
        return Collections.emptyList();
    }

    private void applyBlur(float blurRadius) {
        List<View> blurTargets = depthBlurTargets();
        if (blurTargets == null || blurTargets.isEmpty()) return;

        RenderEffect blurEffect = blurRadius > 0
                ? RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP)
                : null;

        for (View target : blurTargets) {
            if (target != null) {
                target.setRenderEffect(blurEffect);
            }
        }
    }
}
