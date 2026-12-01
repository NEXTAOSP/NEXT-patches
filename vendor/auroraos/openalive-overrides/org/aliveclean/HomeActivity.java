package org.aliveclean;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * PrismEngine-powered Wallpaper & Style hub for OpenAlive.
 * Uses Axion MD3 Expressive by default and dynamically adapts to any active .prism pack.
 */
public final class HomeActivity extends Activity {
    private Md3eTheme theme;
    private PrismThemeClient.Watcher prismWatcher;
    private HomeActivationStatus activation;
    private Switch aodClockSwitch;
    private boolean updatingAodClockSwitch;
    private final ArrayList<HomeScenePreview> previews = new ArrayList<>();
    private int previewLoad;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (!getSharedPreferences("native_clock_startup", 0).getBoolean("allowed", false)) {
            new Thread(() -> {
                try {
                    RootBridge.allowClockStartup(this);
                    getSharedPreferences("native_clock_startup", 0).edit().putBoolean("allowed", true).apply();
                } catch (Exception failure) {
                    android.util.Log.w("OpenAliveClock", "Clock startup setup unavailable", failure);
                }
            }, "OpenAliveClockStartup").start();
        }
        try {
            theme = new Md3eTheme(this);
            prismWatcher = new PrismThemeClient.Watcher(this, theme.pack.fingerprint);
            boolean launchedFromTask = !isTaskRoot();
            LinearLayout screen = Md3eWidgets.createScreen(
                    this,
                    theme,
                    "壁纸与个性化",
                    launchedFromTask,
                    Md3eIcons.TUNE,
                    "小米桌面动效",
                    v -> startActivity(new Intent(this, XiaomiDesktopSettingsActivity.class)));

            LinearLayout content = new LinearLayout(this);
            ScrollView scroll = Md3eWidgets.createScrollContainer(this, theme, content);
            screen.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            // System bridge & permission status pills
            activation = new HomeActivationStatus(this, theme, content);

            // Hero 3-state live wallpaper previews (AOD / Lock / Home)
            content.addView(buildPreviewShowcase());

            // Section 1: Wallpaper Libraries (adapts between MD3E grouped cards / Metro tile grid / list)
            content.addView(Md3eWidgets.sectionHeader(this, theme, "壁纸库"));
            Md3eWidgets.addCollection(this, theme, content, Arrays.asList(
                    new Md3eWidgets.ItemSpec(Md3eIcons.SPARKLES, theme.primaryContainer, theme.onPrimaryContainer,
                            "动态壁纸", "魅族星际、渐变与视频动态壁纸",
                            v -> startActivity(new Intent(this, DynamicLibraryActivity.class))),
                    new Md3eWidgets.ItemSpec(Md3eIcons.FRAME, theme.secondaryContainer, theme.onSecondaryContainer,
                            "Alive 壁纸", "三段式相框、立体深度与自选照片裁切",
                            v -> openEditor(1, true)),
                    new Md3eWidgets.ItemSpec(Md3eIcons.LAYERS, theme.tertiaryContainer, theme.onTertiaryContainer,
                            "Vivo Alive 壁纸", "液态折射、趣味光栅与闪卡编辑器",
                            v -> startActivity(new Intent(this, VivoLibraryActivity.class))),
                    new Md3eWidgets.ItemSpec(Md3eIcons.PLANET, theme.primaryContainer, theme.onPrimaryContainer,
                            "小米超级壁纸", "月球、雪山、几何、土星、地球与火星",
                            v -> startActivity(new Intent(this, XiaomiLibraryActivity.class)))
            ));

            // Section 2: Extensions & Motion
            content.addView(Md3eWidgets.sectionHeader(this, theme, "扩展与光效"));
            ArrayList<Md3eWidgets.ItemSpec> extras = new ArrayList<>();
            extras.add(new Md3eWidgets.ItemSpec(Md3eIcons.LIGHT_RING, theme.tertiaryContainer, theme.onTertiaryContainer,
                    "通知光效", "息屏呼吸光环、边缘光效与短暂亮屏",
                    v -> startActivity(new Intent(this, NotificationSettingsActivity.class))));
            extras.add(new Md3eWidgets.ItemSpec(Md3eIcons.TUNE, theme.secondaryContainer, theme.onSecondaryContainer,
                    "小米桌面动效", "调节桌面滑动幅度与跟手度",
                    v -> startActivity(new Intent(this, XiaomiDesktopSettingsActivity.class))));

            Intent themeLink = ThemeLinks.resolve(this, false);
            if (themeLink != null) {
                extras.add(new Md3eWidgets.ItemSpec(Md3eIcons.PALETTE, theme.primaryContainer, theme.onPrimaryContainer,
                        "主题", "打开系统主题商店",
                        v -> ThemeLinks.open(this, themeLink)));
            }
            Intent fontLink = ThemeLinks.resolve(this, true);
            if (fontLink != null) {
                extras.add(new Md3eWidgets.ItemSpec(Md3eIcons.FONT, theme.secondaryContainer, theme.onSecondaryContainer,
                        "字体", "打开系统字体设置",
                        v -> ThemeLinks.open(this, fontLink)));
            }

            if (theme.isTileGrid()) {
                LinearLayout.LayoutParams swRowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                swRowLp.bottomMargin = theme.dp(Math.max(6f, theme.gapDp));
                content.addView(buildAodClockSwitchRow(Md3eWidgets.POS_SINGLE), swRowLp);
                Md3eWidgets.addCollection(this, theme, content, extras);
            } else {
                int totalExtras = extras.size() + 1;
                content.addView(
                        buildAodClockSwitchRow(Md3eWidgets.groupPosition(0, totalExtras)),
                        Md3eWidgets.groupItemParams(theme, totalExtras == 1));
                for (int i = 0; i < extras.size(); i++) {
                    Md3eWidgets.ItemSpec s = extras.get(i);
                    int pos = Md3eWidgets.groupPosition(i + 1, totalExtras);
                    View row = Md3eWidgets.preferenceRow(
                            this, theme, pos, s.icon, s.iconBg, s.iconTint, s.title, s.subtitle, s.click);
                    content.addView(row, Md3eWidgets.groupItemParams(theme, i == extras.size() - 1));
                }
            }
        } catch (Exception error) {
            SettingsScreen.fail(this, error);
        }
    }

    private View buildPreviewShowcase() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(theme.rounded(theme.cardColor(), theme.cornerLargeDp));
        card.setPadding(theme.dp(14), theme.dp(14), theme.dp(14), theme.dp(14));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);

        String[] labels = {"息屏", "锁屏", "桌面"};
        int cardHeight = Math.round(getResources().getDisplayMetrics().widthPixels * 0.56f);
        cardHeight = Math.max(theme.dp(188), Math.min(theme.dp(248), cardHeight));

        for (int i = 0; i < 3; i++) {
            final int mode = i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setContentDescription(labels[i] + "预览");
            col.setClickable(true);
            col.setFocusable(true);
            Md3eWidgets.attachPressScale(col, 0.96f);

            FrameLayout previewFrame = new FrameLayout(this);
            previewFrame.setBackground(theme.roundedStroked(
                    theme.surfaceLowest,
                    theme.cornerPreviewDp,
                    1,
                    Md3eTheme.withAlpha(theme.outlineVariant, 0x88)));
            previewFrame.setPadding(theme.dp(2), theme.dp(2), theme.dp(2), theme.dp(2));

            HomeScenePreview preview = new HomeScenePreview(this, mode);
            previewFrame.addView(preview, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            previewFrame.setForeground(theme.rippleRounded(Color.TRANSPARENT, theme.cornerPreviewDp));
            previews.add(preview);

            col.addView(previewFrame, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, cardHeight));

            TextView pillLabel = new TextView(this);
            pillLabel.setText(theme.text(labels[i], "Badge"));
            pillLabel.setTextSize(12.5f);
            pillLabel.setTypeface(theme.bodyTypeface(true));
            pillLabel.setTextColor(theme.onSecondaryContainer);
            pillLabel.setGravity(Gravity.CENTER);
            pillLabel.setBackground(theme.rounded(theme.secondaryContainer, theme.cornerPillDp));
            pillLabel.setPadding(theme.dp(14), theme.dp(4), theme.dp(14), theme.dp(4));
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lblLp.topMargin = theme.dp(10);
            col.addView(pillLabel, lblLp);

            col.setOnClickListener(v -> {
                if (!preview.openXiaomi()) openEditor(mode, false);
            });

            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) colLp.setMarginStart(theme.dp(10));
            row.addView(col, colLp);
        }

        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private void openEditor(int mode, boolean photo) {
        Intent intent = new Intent(this, MainActivity.class).putExtra("scene", mode);
        if (photo) intent.putExtra("photo_editor", true);
        startActivity(intent);
    }

    private View buildAodClockSwitchRow(int position) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(theme.dp(72));
        row.setPadding(theme.dp(16), theme.dp(14), theme.dp(16), theme.dp(14));
        row.setBackground(theme.rippleGroupItem(theme.cardColor(), position));
        row.setClickable(true);
        row.setFocusable(true);

        FrameLayout badge = new FrameLayout(this);
        float badgeRadius = theme.isAngularFlat() ? theme.cornerOuterDp : 20f;
        badge.setBackground(theme.rounded(theme.isAngularFlat() ? theme.primary : theme.primaryContainer, badgeRadius));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(Md3eIcons.icon(
                Md3eIcons.SPARKLES,
                theme.isAngularFlat() ? theme.onPrimary : theme.onPrimaryContainer,
                theme.dp(22)));
        badge.addView(iv, new FrameLayout.LayoutParams(theme.dp(22), theme.dp(22), Gravity.CENTER));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(theme.dp(40), theme.dp(40));
        badgeLp.setMarginEnd(theme.dp(14));
        row.addView(badge, badgeLp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = new TextView(this);
        titleTv.setText(theme.text("Alive 息屏时钟", "Title"));
        titleTv.setTextSize(16f);
        titleTv.setTypeface(theme.bodyTypeface(true));
        titleTv.setTextColor(theme.onSurface);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleTv);

        TextView subTv = new TextView(this);
        subTv.setText("息屏时使用 Alive 样式时钟，关闭则恢复系统默认时钟");
        subTv.setTextSize(13f);
        subTv.setTypeface(theme.bodyTypeface(false));
        subTv.setTextColor(theme.onSurfaceVariant);
        subTv.setMaxLines(2);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = theme.dp(2);
        texts.addView(subTv, subLp);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        aodClockSwitch = new Switch(this);
        aodClockSwitch.setChecked(HomeScenePreview.isAliveAodClockEnabled(this));
        aodClockSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingAodClockSwitch) return;
            try {
                Settings.Secure.putInt(
                        getContentResolver(),
                        HomeScenePreview.SETTING_ALIVE_AOD_CLOCK_ENABLED,
                        isChecked ? 1 : 0);
            } catch (Exception error) {
                android.util.Log.w("AliveClean", "Unable to write AOD clock setting", error);
            }
            if (!previews.isEmpty()) {
                previews.get(0).refreshClockVisibility();
            }
        });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swLp.setMarginStart(theme.dp(12));
        row.addView(aodClockSwitch, swLp);

        row.setOnClickListener(v -> aodClockSwitch.toggle());
        return row;
    }

    @Override protected void onResume() {
        super.onResume();
        if (aodClockSwitch != null) {
            updatingAodClockSwitch = true;
            aodClockSwitch.setChecked(HomeScenePreview.isAliveAodClockEnabled(this));
            updatingAodClockSwitch = false;
        }
        int request = ++previewLoad;
        if (activation != null) activation.start();
        new Thread(() -> {
            XiaomiHomePreview.Card[] cards;
            try {
                cards = XiaomiHomePreview.load(this);
            } catch (Exception error) {
                android.util.Log.w("OpenAliveXiaomi", "Home wallpaper selection", error);
                cards = new XiaomiHomePreview.Card[3];
            }
            XiaomiHomePreview.Card[] selected = cards;
            runOnUiThread(() -> {
                if (isDestroyed() || request != previewLoad) return;
                for (int i = 0; i < previews.size(); i++) previews.get(i).start(selected[i]);
            });
        }, "HomeWallpaperPreviews").start();
    }

    @Override protected void onPause() {
        previewLoad++;
        if (activation != null) activation.stop();
        for (HomeScenePreview preview : previews) preview.stop();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (prismWatcher != null) prismWatcher.close();
        if (activation != null) activation.close();
        super.onDestroy();
    }
}
