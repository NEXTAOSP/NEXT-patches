package org.nextaosp.dailyqa;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemProperties;
import android.provider.Settings;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class DailyQaStore {
    public static final String DEFAULT_SERVER_URL = "https://103.11.76.29/dailyqa";

    public static final String KEY_NOTIF_ENABLED = "next_daily_qa_notif_enabled";
    public static final String KEY_EASTER_EGG_ENABLED = "next_daily_qa_easter_egg_enabled";
    public static final String KEY_FEATURED_ENABLED = "next_daily_qa_featured_enabled";
    public static final String PROP_SERVER_URL = "persist.sys.nextaosp.dailyqa_url";

    private static final String PREFS = "next_daily_qa_prefs";
    private static final String P_TODAY_ID = "today_id";
    private static final String P_TODAY_TEXT = "today_text";
    private static final String P_TODAY_AUTHOR = "today_author";
    private static final String P_FEATURED_JSON = "featured_json";
    private static final String P_FEATURED_ENABLED = "featured_enabled";
    private static final String P_FEATURED_MAX = "featured_max";
    private static final String P_FEATURED_RATIO = "featured_ratio";
    private static final String P_NICKNAME = "nickname";
    private static final String P_LAST_NOTIFIED_Q = "last_notified_q";
    private static final String P_NOTIFIED_REJECTED = "notified_rejected";

    private DailyQaStore() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getServerUrl() {
        String override = SystemProperties.get(PROP_SERVER_URL, "").trim();
        if (!override.isEmpty()) {
            return override.endsWith("/") ? override.substring(0, override.length() - 1) : override;
        }
        return DEFAULT_SERVER_URL;
    }

    public static boolean isNotifEnabled(Context ctx) {
        return Settings.System.getInt(ctx.getContentResolver(), KEY_NOTIF_ENABLED, 0) == 1;
    }

    public static boolean isEasterEggEnabled(Context ctx) {
        return Settings.System.getInt(ctx.getContentResolver(), KEY_EASTER_EGG_ENABLED, 1) == 1;
    }

    public static boolean isFeaturedEnabled(Context ctx) {
        return Settings.System.getInt(ctx.getContentResolver(), KEY_FEATURED_ENABLED, 1) == 1;
    }

    public static String getDeviceHash(Context ctx) {
        String aid = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (aid == null) aid = "unknown";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(("nextaosp-qa:" + aid).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                sb.append(String.format("%02x", digest[i] & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(aid.hashCode());
        }
    }

    public static void saveToday(Context ctx, String id, String author, String text) {
        prefs(ctx).edit()
                .putString(P_TODAY_ID, id != null ? id : "")
                .putString(P_TODAY_AUTHOR, author != null ? author : "")
                .putString(P_TODAY_TEXT, text != null ? text : "")
                .apply();
    }

    public static String getTodayId(Context ctx) {
        return prefs(ctx).getString(P_TODAY_ID, "");
    }

    public static String getTodayAuthor(Context ctx) {
        return prefs(ctx).getString(P_TODAY_AUTHOR, "");
    }

    public static String getTodayText(Context ctx) {
        return prefs(ctx).getString(P_TODAY_TEXT, "");
    }

    public static void saveFeatured(Context ctx, boolean enabled, int maxCount, int ratio, String itemsJson) {
        prefs(ctx).edit()
                .putBoolean(P_FEATURED_ENABLED, enabled)
                .putInt(P_FEATURED_MAX, maxCount)
                .putInt(P_FEATURED_RATIO, ratio)
                .putString(P_FEATURED_JSON, itemsJson != null ? itemsJson : "[]")
                .apply();
    }

    public static boolean getServerFeaturedEnabled(Context ctx) {
        return prefs(ctx).getBoolean(P_FEATURED_ENABLED, true);
    }

    public static int getFeaturedMax(Context ctx) {
        return prefs(ctx).getInt(P_FEATURED_MAX, 3);
    }

    public static int getFeaturedRatio(Context ctx) {
        return prefs(ctx).getInt(P_FEATURED_RATIO, 50);
    }

    public static String getFeaturedJson(Context ctx) {
        return prefs(ctx).getString(P_FEATURED_JSON, "[]");
    }

    public static void saveNickname(Context ctx, String nick) {
        prefs(ctx).edit().putString(P_NICKNAME, nick != null ? nick.trim() : "").apply();
    }

    public static String getNickname(Context ctx) {
        return prefs(ctx).getString(P_NICKNAME, "");
    }

    public static String getLastNotifiedQuestion(Context ctx) {
        return prefs(ctx).getString(P_LAST_NOTIFIED_Q, "");
    }

    public static void setLastNotifiedQuestion(Context ctx, String qid) {
        prefs(ctx).edit().putString(P_LAST_NOTIFIED_Q, qid).apply();
    }

    public static boolean wasRejectionNotified(Context ctx, String id) {
        String all = prefs(ctx).getString(P_NOTIFIED_REJECTED, "");
        return ("," + all + ",").contains("," + id + ",");
    }

    public static void markRejectionNotified(Context ctx, String id) {
        String all = prefs(ctx).getString(P_NOTIFIED_REJECTED, "");
        if (("," + all + ",").contains("," + id + ",")) return;
        String next = all.isEmpty() ? id : all + "," + id;
        if (next.length() > 2000) {
            int idx = next.indexOf(',', next.length() - 1500);
            if (idx > 0) next = next.substring(idx + 1);
        }
        prefs(ctx).edit().putString(P_NOTIFIED_REJECTED, next).apply();
    }
}
