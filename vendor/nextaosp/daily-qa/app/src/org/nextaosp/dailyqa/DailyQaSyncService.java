package org.nextaosp.dailyqa;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

public class DailyQaSyncService extends JobService {
    private static final int JOB_ID = 9410;
    private static final long PERIOD_MS = 60L * 60L * 1000L; // 1 hour
    private static final String CH_NEW = "daily_qa_new";
    private static final String CH_REVIEW = "daily_qa_review_silent";

    public static void schedule(Context ctx) {
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        if (js == null) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(ctx, DailyQaSyncService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build();
        js.schedule(job);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                syncNow(getApplicationContext());
            } catch (Exception ignored) {
            } finally {
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }

    public static void syncNow(Context ctx) throws Exception {
        JSONObject today = DailyQaApi.getToday();
        JSONObject q = today.optJSONObject("question");
        if (q != null) {
            String id = q.optString("id");
            String author = q.optString("author_name");
            String content = q.optString("content");
            DailyQaStore.saveToday(ctx, id, author, content);
            ctx.getContentResolver().notifyChange(DailyQaProvider.URI_TODAY, null);

            if (DailyQaStore.isNotifEnabled(ctx)
                    && !id.isEmpty()
                    && !id.equals(DailyQaStore.getLastNotifiedQuestion(ctx))) {
                postNewQuestionNotif(ctx, id, content);
                DailyQaStore.setLastNotifiedQuestion(ctx, id);
            }
        } else {
            DailyQaStore.saveToday(ctx, "", "", "");
            ctx.getContentResolver().notifyChange(DailyQaProvider.URI_TODAY, null);
        }

        JSONObject feat = DailyQaApi.getFeatured();
        JSONObject cfg = feat.optJSONObject("config");
        JSONArray items = feat.optJSONArray("items");
        if (cfg != null) {
            DailyQaStore.saveFeatured(
                    ctx,
                    cfg.optBoolean("enabled", true),
                    cfg.optInt("max_count", 3),
                    cfg.optInt("ratio_percent", 50),
                    items != null ? items.toString() : "[]"
            );
            ctx.getContentResolver().notifyChange(DailyQaProvider.URI_FEATURED, null);
        }

        if (DailyQaStore.isNotifEnabled(ctx)) {
            JSONObject mine = DailyQaApi.getMine(DailyQaStore.getDeviceHash(ctx));
            notifyRejectedArray(ctx, mine.optJSONArray("questions"));
            notifyRejectedArray(ctx, mine.optJSONArray("answers"));
        }
    }

    private static void notifyRejectedArray(Context ctx, JSONArray arr) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null || !"rejected".equals(o.optString("status"))) continue;
            String id = o.optString("id");
            if (id.isEmpty() || DailyQaStore.wasRejectionNotified(ctx, id)) continue;
            String reason = o.optString("reject_reason");
            if (reason.isEmpty()) reason = ctx.getString(R.string.notif_rejected_fallback);
            postSilentRejectionNotif(ctx, id, reason);
            DailyQaStore.markRejectionNotified(ctx, id);
        }
    }

    private static void postNewQuestionNotif(Context ctx, String qid, String content) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (nm.getNotificationChannel(CH_NEW) == null) {
            nm.createNotificationChannel(new NotificationChannel(
                    CH_NEW, ctx.getString(R.string.notif_channel_new), NotificationManager.IMPORTANCE_DEFAULT));
        }
        Intent open = new Intent(ctx, AnswerSheetActivity.class)
                .putExtra("question_id", qid)
                .putExtra("question_text", content)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(
                ctx, qid.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(ctx, CH_NEW)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(ctx.getString(R.string.notif_new_title))
                .setContentText(content)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build();
        nm.notify(qid.hashCode(), n);
    }

    private static void postSilentRejectionNotif(Context ctx, String id, String reason) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (nm.getNotificationChannel(CH_REVIEW) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CH_REVIEW, ctx.getString(R.string.notif_channel_review), NotificationManager.IMPORTANCE_LOW);
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, DailyQaActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(
                ctx, id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(ctx, CH_REVIEW)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(ctx.getString(R.string.notif_rejected_title))
                .setContentText(reason)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build();
        nm.notify(id.hashCode(), n);
    }
}
