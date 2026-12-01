package org.aliveclean;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** MD3E tonal status pill bar for system bridge & permission state on HomeActivity. */
final class HomeActivationStatus {
    private final Activity activity;
    private final Md3eTheme theme;
    private final TextView moduleLabel, rootLabel;
    private final GradientDrawable moduleDot = new GradientDrawable(), rootDot = new GradientDrawable();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService queries = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "OpenAliveModuleStatus");
        thread.setDaemon(true);
        return thread;
    });
    private int generation;
    private long moduleDeadline;
    private volatile boolean started, closed;
    private boolean queryInFlight, requestModule, moduleKnown, module;
    private RootAuthorization.Status root;
    private RootAuthorization.Registration rootWatch;
    private final Runnable refresh = this::queryModule;

    HomeActivationStatus(Activity activity, Md3eTheme theme, LinearLayout container) {
        this.activity = activity;
        this.theme = theme;

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = theme.dp(4);
        rowLp.bottomMargin = theme.dp(14);

        moduleLabel = pill(row, moduleDot, "系统桥接检测中", false);
        rootLabel = pill(row, rootDot, "系统权限检测中", true);
        container.addView(row, rowLp);
    }

    private TextView pill(LinearLayout row, GradientDrawable dot, String text, boolean isSecond) {
        LinearLayout chip = new LinearLayout(activity);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(theme.dp(14), theme.dp(10), theme.dp(14), theme.dp(10));
        chip.setBackground(theme.rippleRounded(theme.cardColor(), theme.cornerPillDp));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> start(true));
        Md3eWidgets.attachPressScale(chip, 0.97f);

        View light = new View(activity);
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(theme.statusPending);
        light.setBackground(dot);
        chip.addView(light, new LinearLayout.LayoutParams(theme.dp(8), theme.dp(8)));

        TextView label = new TextView(activity);
        label.setTextSize(13f);
        label.setTypeface(theme.bodyTypeface(true));
        label.setTextColor(theme.onSurface);
        label.setText(text);
        label.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(theme.dp(8));
        chip.addView(label, lp);

        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (isSecond) chipLp.setMarginStart(theme.dp(8));
        row.addView(chip, chipLp);
        return label;
    }

    void start() { start(false); }

    private void start(boolean retry) {
        if (closed) return;
        started = true;
        main.removeCallbacks(refresh);
        moduleDeadline = SystemClock.uptimeMillis() + 1500;
        requestModule = true;
        moduleKnown = false;
        module = false;
        main.post(refresh);
        if (rootWatch != null) return;
        root = null;
        show();
        int request = generation;
        rootWatch = RootAuthorization.watch(retry, result -> {
            if (!started || closed || activity.isDestroyed() || request != generation) return;
            rootWatch = null;
            root = result;
            show();
        });
    }

    void stop() {
        started = false;
        generation++;
        main.removeCallbacks(refresh);
        if (rootWatch != null) {
            rootWatch.close();
            rootWatch = null;
        }
    }

    void close() {
        stop();
        closed = true;
        queries.shutdownNow();
    }

    private void queryModule() {
        if (!started || closed || activity.isDestroyed() || queryInFlight) return;
        queryInFlight = true;
        int request = generation;
        boolean announce = requestModule;
        requestModule = false;
        Context app = activity.getApplicationContext();
        queries.execute(() -> {
            boolean active = false;
            if (started && !closed) {
                if (announce) ModuleActivation.request(app);
                active = ModuleActivation.active(app);
            }
            final boolean current = active;
            main.post(() -> {
                queryInFlight = false;
                if (!started || closed || activity.isDestroyed()) return;
                if (request == generation) {
                    module = current;
                    moduleKnown = true;
                    show();
                }
                long delay = request != generation || requestModule ? 0
                        : SystemClock.uptimeMillis() < moduleDeadline ? 300 : 2000;
                main.removeCallbacks(refresh);
                main.postDelayed(refresh, delay);
            });
        });
    }

    private void show() {
        if (!started || closed) return;
        boolean modulePending = !moduleKnown || (!module && SystemClock.uptimeMillis() < moduleDeadline);
        moduleDot.setColor(modulePending ? theme.statusPending : module ? theme.statusOk : theme.statusError);
        moduleLabel.setText(modulePending ? "系统桥接检测中" : module ? "系统桥接已激活" : "系统桥接未激活");
        boolean granted = root == RootAuthorization.Status.GRANTED;
        rootDot.setColor(root == null ? theme.statusPending : granted ? theme.statusOk : theme.statusError);
        rootLabel.setText(root == null ? "系统权限检测中" : granted ? "系统权限已就绪" : "权限未就绪");
        rootLabel.setContentDescription(root == null ? "系统权限检测中" : root.text);
    }
}
