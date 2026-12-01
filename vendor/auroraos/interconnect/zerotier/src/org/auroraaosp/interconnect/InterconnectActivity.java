// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.Activity;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Native Settings-style headers, categories and action rows. */
public abstract class InterconnectActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getActionBar() != null && !(this instanceof NetworkActivity)) {
            getActionBar().setDisplayHomeAsUpEnabled(true);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    final LinearLayout column() {
        final LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    final void showPage(LinearLayout content) {
        content.setPaddingRelative(dp(16), dp(8), dp(16), dp(24));
        final ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        scroll.addView(content);
        setContentView(scroll);
    }

    final LinearLayout section(LinearLayout parent, int label) {
        final TextView heading = new TextView(this);
        heading.setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Small);
        final TypedValue accent = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.colorAccent, accent, true)) {
            if (accent.resourceId != 0) {
                heading.setTextColor(getColorStateList(accent.resourceId));
            } else if (accent.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && accent.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                heading.setTextColor(accent.data);
            }
        }
        heading.setText(label);
        heading.setAccessibilityHeading(true);
        heading.setPaddingRelative(dp(12), dp(20), dp(12), dp(8));
        parent.addView(heading);
        final LinearLayout group = column();
        parent.addView(group);
        return group;
    }

    final void styleButton(Button button) {
        button.setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Medium);
        button.setAllCaps(false);
        button.setMinHeight(dp(56));
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        final TypedValue rowBackground = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground,
                rowBackground, true) && rowBackground.resourceId != 0) {
            button.setBackgroundResource(rowBackground.resourceId);
            button.setBackgroundTintList(null);
        }
    }

    final void statusText(TextView status) {
        status.setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Small);
        status.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }
}
