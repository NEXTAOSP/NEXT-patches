package org.aliveclean;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** MD3E desktop motion controls for all original Xiaomi wallpaper players. */
public final class XiaomiDesktopSettingsActivity extends Activity {
    private Md3eTheme theme;
    private PrismThemeClient.Watcher prismWatcher;
    private int amplitude, responsiveness;
    private final SeekBar[] sliders = new SeekBar[2];
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService saves = Executors.newSingleThreadExecutor();
    private boolean saveQueued;
    private final Runnable pendingSave = () -> {
        saveQueued = false;
        persist();
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            theme = new Md3eTheme(this);
            prismWatcher = new PrismThemeClient.Watcher(this, theme.pack.fingerprint);
            Bundle current = XiaomiState.call(this, "motionRead", null);
            amplitude = current.getInt("amplitude");
            responsiveness = current.getInt("responsiveness");

            LinearLayout screen = Md3eWidgets.createScreen(
                    this, theme, "小米桌面动效", true, 0, null, null);
            LinearLayout content = new LinearLayout(this);
            ScrollView scroll = Md3eWidgets.createScrollContainer(this, theme, content);
            screen.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            // Info banner card
            LinearLayout infoCard = new LinearLayout(this);
            infoCard.setOrientation(LinearLayout.VERTICAL);
            infoCard.setBackground(theme.rounded(theme.secondaryContainer, theme.cornerOuterDp));
            infoCard.setPadding(theme.dp(18), theme.dp(16), theme.dp(18), theme.dp(16));
            TextView infoTitle = new TextView(this);
            infoTitle.setText(theme.text("小米超级壁纸", "Title"));
            infoTitle.setTextSize(16f);
            infoTitle.setTypeface(theme.headingTypeface());
            infoTitle.setTextColor(theme.onSecondaryContainer);
            infoCard.addView(infoTitle);
            TextView infoBody = new TextView(this);
            infoBody.setText("设置适用于全部小米超级壁纸，保存后立即生效。0 为小米默认效果。");
            infoBody.setTextSize(13.5f);
            infoBody.setTypeface(theme.bodyTypeface(false));
            infoBody.setTextColor(Md3eTheme.withAlpha(theme.onSecondaryContainer, 0xcc));
            LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bodyLp.topMargin = theme.dp(4);
            infoCard.addView(infoBody, bodyLp);
            LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            infoLp.topMargin = theme.dp(6);
            content.addView(infoCard, infoLp);

            content.addView(Md3eWidgets.sectionHeader(this, theme, "滑动参数"));
            sliderCard(content, 0, Md3eWidgets.POS_TOP, "桌面滑动幅度", "−100 静止 · 0 默认 · +100 放大", amplitude);
            sliderCard(content, 1, Md3eWidgets.POS_BOTTOM, "桌面滑动跟手度", "−100 延后 · 0 默认 · +100 即时跟手", responsiveness);

            TextView restore = Md3eWidgets.pillButton(this, theme, "恢复小米默认", false, v -> {
                amplitude = responsiveness = 0;
                sliders[0].setProgress(100);
                sliders[1].setProgress(100);
                save();
            });
            LinearLayout.LayoutParams restoreLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            restoreLp.topMargin = theme.dp(20);
            content.addView(restore, restoreLp);
        } catch (Exception error) {
            SettingsScreen.fail(this, error);
        }
    }

    private void sliderCard(LinearLayout panel, int index, int position, String title, String hint, int value) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(theme.dp(18), theme.dp(16), theme.dp(18), theme.dp(16));
        card.setBackground(theme.rippleGroupItem(theme.cardColor(), position));
        panel.addView(card, Md3eWidgets.groupItemParams(theme, position == Md3eWidgets.POS_BOTTOM));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = new TextView(this);
        label.setText(theme.text(title, "Title"));
        label.setTextSize(16f);
        label.setTypeface(theme.bodyTypeface(true));
        label.setTextColor(theme.onSurface);
        header.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = new TextView(this);
        badge.setText(signed(value));
        badge.setTextSize(13f);
        badge.setTypeface(theme.bodyTypeface(true));
        badge.setTextColor(theme.onPrimaryContainer);
        badge.setBackground(theme.rounded(theme.primaryContainer, theme.cornerPillDp));
        badge.setPadding(theme.dp(12), theme.dp(4), theme.dp(12), theme.dp(4));
        header.addView(badge);
        card.addView(header);

        SeekBar slider = sliders[index] = new SeekBar(this);
        slider.setMax(200);
        slider.setProgress(value + 100);
        slider.setContentDescription(title);
        Md3eWidgets.styleSeekBar(slider, theme);
        LinearLayout.LayoutParams sliderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(48));
        sliderLp.topMargin = theme.dp(6);
        card.addView(slider, sliderLp);

        TextView hintTv = new TextView(this);
        hintTv.setText(hint);
        hintTv.setTextSize(12.5f);
        hintTv.setTextColor(theme.onSurfaceVariant);
        card.addView(hintTv);

        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                int next = progress - 100;
                badge.setText(signed(next));
                if (index == 0) amplitude = next;
                else responsiveness = next;
                if (user) save();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) { flush(); }
        });
    }

    private void save() {
        if (!saveQueued) {
            saveQueued = true;
            main.postDelayed(pendingSave, 40);
        }
    }

    private void flush() {
        if (saveQueued) {
            main.removeCallbacks(pendingSave);
            saveQueued = false;
            persist();
        }
    }

    private void persist() {
        Bundle b = new Bundle();
        b.putInt("amplitude", amplitude);
        b.putInt("responsiveness", responsiveness);
        Context app = getApplicationContext();
        saves.execute(() -> {
            try {
                XiaomiState.call(app, "motionSave", b);
            } catch (RuntimeException error) {
                main.post(() -> {
                    if (!isDestroyed()) {
                        Toast.makeText(this, "桌面设置保存失败", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    @Override protected void onPause() {
        flush();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (prismWatcher != null) prismWatcher.close();
        flush();
        saves.shutdown();
        super.onDestroy();
    }

    private static String signed(int value) {
        return value > 0 ? "+" + value : String.valueOf(value);
    }
}
