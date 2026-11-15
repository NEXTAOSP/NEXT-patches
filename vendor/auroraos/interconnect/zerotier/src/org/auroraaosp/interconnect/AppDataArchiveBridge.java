// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.appbackup.AppDataBackupRestoreManager;
import android.app.appbackup.BackupRecord;
import android.app.appbackup.BackupResult;
import android.app.appbackup.IBackupProgressCallback;
import android.app.appbackup.IRestoreProgressCallback;
import android.content.Context;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Waits on operation callbacks; operation tokens are never treated as archive identities. */
final class AppDataArchiveBridge {
    static final String TYPE = "application-archive";
    static final long MAX_BYTES = 8L * 1024 * 1024 * 1024;
    static final String DIRECTORY = "/sdcard/AppDataBackup";
    private static final long TIMEOUT_MINUTES = 30;
    private final AppDataBackupRestoreManager manager;

    AppDataArchiveBridge(Context context) throws IOException {
        manager = context.getSystemService(AppDataBackupRestoreManager.class);
        if (manager == null) throw new IOException("Application backup service unavailable");
    }

    BackupRecord backup(String packageName, String passphrase) throws IOException {
        final CountDownLatch finished = new CountDownLatch(1);
        final var result = new AtomicReference<BackupResult>();
        final var record = new AtomicReference<BackupRecord>();
        final String operation = manager.backupPackages(List.of(packageName), DIRECTORY, true,
                new IBackupProgressCallback.Stub() {
                    @Override public void onBackupStarted(String token, int total) {}
                    @Override public void onPackageBackupStarted(String token, String pkg,
                            int current, int total) {}
                    @Override public void onPackageBackupFinished(String token, String pkg,
                            BackupResult status) {}
                    @Override public void onPackageBackupCreated(String token, String pkg,
                            BackupRecord archive) {
                        if (archive != null && packageName.equals(pkg)
                                && packageName.equals(archive.getPackageName())) {
                            record.set(archive);
                        }
                    }
                    @Override public void onBackupFinished(String token, BackupResult status) {
                        result.set(status);
                        finished.countDown();
                    }
                    @Override public void onBackupCancelled(String token) {
                        result.set(BackupResult.cancelled());
                        finished.countDown();
                    }
                }, passphrase, AppDataBackupRestoreManager.COMPONENT_ALL, 0);
        await(operation, finished);
        if (result.get() == null || result.get().getStatus() == BackupResult.STATUS_FAILED
                || record.get() == null) {
            throw new IOException("Application backup did not produce an archive");
        }
        return record.get();
    }

    BackupResult restore(String archiveId, String passphrase) throws IOException {
        final CountDownLatch finished = new CountDownLatch(1);
        final var result = new AtomicReference<BackupResult>();
        final String operation = manager.restorePackages(List.of(archiveId), DIRECTORY,
                new IRestoreProgressCallback.Stub() {
                    @Override public void onRestoreStarted(String token, int total) {}
                    @Override public void onPackageRestoreStarted(String token, String pkg,
                            int current, int total) {}
                    @Override public void onPackageDataRestoring(String token, String pkg) {}
                    @Override public void onPackageRestoreFinished(String token, String pkg,
                            BackupResult status) {}
                    @Override public void onRestoreFinished(String token, BackupResult status) {
                        result.set(status);
                        finished.countDown();
                    }
                    @Override public void onRestoreCancelled(String token) {
                        result.set(BackupResult.cancelled());
                        finished.countDown();
                    }
                }, passphrase, AppDataBackupRestoreManager.COMPONENT_ALL);
        await(operation, finished);
        if (result.get() == null) throw new IOException("No application restore result");
        return result.get();
    }

    private void await(String operation, CountDownLatch finished) throws IOException {
        if (operation == null || operation.isEmpty()) throw new IOException("Operation not started");
        try {
            if (!finished.await(TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
                final IOException timeout = new IOException("Application operation timed out");
                try { manager.cancelOperation(operation); }
                catch (RuntimeException failure) { timeout.addSuppressed(failure); }
                throw timeout;
            }
        } catch (InterruptedException interrupted) {
            final var cancelled = new InterruptedIOException("Application operation cancelled");
            cancelled.initCause(interrupted);
            try { manager.cancelOperation(operation); }
            catch (RuntimeException failure) { cancelled.addSuppressed(failure); }
            finally { Thread.currentThread().interrupt(); }
            throw cancelled;
        }
    }
}
