// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Intent;
import android.os.SystemClock;
import android.text.format.Formatter;

/** Optional status only; JobScheduler remains responsible for transfer lifetime. */
final class TransferNotifications {
  private static final String CHANNEL = "vault-transfers";
  private static final int NOTIFICATION = 0x415554;
  private final JobService context;
  private final JobParameters parameters;
  private final java.util.function.BooleanSupplier active;
  private final NotificationManager manager;
  private long lastUpdate;
  private boolean download;

  TransferNotifications(
      JobService context, JobParameters parameters, java.util.function.BooleanSupplier active) {
    this.context = context;
    this.parameters = parameters;
    this.active = active;
    manager = context.getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel(
            CHANNEL,
            context.getString(R.string.transfer_title),
            NotificationManager.IMPORTANCE_LOW));
  }

  void begin() {
    begin(false);
  }

  void begin(boolean download) {
    this.download = download;
    lastUpdate = 0;
    show(
        context.getString(
            download ? R.string.transfer_receiving : R.string.transfer_connecting));
  }

  void progress(long bytes) {
    final long now = SystemClock.elapsedRealtime();
    if (lastUpdate != 0 && now - lastUpdate < 1000) return;
    lastUpdate = now;
    show(
        context.getString(
            download ? R.string.transfer_downloaded : R.string.transfer_processed,
            Formatter.formatFileSize(context, bytes)));
  }

  private void show(String status) {
    if (!manager.areNotificationsEnabled()) return;
    final PendingIntent open =
        PendingIntent.getActivity(
            context,
            NOTIFICATION,
            new Intent(context, TransfersActivity.class),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    final Notification notification =
        new Notification.Builder(context, CHANNEL)
            .setSmallIcon(download ? android.R.drawable.stat_sys_download : android.R.drawable.stat_sys_upload)
            .setContentTitle(context.getString(R.string.transfer_title))
            .setContentText(status)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build();
    context
        .getMainExecutor()
        .execute(
            () -> {
              if (!active.getAsBoolean()) return;
              try {
                // Let JobScheduler remove the notification even if the process dies or the job
                // stops.
                context.setNotification(
                    parameters,
                    NOTIFICATION,
                    notification,
                    JobService.JOB_END_NOTIFICATION_POLICY_REMOVE);
              } catch (SecurityException | IllegalStateException denied) {
                // Notification permission or job lifecycle changes must not fail a transfer.
              }
            });
  }

  void clear() {
    manager.cancel(NOTIFICATION);
  }
}
