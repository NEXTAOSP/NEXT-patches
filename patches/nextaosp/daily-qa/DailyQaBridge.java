package com.android.launcher3.quickspace;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight bridge to org.nextaosp.dailyqa ContentProvider.
 * Fails silently and returns null/empty whenever disabled or unavailable.
 */
public final class DailyQaBridge {
    private static final String KEY_EASTER_EGG = "next_daily_qa_easter_egg_enabled";
    private static final String KEY_FEATURED = "next_daily_qa_featured_enabled";
    private static final Uri URI_TODAY = Uri.parse("content://org.nextaosp.dailyqa.provider/today");
    private static final Uri URI_FEATURED = Uri.parse("content://org.nextaosp.dailyqa.provider/featured");

    private DailyQaBridge() {}

    public static final class TodayQuestion {
        public final String id;
        public final String text;
        public final int ratioPercent;

        TodayQuestion(String id, String text, int ratioPercent) {
            this.id = id;
            this.text = text;
            this.ratioPercent = ratioPercent;
        }
    }

    public static final class FeaturedItem {
        public final String questionId;
        public final String answerId;
        public final String author;
        public final String summary;

        FeaturedItem(String questionId, String answerId, String author, String summary) {
            this.questionId = questionId;
            this.answerId = answerId;
            this.author = author;
            this.summary = summary;
        }
    }

    public static TodayQuestion getTodayQuestion(Context ctx) {
        if (ctx == null) return null;
        if (Settings.System.getInt(ctx.getContentResolver(), KEY_EASTER_EGG, 1) != 1) {
            return null;
        }
        try (Cursor c = ctx.getContentResolver().query(URI_TODAY, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String id = c.getString(0);
                String text = c.getString(2);
                int ratio = c.getInt(3);
                if (id != null && !id.isEmpty() && text != null && !text.isEmpty()) {
                    return new TodayQuestion(id, text, ratio);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static List<FeaturedItem> getFeaturedItems(Context ctx) {
        List<FeaturedItem> out = new ArrayList<>();
        if (ctx == null) return out;
        if (Settings.System.getInt(ctx.getContentResolver(), KEY_FEATURED, 1) != 1) {
            return out;
        }
        try (Cursor c = ctx.getContentResolver().query(URI_FEATURED, null, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    out.add(new FeaturedItem(
                            c.getString(0),
                            c.getString(1),
                            c.getString(2),
                            c.getString(3)
                    ));
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static View.OnClickListener answerClickListener(Context ctx, TodayQuestion q) {
        return v -> openAnswerSheet(ctx, q.id, q.text);
    }

    public static void openAnswerSheet(Context ctx, String questionId, String questionText) {
        try {
            Intent i = new Intent("org.nextaosp.dailyqa.ACTION_ANSWER_SHEET");
            i.setComponent(new ComponentName("org.nextaosp.dailyqa",
                    "org.nextaosp.dailyqa.AnswerSheetActivity"));
            i.putExtra("question_id", questionId);
            i.putExtra("question_text", questionText);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    public static boolean showFeaturedMenuDialog(Context ctx) {
        List<FeaturedItem> items = getFeaturedItems(ctx);
        if (items.isEmpty()) return false;
        CharSequence[] rows = new CharSequence[items.size()];
        for (int i = 0; i < items.size(); i++) {
            FeaturedItem it = items.get(i);
            rows[i] = it.author + "：" + it.summary;
        }
        try {
            new AlertDialog.Builder(ctx)
                    .setTitle("精选回答")
                    .setItems(rows, (d, which) -> openDailyQaHome(ctx))
                    .setPositiveButton("查看全部", (d, w) -> openDailyQaHome(ctx))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void openDailyQaHome(Context ctx) {
        try {
            Intent i = new Intent("org.nextaosp.dailyqa.ACTION_OPEN");
            i.setComponent(new ComponentName("org.nextaosp.dailyqa",
                    "org.nextaosp.dailyqa.DailyQaActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) {
        }
    }
}
