package org.aliveclean;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/** MD3E Vivo Alive wallpaper library using Axion-style hero showcase cards. */
public final class VivoLibraryActivity extends Activity {
    private Md3eTheme theme;
    private PrismThemeClient.Watcher prismWatcher;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        theme = new Md3eTheme(this);
        prismWatcher = new PrismThemeClient.Watcher(this, theme.pack.fingerprint);
        LinearLayout screen = Md3eWidgets.createScreen(
                this, theme, "Vivo Alive 壁纸", true, 0, null, null);

        LinearLayout loadingBox = new LinearLayout(this);
        loadingBox.setOrientation(LinearLayout.VERTICAL);
        loadingBox.setGravity(Gravity.CENTER);
        loadingBox.setPadding(theme.dp(24), theme.dp(48), theme.dp(24), theme.dp(48));

        ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(theme.primary));
        loadingBox.addView(spinner, new LinearLayout.LayoutParams(theme.dp(36), theme.dp(36)));

        TextView loading = new TextView(this);
        loading.setText("正在加载壁纸引擎…");
        loading.setTextSize(14f);
        loading.setTextColor(theme.onSurfaceVariant);
        loading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.topMargin = theme.dp(14);
        loadingBox.addView(loading, lblLp);

        screen.addView(loadingBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        new Thread(() -> {
            try {
                VivoEngineRuntime runtime = VivoEngineRuntime.prepare(this).get();
                runOnUiThread(() -> {
                    if (!isDestroyed()) show(screen, loadingBox, runtime);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    spinner.setVisibility(android.view.View.GONE);
                    loading.setText("壁纸资源无法加载：" + e.getMessage());
                });
            }
        }, "VivoLibrary").start();
    }

    private void show(LinearLayout screen, LinearLayout loadingBox, VivoEngineRuntime runtime) {
        screen.removeView(loadingBox);
        LinearLayout content = new LinearLayout(this);
        ScrollView scroll = Md3eWidgets.createScrollContainer(this, theme, content);
        screen.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        String[] names = {"液态", "趣味光栅", "闪卡"};
        String[] subtitles = {
                "实时液态折射与陀螺仪流动效果",
                "多槽位图片与视频光栅动态切换",
                "流光纹理与离线 AI 主体抠图"
        };
        String[] badges = {"液态折射", "光栅交互", "全息闪卡"};
        String[] assets = {"vivo/default/liquid.jpg", "vivo/default/raster-0.jpg", "vivo/default/flash.jpg"};

        for (int i = 0; i < 3; i++) {
            final int family = i + 1;
            Drawable artwork = null;
            try {
                Bitmap bmp = VivoImages.asset(runtime, assets[i]);
                if (bmp != null) artwork = new BitmapDrawable(getResources(), bmp);
            } catch (Exception e) {
                android.util.Log.w("AliveClean", "Vivo category preview failed", e);
            }
            android.widget.FrameLayout card = Md3eWidgets.wallpaperHeroCard(
                    this,
                    theme,
                    artwork,
                    names[i],
                    subtitles[i],
                    badges[i],
                    168,
                    v -> startActivity(new Intent(this, VivoEditorActivity.class).putExtra("family", family)));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
            lp.topMargin = i == 0 ? theme.dp(6) : theme.dp(14);
            content.addView(card, lp);
        }
    }

    @Override protected void onDestroy() {
        if (prismWatcher != null) prismWatcher.close();
        super.onDestroy();
    }
}
