// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.security.GeneralSecurityException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** JobScheduler owns process lifetime and retry timing; it never starts ZeroTier implicitly. */
public final class TransferJobService extends JobService {
  private static final int JOB = 0x415552;
  private static final java.util.concurrent.atomic.AtomicLong REQUEST_EPOCH =
      new java.util.concurrent.atomic.AtomicLong();
  // All instances in this application process share one serial executor so a stopped
  // worker cannot race recovery by the next JobService instance.
  private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
  private Run current;

  static void schedule(Context context) throws IOException {
    REQUEST_EPOCH.incrementAndGet();
    final JobScheduler scheduler = context.getSystemService(JobScheduler.class);
    if (scheduler.getPendingJob(JOB) != null) return;
    final JobInfo job =
        new JobInfo.Builder(JOB, new ComponentName(context, TransferJobService.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build();
    if (scheduler.schedule(job) != JobScheduler.RESULT_SUCCESS) {
      throw new IOException("Could not schedule background transfers");
    }
  }

  static void forget(Context context) throws IOException, java.security.GeneralSecurityException {
    final TransferQueue queue = new TransferQueue(context);
    MediaBackupSchedule.forget(context);
    queue.cancelAll();
    queue.pruneGeneratedSources(context);
    queue.pruneDownloads(context);
    context.getSystemService(JobScheduler.class).cancel(JOB);
    new VaultPairingStore(context, VaultPairingStore.Kind.TRANSFERS).forget();
    BackupScheduleService.reconcile(context);
  }

  @Override
  public boolean onStartJob(JobParameters params) {
    final Run run = new Run(params);
    current = run;
    WORKER.execute(() -> process(run));
    return true;
  }

  @Override
  public boolean onStopJob(JobParameters params) {
    if (current != null && current.params.getJobId() == params.getJobId()) {
      current.stop();
      current = null;
    }
    return true;
  }

  @Override
  public void onDestroy() {
    if (current != null) {
      current.stop();
      current = null;
    }
    super.onDestroy();
  }

  private void process(Run run) {
    boolean retry = false;
    TransferQueue.Task owned = null;
    final TransferQueue queue = new TransferQueue(this);
    final TransferNotifications notifications =
        new TransferNotifications(this, run.params, () -> current == run && !run.stopped);
    try {
      run.thread = Thread.currentThread();
      run.check();
      queue.recover();
      queue.pruneGeneratedSources(this);
      queue.pruneDownloads(this);
      final TransferProfile profile = TransferProfile.read(this);
      while (true) {
        run.check();
        owned = queue.claim(profile.identity);
        if (owned == null) break;
        final TransferQueue.Task task = owned;
        final CloudSnapshot client = profile.client(this);
        try {
          if (RestoreSource.valid(task.uri())) {
            notifications.begin(true);
            download(queue, client, task, notifications, run);
          } else {
            notifications.begin();
            upload(queue, client, task, notifications, run);
          }
        } catch (FileNotFoundException | SecurityException | GeneralSecurityException invalidSource) {
          queue.finish(task, "failed", "");
        } catch (CloudHttpException httpError) {
          if (httpError.isPermanent()) {
            queue.finish(task, "failed", "");
          } else {
            throw httpError;
          }
        } catch (InterruptedIOException paused) {
          run.check();
          if (queue.owns(task)) {
            queue.finish(task, "pending", "");
            retry = true;
            break;
          }
        }
        owned = null;
      }
    } catch (Exception failure) {
      retry = !run.stopped;
      if (owned != null) {
        try {
          queue.finish(owned, "pending", "");
        } catch (IOException ignored) {
        }
      }
    } finally {
      notifications.clear();
      try {
        queue.pruneGeneratedSources(this);
        queue.pruneDownloads(this);
      } catch (IOException ignored) {
      }
      run.input = null;
      run.thread = null;
      final boolean reschedule = retry;
      getMainExecutor()
          .execute(
              () -> {
                if (current == run) {
                  current = null;
                  jobFinished(run.params, reschedule || REQUEST_EPOCH.get() != run.epoch);
                }
              });
    }
  }

  private void upload(
      TransferQueue queue,
      CloudSnapshot client,
      TransferQueue.Task task,
      TransferNotifications notifications,
      Run run)
      throws Exception {
    try (InputStream raw = BackupSource.open(this, queue, task)) {
      if (raw == null) throw new FileNotFoundException("Source unavailable");
      run.input = raw;
      run.check();
      try (InputStream checked =
          new FilterInputStream(raw) {
            @Override
            public int read(byte[] data, int offset, int length) throws IOException {
              run.check();
              if (!queue.owns(task)) throw new InterruptedIOException("Task no longer active");
              return super.read(data, offset, length);
            }

            @Override
            public int read() throws IOException {
              run.check();
              if (!queue.owns(task)) throw new InterruptedIOException("Task no longer active");
              return super.read();
            }
          }) {
        final String snapshot =
            client.upload(
                BackupSource.snapshotType(task.uri(), task.type()),
                task.name(),
                checked,
                new Journal(this, task.id(), queue, task, run),
                bytes -> {
                  run.check();
                  if (!queue.owns(task))
                    throw new InterruptedIOException("Task no longer active");
                  notifications.progress(bytes);
                });
        run.check();
        queue.finish(task, "complete", snapshot);
      } finally {
        run.input = null;
      }
    }
  }

  private void download(
      TransferQueue queue,
      CloudSnapshot client,
      TransferQueue.Task task,
      TransferNotifications notifications,
      Run run)
      throws Exception {
    File staged = TransferQueue.downloadFile(this, task.id());
    if (!staged.isFile()) {
      final File verified =
          client.restoreToFile(
              RestoreSource.snapshot(task.uri()),
              getCacheDir(),
              bytes -> {
                run.check();
                if (!queue.owns(task)) throw new InterruptedIOException("Task no longer active");
                notifications.progress(bytes);
              });
      try {
        run.check();
        staged = queue.saveDownload(this, task, verified);
      } finally {
        if (verified != null && !verified.equals(staged)) verified.delete();
      }
    }
    run.check();
    if (!queue.owns(task)) throw new InterruptedIOException("Task no longer active");
    final String type = RestoreSource.type(task.uri());
    if (!RestoreSource.needsManualFinish(task.uri())) {
      if (MediaBackup.isMediaType(type)) {
        MediaBackup.publish(this, staged, task.name(), type);
      } else if (WallpaperBackup.TYPE.equals(type)) {
        WallpaperBackup.restore(this, staged, RestoreSource.wallpaperFlags(task.uri()));
      } else if (SystemPreferencesBackup.TYPE.equals(type)) {
        final byte[] bytes = java.nio.file.Files.readAllBytes(staged.toPath());
        if (bytes.length > SystemPreferencesBackup.MAX_BYTES) {
          throw new IOException("Preferences archive too large");
        }
        SystemPreferencesBackup.apply(
            getContentResolver(), SystemPreferencesBackup.parse(bytes));
      } else {
        throw new IOException("Unsupported restore type");
      }
      staged.delete();
    }
    queue.finish(task, "complete", RestoreSource.snapshot(task.uri()));
  }

  private static final class Run {

    final JobParameters params;
    final long epoch = REQUEST_EPOCH.get();
    volatile boolean stopped;
    volatile InputStream input;
    volatile Thread thread;

    Run(JobParameters params) {
      this.params = params;
    }

    void check() throws InterruptedIOException {
      if (stopped || Thread.currentThread().isInterrupted()) {
        throw new InterruptedIOException("Background transfer stopped");
      }
    }

    void stop() {
      stopped = true;
      final Thread active = thread;
      if (active != null) active.interrupt();
      // A provider read may ignore interrupts; closing it unblocks common providers.
      final InputStream stream = input;
      if (stream != null)
        WORKER_CLOSE.execute(
            () -> {
              try {
                stream.close();
              } catch (IOException ignored) {
              }
            });
    }
  }

  private static final ExecutorService WORKER_CLOSE = Executors.newSingleThreadExecutor();

  private static final class Journal implements CloudSnapshot.PublicationJournal {
    final Context context;
    final TransferQueue queue;
    final TransferQueue.Task task;
    final Run run;

    Journal(Context context, String id, TransferQueue queue, TransferQueue.Task task, Run run) {
      this.context = context;
      this.queue = queue;
      this.task = task;
      this.run = run;
    }

    @Override
    public byte[] load() throws IOException {
      run.check();
      return queue.loadPublication(context, task);
    }

    @Override
    public void save(byte[] bytes) throws IOException {
      run.check();
      queue.savePublication(context, task, bytes);
      run.check();
    }
  }

  static File publicationFile(Context context, String id) {
    if (!id.matches("[a-f0-9-]{36}")) throw new IllegalArgumentException("Invalid task ID");
    return new File(context.getNoBackupFilesDir(), "transfer-" + id + ".publication");
  }
}
