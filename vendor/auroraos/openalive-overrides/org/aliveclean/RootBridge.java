package org.aliveclean;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

/** Native system-level AOD & Secure settings setup without su/Root. */
final class RootBridge {
    static void allowClockStartup(Context context) {
        // Native AOSP SystemUI binds directly without ColorOS startup restrictions.
    }

    static String prepareAod(Context context) throws Exception {
        if (context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED) {
            ContentResolver cr = context.getContentResolver();
            Settings.Secure.putInt(cr, "doze_always_on", 1);
            Settings.Secure.putInt(cr, "doze_always_on_wallpaper_enabled", 1);
            Settings.Secure.putInt(cr, "aurora_alive_wallpaper_style", 0);
            return "壁纸已应用，已开启系统全景息屏显示";
        }
        return "壁纸已应用";
    }
}
