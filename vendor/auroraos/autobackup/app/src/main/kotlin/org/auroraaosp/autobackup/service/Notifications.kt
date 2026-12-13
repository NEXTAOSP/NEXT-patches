// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.graphics.drawable.Icon
import android.content.Context
import android.content.Intent
import org.auroraaosp.autobackup.MainActivity
import org.auroraaosp.autobackup.R

object Notifications {
    const val CHANNEL_ID = "aurora_backup"
    const val PROGRESS_ID = 0x1001
    const val RESULT_ID = 0x1002

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notif_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    fun progress(context: Context, text: String, indeterminate: Boolean, done: Long, total: Long): Notification {
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_backup)
            .setContentTitle(context.getString(R.string.notif_progress_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(openIntent(context))
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_stat_backup),
                    context.getString(R.string.action_cancel),
                    cancelIntent(context),
                ).build(),
            )
        if (indeterminate || total <= 0) {
            builder.setProgress(0, 0, true)
        } else {
            val percent = ((done.coerceAtLeast(0) * 100) / total).coerceIn(0, 100).toInt()
            builder.setProgress(100, percent, false)
        }
        return builder.build()
    }

    fun showResult(context: Context, title: String, text: String, ok: Boolean) {
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_backup)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(if (ok) Notification.CATEGORY_STATUS else Notification.CATEGORY_ERROR)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(openIntent(context))
        context.getSystemService(NotificationManager::class.java)?.notify(RESULT_ID, builder.build())
    }

    fun cancelProgress(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(PROGRESS_ID)
    }

    private fun cancelIntent(context: Context): PendingIntent {
        val intent = Intent(context, SyncService::class.java).setAction(SyncService.ACTION_CANCEL)
        return PendingIntent.getService(
            context,
            2,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
