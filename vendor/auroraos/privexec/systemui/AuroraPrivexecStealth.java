package com.android.systemui.plasma;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.view.WindowManager;

import com.android.systemui.shared.system.TaskStackChangeListener;
import com.android.systemui.shared.system.TaskStackChangeListeners;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Foreground-app stealth pause for privexec + USB debugging. */
public class AuroraPrivexecStealth {
    private static final String TAG = "AuroraPrivexecStealth";
    private static final String SECURE_APPS = "aurora_privexec_stealth_apps";
    private static final String SECURE_SAVED_ADB = "aurora_privexec_saved_adb";
    private static final String SYSTEM_ADB_ROOT = "aurora_adb_root_ok";
    private static final String SYSTEM_PRIVEXEC_ROOT = "aurora_privexec_root_ok";
    private static final long KICK_PRIVEXEC_MS = 5000L;
    private static AuroraPrivexecStealth sInstance;

    private final Context mContext;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private String mForegroundPkg = "";
    private boolean mPaused;
    private boolean mDialogShowing;
    private final Set<String> mKeepSession = new HashSet<>();
    private final Runnable mKickPrivexec = this::kickPrivexecIfNeeded;

    public static void start(Context context) {
        if (sInstance == null) {
            sInstance = new AuroraPrivexecStealth(context.getApplicationContext());
            sInstance.register();
        }
    }

    private AuroraPrivexecStealth(Context context) {
        mContext = context;
    }

    private void register() {
        TaskStackChangeListeners.getInstance().registerTaskStackListener(
                new TaskStackChangeListener() {
                    @Override
                    public void onTaskMovedToFront(ActivityManager.RunningTaskInfo taskInfo) {
                        if (taskInfo == null || taskInfo.topActivity == null) {
                            return;
                        }
                        String pkg = taskInfo.topActivity.getPackageName();
                        mHandler.post(() -> onForeground(pkg));
                    }
                });
        SystemProperties.set("persist.sys.privexec.pause", "0");
        try {
            mContext.getPackageManager().setApplicationHiddenSettingAsUser(
                    "org.auroraos.privexec", true, UserHandle.of(0));
        } catch (Throwable t) {
            Log.w(TAG, "hide privexec", t);
        }
        syncAdbRootProp();
        syncPrivexecRootProp();
        try {
            mContext.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(SYSTEM_ADB_ROOT),
                    false,
                    new ContentObserver(mHandler) {
                        @Override
                        public void onChange(boolean selfChange) {
                            syncAdbRootProp();
                        }
                    },
                    UserHandle.USER_ALL);
            mContext.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(SYSTEM_PRIVEXEC_ROOT),
                    false,
                    new ContentObserver(mHandler) {
                        @Override
                        public void onChange(boolean selfChange) {
                            syncPrivexecRootProp();
                        }
                    },
                    UserHandle.USER_ALL);
        } catch (Throwable t) {
            Log.w(TAG, "root switch observer", t);
        }
    }

    /** Persist only. Never set service.adb.root — that restarts adbd and drops clients. */
    private void syncAdbRootProp() {
        boolean on = Settings.System.getInt(
                mContext.getContentResolver(), SYSTEM_ADB_ROOT, 1) == 1;
        try {
            SystemProperties.set("persist.sys.adb.root_ok", on ? "1" : "0");
        } catch (Exception e) {
            Log.w(TAG, "sync adb root prop", e);
        }
    }

    /** Independent of ADB root. Init stops one service and starts the other. */
    private void syncPrivexecRootProp() {
        boolean on = Settings.System.getInt(
                mContext.getContentResolver(), SYSTEM_PRIVEXEC_ROOT, 1) == 1;
        try {
            SystemProperties.set("persist.sys.privexec.root_ok", on ? "1" : "0");
        } catch (Exception e) {
            Log.w(TAG, "sync privexec root prop", e);
        }
        scheduleKickPrivexec();
    }

    private void scheduleKickPrivexec() {
        mHandler.removeCallbacks(mKickPrivexec);
        mHandler.postDelayed(mKickPrivexec, KICK_PRIVEXEC_MS);
    }

    /** Start privexec if it exited; a running oneshot is a no-op. Never stop it here. */
    private void kickPrivexecIfNeeded() {
        if (mPaused) {
            return;
        }
        if ("1".equals(SystemProperties.get("persist.sys.privexec.pause", "0"))) {
            return;
        }
        try {
            SystemProperties.set("sys.aurora.privexec.kick",
                    Long.toString(SystemClock.elapsedRealtime()));
        } catch (Exception e) {
            Log.w(TAG, "kick privexec", e);
        }
    }

    private void onForeground(String pkg) {
        if (pkg == null || pkg.equals(mForegroundPkg)) {
            return;
        }
        mForegroundPkg = pkg;
        JSONObject entry = findEntry(pkg);
        if (entry == null) {
            if (mPaused && !listedAppVisible()) {
                restore();
            }
            return;
        }
        String mode = entry.optString("mode", "ask");
        if ("keep".equals(mode) || mKeepSession.contains(pkg)) {
            return;
        }
        if ("pause".equals(mode)) {
            pause();
            return;
        }
        if (mDialogShowing || mPaused) {
            return;
        }
        showDialog(pkg);
    }

    private JSONObject findEntry(String pkg) {
        String raw = Settings.Secure.getString(mContext.getContentResolver(), SECURE_APPS);
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && pkg.equals(o.optString("pkg"))) {
                    return o;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "parse stealth list", e);
        }
        return null;
    }

    private boolean listedAppVisible() {
        try {
            List<ActivityManager.RunningTaskInfo> tasks =
                    ActivityTaskManager.getInstance().getTasks(16, false);
            if (tasks != null) {
                for (ActivityManager.RunningTaskInfo t : tasks) {
                    if (t != null && t.isVisible && t.topActivity != null
                            && findEntry(t.topActivity.getPackageName()) != null) {
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "listedAppVisible", t);
        }
        return findEntry(mForegroundPkg) != null;
    }

    private boolean zh() {
        return Locale.getDefault().getLanguage().startsWith("zh");
    }

    private void showDialog(String pkg) {
        mDialogShowing = true;
        String label = pkg;
        try {
            PackageManager pm = mContext.getPackageManager();
            label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception ignored) {
        }
        String title = zh() ? "暂时隐藏安装/调试特征？" : "Hide install/debug features?";
        String msg = zh()
                ? (label + " 在暂停列表中。是否暂时关闭安装授权器和 USB 调试？电脑 adb 会断开。离开后自动恢复。")
                : (label + " is on the pause list. Temporarily disable the install authorizer and USB debugging? ADB will drop. Features restore when you leave the app.");
        String yes = zh() ? "暂时关闭以隐藏特征" : "Pause to hide traces";
        String no = zh() ? "继续开启权限" : "Keep features on";
        AlertDialog dialog = new AlertDialog.Builder(mContext)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton(yes, (d, w) -> pause())
                .setNegativeButton(no, (d, w) -> mKeepSession.add(pkg))
                .setOnDismissListener(d -> mDialogShowing = false)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL);
        }
        try {
            dialog.show();
        } catch (Exception e) {
            Log.w(TAG, "dialog", e);
            mDialogShowing = false;
            // Fallback: pause without UI if overlay permission missing
            pause();
        }
    }

    private void pause() {
        if (mPaused) {
            return;
        }
        int adb = Settings.Global.getInt(mContext.getContentResolver(),
                Settings.Global.ADB_ENABLED, 0);
        Settings.Secure.putInt(mContext.getContentResolver(), SECURE_SAVED_ADB, adb);
        if (adb != 0) {
            Settings.Global.putInt(mContext.getContentResolver(), Settings.Global.ADB_ENABLED, 0);
            Settings.Global.putInt(mContext.getContentResolver(), "adb_wifi_enabled", 0);
        }
        try {
            String usb = SystemProperties.get("persist.sys.usb.config", "none");
            if (usb.contains("adb")) {
                String next = usb.replace(",adb", "").replace("adb,", "").replace("adb", "");
                if (next.isEmpty()) {
                    next = "none";
                }
                SystemProperties.set("persist.sys.usb.config", next);
                SystemProperties.set("sys.usb.config", next);
            }
            SystemProperties.set("ctl.stop", "adbd");
            SystemProperties.set("persist.sys.privexec.pause", "1");
        } catch (Exception e) {
            Log.w(TAG, "props", e);
        }
        mPaused = true;
        Log.i(TAG, "paused privexec/adb");
    }

    private void restore() {
        if (!mPaused) {
            return;
        }
        int saved = Settings.Secure.getInt(mContext.getContentResolver(), SECURE_SAVED_ADB, 0);
        if (saved != 0) {
            Settings.Global.putInt(mContext.getContentResolver(), Settings.Global.ADB_ENABLED, 1);
        }
        try {
            SystemProperties.set("persist.sys.privexec.pause", "0");
        } catch (Exception e) {
            Log.w(TAG, "restore props", e);
        }
        mPaused = false;
        Log.i(TAG, "restored privexec/adb");
    }
}
