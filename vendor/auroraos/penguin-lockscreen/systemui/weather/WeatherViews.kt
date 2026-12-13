// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.weather

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import android.widget.TextView

/**
 * Placeholder weather views used by the PenguinOS clock layouts.
 *
 * The real PenguinOS weather needs OmniJawsClient and a weather provider. Keeping these views
 * inert lets the clock layouts inflate on builds without OmniJaws instead of crashing SystemUI.
 */
class WeatherImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
    @Suppress("UNUSED_PARAMETER") isCustomClock: Boolean = true,
) : ImageView(context, attrs, defStyle) {
    init { visibility = View.GONE }
}

class WeatherTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
    @Suppress("UNUSED_PARAMETER") isCustomClock: Boolean = true,
) : TextView(context, attrs, defStyle) {
    init { visibility = View.GONE }
}
