/*
 * Copyright (C) 2023-2024 the risingOS Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.systemui.statusbar.policy

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout

import com.android.systemui.res.R

class CustomClockViewStub @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val settingsObserver: ContentObserver
    private var currentClockView: View? = null
    private var clockStyle = 0

    init {
        clipChildren = false
        clipToPadding = false
        settingsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                updateLayout()
            }
        }
        updateLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // MotionLayout passes a fixed header row height; measure children at natural size
        // so large custom clock text is not vertically squashed.
        val childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val childWidthSpec = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            widthMeasureSpec
        } else {
            MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.AT_MOST)
        }
        currentClockView?.measure(childWidthSpec, childHeightSpec)

        val childWidth = currentClockView?.measuredWidth ?: 0
        val childHeight = currentClockView?.measuredHeight ?: 0
        val width = resolveSize(childWidth + paddingLeft + paddingRight, widthMeasureSpec)
        val naturalHeight = childHeight + paddingTop + paddingBottom
        // Prefer natural child height so custom clocks are not clipped to the status bar row.
        val height = if (naturalHeight > 0) {
            naturalHeight
        } else {
            resolveSize(0, heightMeasureSpec)
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val child = currentClockView ?: return
        val childWidth = child.measuredWidth
        val childHeight = child.measuredHeight
        child.layout(
            paddingLeft,
            paddingTop,
            paddingLeft + childWidth,
            paddingTop + childHeight,
        )
    }

    private fun updateLayout() {
        clockStyle = Settings.System.getIntForUser(
            context.contentResolver, "qs_header_clock_style", 0, UserHandle.USER_CURRENT
        )
        currentClockView?.let {
            removeView(it)
            currentClockView = null
        }
        val layoutResId = when (clockStyle) {
            1 -> R.layout.qs_header_clock_chip
            2 -> R.layout.qs_header_clock_oos
            3 -> R.layout.qs_header_clock_analog
            else -> R.layout.qs_header_clock_simple
        }
        if (clockStyle != 0) {
            currentClockView = LayoutInflater.from(context).inflate(layoutResId, this, false)
            addView(currentClockView)
        }
        visibility = if (clockStyle == 0) View.GONE else View.VISIBLE
        currentClockView?.visibility = if (clockStyle == 0) View.GONE else View.VISIBLE
        requestLayout()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor("qs_header_clock_style"),
            false,
            settingsObserver
        )
        updateLayout()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        context.contentResolver.unregisterContentObserver(settingsObserver)
    }
}
