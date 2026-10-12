/*
 * AuroraOS stub: AviumUI LyricViewController when upstream tree lacks the class.
 * Full lyric UI lives in AviumLyricBarCore; SystemUI only needs this hook surface.
 */
package com.android.systemui.statusbar.phone;

import android.content.Context;
import android.view.View;

/** Minimal lyric status-bar controller used by HeadsUp / CollapsedStatusBar hooks. */
public class LyricViewController {
    private final Context mContext;
    private final View mStatusBar;
    private View mLyricView;
    private boolean mLyricStarted;

    public LyricViewController(Context context, View statusBar) {
        mContext = context;
        mStatusBar = statusBar;
        // Optional layout id from Avium status_bar_lyric; may be absent on Voltage.
        if (statusBar != null) {
            mLyricView = statusBar.findViewWithTag("status_bar_lyric");
        }
    }

    public View getView() {
        return mLyricView;
    }

    public boolean isLyricStarted() {
        return mLyricStarted;
    }

    public void setLyricStarted(boolean started) {
        mLyricStarted = started;
    }

    public void showLyricView(boolean animate) {
        if (mLyricView != null) {
            mLyricView.setVisibility(View.VISIBLE);
        }
    }

    public void hideLyricView(boolean animate) {
        if (mLyricView != null) {
            mLyricView.setVisibility(View.GONE);
        }
    }

    protected Context getContext() {
        return mContext;
    }

    protected View getStatusBar() {
        return mStatusBar;
    }
}
