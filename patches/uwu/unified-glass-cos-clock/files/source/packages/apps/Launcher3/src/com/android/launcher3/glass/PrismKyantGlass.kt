// SPDX-License-Identifier: Apache-2.0
/*
 * Optical kernel derived from Kyant0's AndroidLiquidGlass:
 *     https://github.com/Kyant0/AndroidLiquidGlass
 *     Copyright 2025 Kyant — Licensed under the Apache License, Version 2.0
 */
package com.android.launcher3.glass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewOutlineProvider
import java.io.File
import java.util.WeakHashMap
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import org.json.JSONObject

/**
 * Unified Kyant0 liquid-glass renderer for Launcher3 surfaces (QSB search bar, Recents dock),
 * controlled exclusively by Prism (`/data/system/prism/active/glass.json`).
 */
object PrismKyantGlass {
    private const val TAG = "PrismKyantGlass"
    private const val ACTION_THEME_CHANGED = "org.prismengine.action.THEME_CHANGED"
    private val PATHS = arrayOf(
        "/data/system/prism/active/glass.json",
        "/data/system/prism/active/system/glass.json",
    )
    private const val CHECK_INTERVAL_MS = 500L

    enum class Scope {
        LAUNCHER_SEARCH,
        RECENTS_DOCK,
    }

    data class Optics(
        val refraction: Float = 0.36f,
        val refractionHeightDp: Float = 24f,
        val depthEffect: Float = 0.28f,
        val blurRadiusDp: Float = 12f,
        val edgeHighlight: Float = 0.34f,
        val chromatic: Float = 0.08f,
        val saturation: Float = 1.18f,
        val lightAngleDeg: Float = 235f,
        val cornerRadiusDp: Float = 28f,
        val tint: Int? = null,
    )

    private data class ParsedConfig(
        val enabled: Boolean,
        val base: Optics,
        val launcherSearch: Boolean,
        val recentsDock: Boolean,
        val searchOptics: Optics,
        val dockOptics: Optics,
    )

    private data class Binding(
        val scope: Scope,
        val cornerRadiusPx: Float,
        val fallbackApplier: (() -> Unit)?,
        val layoutListener: View.OnLayoutChangeListener,
        val attachListener: View.OnAttachStateChangeListener,
    )

    @Volatile private var lastCheckMs = 0L
    @Volatile private var lastModified = -1L
    @Volatile private var cached: ParsedConfig? = null
    @Volatile private var receiverRegistered = false
    private val bindings = WeakHashMap<View, Binding>()

    private val SHADER = """
        uniform shader content;
        uniform float4 geometry;
        uniform float4 optics;
        uniform float4 lightSat;
        uniform float4 tintColor;

        float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
            float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
            float outside = length(max(cornerCoord, 0.0)) - radius;
            float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
            return outside + inside;
        }

        float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
            float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
            if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
                return sign(coord) * normalize(max(cornerCoord, 0.0));
            } else {
                float gradX = step(cornerCoord.y, cornerCoord.x);
                return sign(coord) * float2(gradX, 1.0 - gradX);
            }
        }

        float circleMap(float x) {
            float c = clamp(x, 0.0, 0.9995);
            return 1.0 - sqrt(1.0 - c * c);
        }

        half4 main(float2 coord) {
            float2 size = geometry.xy;
            float2 halfSize = max(size * 0.5, float2(1.0));
            float radius = min(geometry.z, min(halfSize.x, halfSize.y));
            float refractionHeight = max(geometry.w, 4.0);
            float refractionAmount = optics.x;
            float depthEffect = optics.y;
            float edgeHighlight = optics.z;
            float chromatic = optics.w;
            float2 lightDir = normalize(lightSat.xy);
            float saturation = lightSat.z;

            float2 centeredCoord = coord - halfSize;
            float sd = sdRoundedRect(centeredCoord, halfSize, radius);
            if (sd > 1.5) return half4(0.0);
            float insideDist = max(-sd, 0.0);

            float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
            float2 sdGrad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
            float centerLen = length(centeredCoord);
            float2 radial = centerLen > 0.001 ? (centeredCoord / centerLen) : float2(0.0, -1.0);
            float2 grad = normalize(sdGrad + depthEffect * radial);

            float rimT = clamp(1.0 - insideDist / refractionHeight, 0.0, 1.0);
            float rimBend = circleMap(rimT) * refractionAmount;
            float interiorBend = (centerLen / max(length(halfSize), 1.0)) * refractionAmount * 0.14;
            float totalDisp = rimBend + interiorBend;
            float2 refractedCoord = clamp(coord - totalDisp * grad, float2(0.0), size - float2(1.0));

            half4 color;
            if (chromatic > 0.002 && totalDisp > 0.25) {
                float diag = abs((centeredCoord.x * centeredCoord.y) / max(halfSize.x * halfSize.y, 1.0));
                float dispScale = chromatic * (0.45 + 0.85 * diag) * rimT;
                float2 disp = totalDisp * grad * dispScale;

                color = half4(0.0);
                half4 red    = content.eval(clamp(refractedCoord + disp, float2(0.0), size - float2(1.0)));
                half4 orange = content.eval(clamp(refractedCoord + disp * 0.6667, float2(0.0), size - float2(1.0)));
                half4 yellow = content.eval(clamp(refractedCoord + disp * 0.3333, float2(0.0), size - float2(1.0)));
                half4 green  = content.eval(refractedCoord);
                half4 cyan   = content.eval(clamp(refractedCoord - disp * 0.3333, float2(0.0), size - float2(1.0)));
                half4 blue   = content.eval(clamp(refractedCoord - disp * 0.6667, float2(0.0), size - float2(1.0)));
                half4 purple = content.eval(clamp(refractedCoord - disp, float2(0.0), size - float2(1.0)));

                color.r = (red.r + orange.r + yellow.r) / half(3.5) + purple.r / half(7.0);
                color.g = orange.g / half(7.0) + (yellow.g + green.g + cyan.g) / half(3.5);
                color.b = (cyan.b + blue.b + purple.b) / half(3.0);
                color.a = half(1.0);
            } else {
                color = content.eval(refractedCoord);
            }

            half lum = dot(color.rgb, half3(0.2126, 0.7152, 0.0722));
            color.rgb = clamp(mix(half3(lum), color.rgb, half(saturation)), half3(0.0), half3(1.0));
            color.rgb = mix(color.rgb, tintColor.rgb, half(tintColor.a));

            float facing = max(dot(sdGrad, lightDir), 0.0);
            float opposite = max(dot(sdGrad, -lightDir), 0.0);
            float directional = pow(facing, 1.8) + 0.28 * pow(opposite, 2.4);
            float innerHairline = 1.0 - smoothstep(0.0, 2.0, insideDist);
            float softRim = pow(rimT, 3.0);
            float spec = edgeHighlight * (innerHairline * (0.55 + 0.95 * directional) + softRim * 0.35 * directional);
            color.rgb = clamp(color.rgb + half3(spec, spec, spec), half3(0.0), half3(1.0));

            float alpha = 1.0 - smoothstep(-1.0, 0.5, sd);
            return half4(color.rgb * half(alpha), half(alpha));
        }
    """.trimIndent()

    @JvmStatic
    fun isEnabled(scope: Scope): Boolean = opticsFor(scope) != null

    private fun opticsFor(scope: Scope): Optics? {
        val cfg = loadConfig() ?: return null
        if (!cfg.enabled) return null
        return when (scope) {
            Scope.LAUNCHER_SEARCH -> if (cfg.launcherSearch) cfg.searchOptics else null
            Scope.RECENTS_DOCK -> if (cfg.recentsDock) cfg.dockOptics else null
        }
    }

    @JvmStatic
    @JvmOverloads
    fun apply(
        view: View,
        scope: Scope,
        cornerRadiusPx: Float = -1f,
        onDisabledFallback: Runnable? = null,
    ): Boolean {
        ensureReceiver(view.context.applicationContext)
        detach(view)
        val optics = opticsFor(scope)
        if (optics == null) {
            onDisabledFallback?.run()
            return false
        }
        val layoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            applyEffectNow(v, scope, cornerRadiusPx)
        }
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                applyEffectNow(v, scope, cornerRadiusPx)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.setBackdropRenderEffect(null)
            }
        }
        bindings[view] = Binding(
            scope = scope,
            cornerRadiusPx = cornerRadiusPx,
            fallbackApplier = onDisabledFallback?.let { r -> { r.run() } },
            layoutListener = layoutListener,
            attachListener = attachListener,
        )
        view.addOnLayoutChangeListener(layoutListener)
        view.addOnAttachStateChangeListener(attachListener)
        return applyEffectNow(view, scope, cornerRadiusPx)
    }

    @JvmStatic
    fun detach(view: View) {
        bindings.remove(view)?.let { old ->
            view.removeOnLayoutChangeListener(old.layoutListener)
            view.removeOnAttachStateChangeListener(old.attachListener)
        }
        view.setBackdropRenderEffect(null)
    }

    private fun applyEffectNow(view: View, scope: Scope, cornerRadiusPx: Float): Boolean {
        val optics = opticsFor(scope)
        if (optics == null) {
            view.setBackdropRenderEffect(null)
            bindings[view]?.fallbackApplier?.invoke()
            return false
        }
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        val density = view.resources.displayMetrics.density
        val resolvedRadius = if (cornerRadiusPx >= 0f) {
            min(cornerRadiusPx, min(w, h) / 2f)
        } else {
            min(w, h) / 2f
        }
        view.clipToOutline = true
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                val r = if (cornerRadiusPx >= 0f) {
                    min(cornerRadiusPx, min(v.width, v.height) / 2f)
                } else {
                    min(v.width, v.height) / 2f
                }
                outline.setRoundRect(0, 0, v.width, v.height, r)
            }
        }
        if (w <= 0f || h <= 0f) return true
        return runCatching {
            val shader = RuntimeShader(SHADER)
            val minDim = min(w, h)
            val refractionHeight = (optics.refractionHeightDp * density).coerceIn(6f * density, minDim * 0.45f)
            val refractionAmount = (24f * density * optics.refraction).coerceIn(0f, 36f * density)
            val angleRad = Math.toRadians(optics.lightAngleDeg.toDouble())
            val lightX = cos(angleRad).toFloat()
            val lightY = sin(angleRad).toFloat()
            val tint = optics.tint
            val tintAlpha = if (tint == null) 0.08f else (Color.alpha(tint) / 255f).coerceIn(0f, 0.45f)
            val tintR = if (tint == null) 1f else Color.red(tint) / 255f
            val tintG = if (tint == null) 1f else Color.green(tint) / 255f
            val tintB = if (tint == null) 1f else Color.blue(tint) / 255f

            shader.setFloatUniform("geometry", w, h, resolvedRadius, refractionHeight)
            shader.setFloatUniform(
                "optics",
                refractionAmount,
                optics.depthEffect,
                optics.edgeHighlight,
                optics.chromatic.coerceIn(0f, 0.35f),
            )
            shader.setFloatUniform("lightSat", lightX, lightY, optics.saturation, 1f)
            shader.setFloatUniform("tintColor", tintR, tintG, tintB, tintAlpha)

            var effect = RenderEffect.createRuntimeShaderEffect(shader, "content")
            val blurPx = (optics.blurRadiusDp * density).coerceIn(0f, 96f)
            if (blurPx > 0.5f) {
                effect = RenderEffect.createChainEffect(
                    effect,
                    RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP),
                )
            }
            view.setBackdropRenderEffect(effect)
            view.invalidateOutline()
            true
        }.getOrElse {
            Log.w(TAG, "Kyant0 backdrop effect failed on ${view.javaClass.simpleName}", it)
            view.setBackdropRenderEffect(null)
            bindings[view]?.fallbackApplier?.invoke()
            false
        }
    }

    private fun ensureReceiver(appContext: Context) {
        if (receiverRegistered) return
        synchronized(this) {
            if (receiverRegistered) return
            runCatching {
                appContext.registerReceiver(
                    object : BroadcastReceiver() {
                        override fun onReceive(context: Context?, intent: Intent?) {
                            lastCheckMs = 0L
                            lastModified = -1L
                            loadConfig()
                            bindings.entries.toList().forEach { (view, binding) ->
                                view.post { applyEffectNow(view, binding.scope, binding.cornerRadiusPx) }
                            }
                        }
                    },
                    IntentFilter(ACTION_THEME_CHANGED),
                    Context.RECEIVER_EXPORTED,
                )
                receiverRegistered = true
            }
        }
    }

    private fun loadConfig(): ParsedConfig? {
        val now = SystemClock.uptimeMillis()
        if (now - lastCheckMs < CHECK_INTERVAL_MS && lastModified != -1L) return cached
        lastCheckMs = now
        val file = PATHS.map(::File).firstOrNull { it.isFile }
        if (file == null) {
            cached = null
            lastModified = 0L
            return null
        }
        val mtime = file.lastModified()
        if (mtime == lastModified) return cached
        cached = runCatching {
            val json = JSONObject(file.readText())
            val base = parseOptics(json, Optics())
            ParsedConfig(
                enabled = json.optBoolean("enabled", true),
                base = base,
                launcherSearch = json.optBoolean("launcherSearch", true),
                recentsDock = json.optBoolean("recentsDock", true),
                searchOptics = parseOptics(json.optJSONObject("launcherSearchOverride"), base),
                dockOptics = parseOptics(json.optJSONObject("recentsDockOverride"), base),
            )
        }.onFailure {
            Log.w(TAG, "Invalid glass.json in Launcher3", it)
        }.getOrNull()
        lastModified = mtime
        return cached
    }

    private fun parseOptics(json: JSONObject?, fallback: Optics): Optics {
        if (json == null) return fallback
        fun f(key: String, def: Float, lo: Float, hi: Float) =
            if (json.has(key) && !json.isNull(key)) json.optDouble(key, def.toDouble()).toFloat().coerceIn(lo, hi)
            else def
        val tint = if (json.has("tint") && !json.isNull("tint")) {
            val raw = json.optString("tint", "").trim()
            if (raw.isEmpty()) fallback.tint else runCatching { Color.parseColor(raw) }.getOrNull()
        } else {
            fallback.tint
        }
        return Optics(
            refraction = f("refraction", fallback.refraction, 0f, 1f),
            refractionHeightDp = f("refractionHeightDp", fallback.refractionHeightDp, 4f, 64f),
            depthEffect = f("depthEffect", fallback.depthEffect, 0f, 1f),
            blurRadiusDp = f("blurRadiusDp", fallback.blurRadiusDp, 0f, 48f),
            edgeHighlight = f("edgeHighlight", fallback.edgeHighlight, 0f, 1f),
            chromatic = f("chromatic", fallback.chromatic, 0f, 0.5f),
            saturation = f("saturation", fallback.saturation, 0.5f, 2f),
            lightAngleDeg = f("lightAngleDeg", fallback.lightAngleDeg, 0f, 360f),
            cornerRadiusDp = f("cornerRadiusDp", fallback.cornerRadiusDp, 0f, 48f),
            tint = tint,
        )
    }
}
