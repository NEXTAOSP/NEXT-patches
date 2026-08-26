/*
 * Copyright (C) 2024-2025 crDroid Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.android.systemui.biometrics

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.util.Log
import com.android.systemui.res.R

/**
 * Draws udfps fingerprint if sensor isn't illuminating.
 */
class UdfpsFpIconDrawable(private val appContext: Context) : UdfpsIconDrawable(appContext) {

    companion object {
        private const val TAG = "UdfpsFpIconDrawable"
    }

    override fun draw(canvas: Canvas) {
        try {
            val udfpsDrawable = getUdfpsDrawable() ?: return
            if (udfpsDrawable is BitmapDrawable) {
                val bitmap = udfpsDrawable.bitmap
                if (bitmap == null || bitmap.isRecycled) {
                    Log.w(TAG, "Skipping draw - bitmap is null or recycled")
                    return
                }
            }

            // PlasmaOS: only shrink Lunaris prebuilt pack icons (often oversized assets).
            // Custom / third-party icons use full sensor bounds (scale 1.0).
            val scale = getLockIconDrawScale()
            if (scale >= 0.99f) {
                udfpsDrawable.setBounds(bounds)
                udfpsDrawable.draw(canvas)
                return
            }

            val insetX = ((1f - scale) * bounds.width() / 2f).toInt()
            val insetY = ((1f - scale) * bounds.height() / 2f).toInt()
            udfpsDrawable.setBounds(
                bounds.left + insetX,
                bounds.top + insetY,
                bounds.right - insetX,
                bounds.bottom - insetY,
            )
            udfpsDrawable.draw(canvas)
        } catch (e: Exception) {
            Log.e(TAG, "Error drawing UDFPS icon: ${e.message}", e)
        }
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
