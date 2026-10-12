/*
 * AuroraOS stub: companion to LyricViewController when AviumUI util class is absent.
 */
package com.android.systemui.util;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextView;

/** Minimal lyric text view placeholder. */
public class LyricTextView extends TextView {
    public LyricTextView(Context context) {
        super(context);
    }

    public LyricTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public LyricTextView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }
}
