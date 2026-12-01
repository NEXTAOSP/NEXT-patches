package org.aliveclean;

/** Constants for native SystemUI scene broadcasts without Xposed hooks. */
final class ColorOsBridge {
    static final String ACTION = "org.aliveclean.SCENE";
    static final String ACTION_LAYOUT = "org.aliveclean.AOD_LAYOUT";
    static final String SENDER_PERMISSION = "android.permission.STATUS_BAR";
    static boolean ownsWallpaper() { return true; }
    static void failure(String stage, Throwable error) {
        android.util.Log.w("AliveClean", "System bridge " + stage, error);
    }
    private ColorOsBridge() {}
}
