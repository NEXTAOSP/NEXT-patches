// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Periodic wakeup creates due file tasks; the transfer job owns network I/O. */
public final class BackupScheduleService extends JobService {
  private static final int JOB = 0x415553;
  private static final Object SCHEDULER_LOCK = new Object();
  private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
  private AtomicBoolean active;

  static void reconcile(Context context) throws IOException {
    synchronized (SCHEDULER_LOCK) {
      final TransferQueue queue = new TransferQueue(context);
      MediaBackupSchedule.scan(context, queue);
      final JobScheduler scheduler = context.getSystemService(JobScheduler.class);
      final boolean enabled = (queue.plans().stream().anyMatch(TransferQueue.Plan::enabled)
              || MediaBackupSchedule.enabled(context));
      if (!enabled) scheduler.cancel(JOB);
      else if (scheduler.getPendingJob(JOB) == null) {
        final JobInfo tick =
            new JobInfo.Builder(JOB, new ComponentName(context, BackupScheduleService.class))
                .setPeriodic(60 * 60 * 1000L, 15 * 60 * 1000L)
                .setPersisted(true)
                .setRequiresBatteryNotLow(true)
                .build();
        if (scheduler.schedule(tick) != JobScheduler.RESULT_SUCCESS) {
          throw new IOException("Cannot schedule periodic file backups");
        }
      }
      queue.materializeDue(context, System.currentTimeMillis());
      if (queue.list().stream().anyMatch(task -> task.state().equals("pending"))) {
        TransferJobService.schedule(context);
      }
    }
  }

  static void restoreAsync(Context context, Runnable finished) {
    final Context application = context.getApplicationContext();
    WORKER.execute(
        () -> {
          try {
            reconcile(application);
          } catch (IOException | RuntimeException ignored) {
            // Keep the journal intact. Opening the transfer list retries reconciliation.
          } finally {
            finished.run();
          }
        });
  }

  @Override
  public boolean onStartJob(JobParameters params) {
    final AtomicBoolean stopped = new AtomicBoolean();
    active = stopped;
    WORKER.execute(
        () -> {
          boolean retry = false;
          try {
            if (!stopped.get()) reconcile(this);
          } catch (IOException | RuntimeException failed) {
            retry = true;
          }
          final boolean reschedule = retry;
          getMainExecutor()
              .execute(
                  () -> {
                    if (active == stopped && !stopped.get()) {
                      active = null;
                      jobFinished(params, reschedule);
                    }
                  });
        });
    return true;
  }

  @Override
  public boolean onStopJob(JobParameters params) {
    if (active != null) {
      active.set(true);
      active = null;
    }
    return true;
  }

  @Override
  public void onDestroy() {
    if (active != null) {
      active.set(true);
      active = null;
    }
    super.onDestroy();
  }
}
