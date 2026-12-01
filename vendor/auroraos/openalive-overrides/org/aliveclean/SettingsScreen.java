package org.aliveclean;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.widget.LinearLayout;
import android.widget.TextView;

/** MD3E screen helper and error presentation (replaces Flyme SettingsScreen). */
final class SettingsScreen {
    static LinearLayout create(Activity activity, SettingsUi ui, String title) {
        Md3eTheme theme = new Md3eTheme(activity);
        boolean isHome = activity instanceof HomeActivity;
        return Md3eWidgets.createScreen(
                activity,
                theme,
                title,
                !isHome,
                isHome ? Md3eIcons.TUNE : 0,
                isHome ? "小米桌面动效" : null,
                isHome ? v -> activity.startActivity(new Intent(activity, XiaomiDesktopSettingsActivity.class)) : null);
    }

    static void fail(Activity activity, Exception error) {
        android.util.Log.e("AliveClean", "UI page failed", error);
        if (activity.isDestroyed() || activity.isFinishing()) return;
        Md3eTheme theme = new Md3eTheme(activity);
        TextView msg = new TextView(activity);
        msg.setText(String.valueOf(error));
        msg.setTextSize(14f);
        msg.setTextColor(theme.onSurfaceVariant);
        msg.setPadding(theme.dp(4), 0, theme.dp(4), theme.dp(4));
        Dialog dialog = Md3eWidgets.createDialog(activity, theme, "页面无法打开", null, null, msg);
        dialog.setOnDismissListener(d -> {
            if (!activity.isFinishing()) activity.finish();
        });
        dialog.show();
    }
}
