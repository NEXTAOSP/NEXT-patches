package org.aliveclean;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.InputStream;
import java.util.List;

/**
 * MD3E Xiaomi Super Wallpaper library using Axion-style hero banner cards.
 * Directly reads XiaomiPacks and launches XiaomiPreviewActivity without MIUIX chrome.
 */
public final class XiaomiLibraryActivity extends Activity {
    private Md3eTheme theme;
    private PrismThemeClient.Watcher prismWatcher;
    private boolean busy;
    private int openRequest;
    private Dialog preparing;
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            theme = new Md3eTheme(this);
            prismWatcher = new PrismThemeClient.Watcher(this, theme.pack.fingerprint);
            LinearLayout screen = Md3eWidgets.createScreen(
                    this,
                    theme,
                    "小米超级壁纸",
                    true,
                    Md3eIcons.TUNE,
                    "小米桌面动效",
                    v -> startActivity(new Intent(this, XiaomiDesktopSettingsActivity.class)));

            LinearLayout content = new LinearLayout(this);
            ScrollView scroll = Md3eWidgets.createScrollContainer(this, theme, content);
            screen.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            List<XiaomiPacks.Pack> packs = XiaomiPacks.all(this);
            for (int i = 0; i < packs.size(); i++) {
                final XiaomiPacks.Pack pack = packs.get(i);
                Drawable banner = null;
                try (InputStream in = getAssets().open("xiaomi/" + pack.id + ".banner")) {
                    banner = Drawable.createFromStream(in, pack.id);
                } catch (Exception ignored) {
                }
                String subtitle = pack.lands > 1
                        ? "支持 " + pack.lands + " 个落地点 · 息屏 / 锁屏 / 桌面一镜到底"
                        : "息屏 / 锁屏 / 桌面一镜到底";
                String badge = pack.lands > 1 ? pack.lands + " 个落地点" : "3D 场景";
                FrameLayout card = Md3eWidgets.wallpaperHeroCard(
                        this, theme, banner, pack.title, subtitle, badge, 160, v -> open(pack));
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
                lp.topMargin = i == 0 ? theme.dp(6) : theme.dp(14);
                content.addView(card, lp);
            }
        } catch (Exception e) {
            failure(e);
        }
    }

    private void open(XiaomiPacks.Pack pack) {
        if (busy) return;
        busy = true;
        int request = ++openRequest;
        main.postDelayed(() -> {
            if (request != openRequest || !busy || isFinishing() || isDestroyed()) return;
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.HORIZONTAL);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setPadding(theme.dp(4), theme.dp(6), theme.dp(4), theme.dp(6));

            ProgressBar spinner = new ProgressBar(this);
            spinner.setIndeterminateTintList(ColorStateList.valueOf(theme.primary));
            box.addView(spinner, new LinearLayout.LayoutParams(theme.dp(32), theme.dp(32)));

            TextView msg = new TextView(this);
            msg.setText("正在准备 " + pack.title + "，首次使用请稍候…");
            msg.setTextSize(14f);
            msg.setTextColor(theme.onSurfaceVariant);
            LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            msgLp.setMarginStart(theme.dp(14));
            box.addView(msg, msgLp);

            preparing = Md3eWidgets.createDialog(this, theme, "加载场景资源", null, null, box);
            preparing.setOnCancelListener(dialog -> {
                openRequest++;
                busy = false;
                preparing = null;
            });
            preparing.setOnDismissListener(dialog -> {
                if (preparing == dialog) {
                    openRequest++;
                    busy = false;
                    preparing = null;
                }
            });
            preparing.show();
        }, 300);

        new Thread(() -> {
            try {
                XiaomiPacks.find(this, pack);
                runOnUiThread(() -> completeOpen(request, pack, null));
            } catch (Exception e) {
                runOnUiThread(() -> completeOpen(request, pack, e));
            }
        }, "XiaomiPackCheck").start();
    }

    private void completeOpen(int request, XiaomiPacks.Pack pack, Exception error) {
        if (request != openRequest) return;
        busy = false;
        dismissPreparing();
        if (isFinishing() || isDestroyed()) return;
        if (error == null) launch(pack);
        else failure(error);
    }

    private void dismissPreparing() {
        if (preparing != null) {
            Dialog d = preparing;
            preparing = null;
            if (d.isShowing()) d.dismiss();
        }
    }

    @Override public void onDestroy() {
        if (prismWatcher != null) prismWatcher.close();
        openRequest++;
        busy = false;
        main.removeCallbacksAndMessages(null);
        dismissPreparing();
        super.onDestroy();
    }

    private void launch(XiaomiPacks.Pack p) {
        startActivity(new Intent().setClassName(
                this,
                "org.aliveclean.XiaomiPreviewActivity$"
                        + Character.toUpperCase(p.id.charAt(0))
                        + p.id.substring(1)));
    }

    private void failure(Exception e) {
        String reason = XiaomiFailure.describe(this, "Xiaomi catalog", e);
        android.util.Log.e("OpenAliveXiaomi", "Xiaomi catalog", e);
        if (isDestroyed() || isFinishing()) return;
        Md3eTheme t = theme != null ? theme : new Md3eTheme(this);
        TextView msg = new TextView(this);
        msg.setText(reason);
        msg.setTextSize(14f);
        msg.setTextColor(t.onSurfaceVariant);
        Md3eWidgets.createDialog(this, t, "小米壁纸暂时无法打开", null, null, msg).show();
    }
}
