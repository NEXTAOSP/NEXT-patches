// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.appbackup.AppDataBackupRestoreManager;
import android.app.appbackup.BackupRecord;
import android.app.appbackup.BackupResult;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Local Shinkai archive workflows, independent of ZeroTier or a personal cloud pairing. */
public final class ApplicationArchivesActivity extends Activity {
    private static final int IMPORT = 1;
    private static final int EXPORT = 2;
    private final ExecutorService mWorker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean mBusy = new AtomicBoolean();
    private final List<Button> mActions = new ArrayList<>();
    private final Object mTransferLock = new Object();
    private volatile boolean mCancelled;
    private final List<Closeable> mTransfers = new ArrayList<>();
    private volatile Thread mRunning;
    private TextView mStatus;
    private Button mCancel;
    private String mExportId;
    private AppDataBackupRestoreManager mManager;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle(R.string.local_archives);
        if (state != null) mExportId = state.getString("export_id");
        final LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        final int pad = (int) (20 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        action(content, R.string.cloud_backup_apps, this::chooseApps);
        action(content, R.string.local_browse, this::browse);
        action(content, R.string.local_import, () -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*"), IMPORT));
        mCancel = new Button(this);
        mCancel.setText(android.R.string.cancel);
        mCancel.setEnabled(false);
        mCancel.setOnClickListener(v -> cancel());
        content.addView(mCancel);
        mStatus = new TextView(this);
        content.addView(mStatus);
        final ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
        mManager = getSystemService(AppDataBackupRestoreManager.class);
        if (mManager == null || checkSelfPermission("android.permission.APP_DATA_BACKUP")
                != PackageManager.PERMISSION_GRANTED
                || checkSelfPermission("android.permission.APP_DATA_RESTORE")
                != PackageManager.PERMISSION_GRANTED) {
            for (Button button : mActions) button.setEnabled(false);
            mStatus.setText(R.string.cloud_app_permission);
        }
    }

    private void action(LinearLayout content, int title, Runnable listener) {
        final Button button = new Button(this);
        button.setText(title);
        button.setOnClickListener(v -> listener.run());
        content.addView(button);
        mActions.add(button);
    }

    private void chooseApps() {
        job(() -> {
            final var apps = new ArrayList<>(mManager.getInstalledApps());
            apps.removeIf(app -> getPackageName().equals(app.getPackageName()));
            apps.sort(java.util.Comparator.comparing(app -> app.getPackageName()));
            return () -> {
                if (apps.isEmpty()) { mStatus.setText(R.string.cloud_app_none); return; }
                final String[] labels = apps.stream().map(app -> app.getLabel() + "\n"
                        + app.getPackageName()).toArray(String[]::new);
                final boolean[] selected = new boolean[apps.size()];
                new AlertDialog.Builder(this).setTitle(R.string.cloud_backup_apps)
                        .setMultiChoiceItems(labels, selected, (dialog, index, value) -> selected[index] = value)
                        .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                            final List<String> packages = new ArrayList<>();
                            for (int i = 0; i < selected.length; i++) {
                                if (selected[i]) packages.add(apps.get(i).getPackageName());
                            }
                            if (packages.isEmpty() || packages.size() > 128) {
                                mStatus.setText(R.string.cloud_app_select_limit); return;
                            }
                            passphrase(R.string.local_backup_explanation, password -> job(() -> {
                                final var bridge = new AppDataArchiveBridge(this);
                                int complete = 0, partial = 0, failed = 0;
                                for (String pkg : packages) {
                                    checkCancelled();
                                    try {
                                        final var record = bridge.backup(pkg, password);
                                        if (record.getState() == BackupRecord.STATE_OK) complete++;
                                        else partial++;
                                    } catch (InterruptedIOException cancelled) {
                                        checkCancelled(); failed++;
                                    } catch (IOException | RuntimeException error) { failed++; }
                                }
                                final String result = getString(R.string.local_backup_result,
                                        complete, partial, failed);
                                return () -> mStatus.setText(result);
                            }));
                        }).setNegativeButton(android.R.string.cancel, null).show();
            };
        });
    }

    private void browse() {
        job(() -> {
            final var records = new ArrayList<>(mManager.getAvailableBackups(AppDataArchiveBridge.DIRECTORY));
            records.sort(java.util.Comparator.comparingLong(BackupRecord::getTimestampMs).reversed());
            return () -> {
                if (records.isEmpty()) { mStatus.setText(R.string.local_empty); return; }
                final DateFormat date = DateFormat.getDateTimeInstance();
                final String[] names = records.stream().map(record -> record.getLabel() + "\n"
                        + record.getPackageName() + " · " + date.format(new java.util.Date(record.getTimestampMs()))
                        + (record.getState() == BackupRecord.STATE_OK ? "" : "\n"
                                + getString(R.string.cloud_app_partial_archive))).toArray(String[]::new);
                new AlertDialog.Builder(this).setTitle(R.string.local_browse)
                        .setItems(names, (dialog, index) -> archiveActions(records.get(index)))
                        .setNegativeButton(android.R.string.cancel, null).show();
            };
        });
    }

    private void archiveActions(BackupRecord record) {
        new AlertDialog.Builder(this).setTitle(record.getLabel())
                .setItems(new String[]{getString(R.string.cloud_app_restore),
                        getString(R.string.local_export), getString(R.string.local_delete)}, (dialog, index) -> {
                    if (index == 0) passphrase(R.string.cloud_app_restore_warning,
                            password -> confirmRestore(record, password));
                    else if (index == 1) {
                        mExportId = record.getId();
                        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                                .putExtra(Intent.EXTRA_TITLE, record.getPackageName() + "-" + record.getId() + ".vbak"), EXPORT);
                    } else new AlertDialog.Builder(this).setTitle(R.string.local_delete)
                            .setMessage(R.string.local_delete_confirmation)
                            .setPositiveButton(R.string.local_delete, (d, w) -> job(() -> {
                                if (!mManager.deleteBackup(record.getId(), AppDataArchiveBridge.DIRECTORY)) {
                                    throw new IOException("Cannot delete archive");
                                }
                                return () -> mStatus.setText(R.string.local_deleted);
                            })).setNegativeButton(android.R.string.cancel, null).show();
                }).show();
    }

    private void confirmRestore(BackupRecord record, String password) {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this).setTitle(R.string.cloud_app_restore)
                .setMessage(getString(R.string.cloud_app_restore_preview, record.getLabel(),
                        record.getPackageName(), record.getVersionName(), record.getVersionCode())
                        + "\n" + getString(R.string.cloud_app_restore_warning)
                        + (record.getState() == BackupRecord.STATE_OK ? "" : "\n"
                                + getString(R.string.cloud_app_partial_archive)))
                .setPositiveButton(R.string.cloud_restore, (dialog, which) -> job(() -> {
                    final var result = new AppDataArchiveBridge(this).restore(record.getId(), password);
                    final int message = result.isSuccess() ? R.string.cloud_app_restored
                            : result.getStatus() == BackupResult.STATUS_PARTIAL
                                    ? R.string.cloud_app_restore_partial : R.string.cloud_app_restore_failed;
                    return () -> mStatus.setText(message);
                })).setNegativeButton(android.R.string.cancel, null).show();
    }

    private interface PasswordAction { void run(String password); }
    private void passphrase(int explanation, PasswordAction action) {
        final EditText password = new EditText(this);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4096)});
        password.setHint(R.string.cloud_app_passphrase_hint);
        new AlertDialog.Builder(this).setTitle(R.string.local_archives).setMessage(explanation)
                .setView(password).setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    final String value = password.getText().toString(); password.setText(""); action.run(value);
                }).setNegativeButton(android.R.string.cancel, (dialog, which) -> password.setText("")).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        final String exportId = mExportId;
        if (request == EXPORT) mExportId = null;
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (request == EXPORT && exportId != null) job(() -> {
            final ParcelFileDescriptor archive = mManager.openBackup(exportId);
            if (archive == null) throw new IOException("Archive unavailable");
            try (InputStream input = track(new ParcelFileDescriptor.AutoCloseInputStream(archive));
                    OutputStream output = track(getContentResolver().openOutputStream(uri, "wt"))) {
                if (output == null) throw new IOException("Cannot open destination");
                copy(input, output);
            } finally { untrack(); }
            return () -> mStatus.setText(R.string.local_exported);
        });
        else if (request == IMPORT) passphrase(R.string.local_import_explanation, password -> job(() -> {
            final File staged = File.createTempFile("local-import-", ".vbak", getCacheDir());
            try {
                try (InputStream input = track(getContentResolver().openInputStream(uri));
                        FileOutputStream output = new FileOutputStream(staged)) {
                    copy(input, output); output.getFD().sync();
                } finally { untrack(); }
                checkCancelled();
                final String id;
                try (var descriptor = ParcelFileDescriptor.open(staged, ParcelFileDescriptor.MODE_READ_ONLY)) {
                    id = mManager.importBackup(descriptor, password);
                }
                final BackupRecord record = mManager.getBackupRecord(id, AppDataArchiveBridge.DIRECTORY);
                if (record == null) throw new IOException("Imported archive unavailable");
                return () -> confirmRestore(record, password);
            } finally { staged.delete(); }
        }));
    }

    private void copy(InputStream input, OutputStream output) throws IOException {
        final byte[] buffer = new byte[64 * 1024];
        long bytes = 0; int count;
        while ((count = input.read(buffer)) != -1) {
            checkCancelled(); bytes += count;
            if (bytes > AppDataArchiveBridge.MAX_BYTES) throw new IOException("Archive exceeds size limit");
            output.write(buffer, 0, count);
        }
        checkCancelled(); output.flush();
    }

    private <T extends Closeable> T track(T stream) throws IOException {
        if (stream == null) throw new IOException("Cannot open archive");
        synchronized (mTransferLock) {
            if (mCancelled) { stream.close(); throw new InterruptedIOException("Cancelled"); }
            mTransfers.add(stream);
        }
        return stream;
    }
    private void untrack() { synchronized (mTransferLock) { mTransfers.clear(); } }
    private void checkCancelled() throws InterruptedIOException {
        if (mCancelled || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Cancelled");
    }
    private void cancel() {
        mCancelled = true;
        synchronized (mTransferLock) {
            for (Closeable transfer : mTransfers) {
                try { transfer.close(); } catch (IOException ignored) {}
            }
        }
        final Thread running = mRunning;
        if (running != null) running.interrupt();
    }
    private interface Work { Runnable run() throws Exception; }
    private void job(Work work) {
        if (!mBusy.compareAndSet(false, true)) return;
        mCancelled = false;
        for (Button button : mActions) button.setEnabled(false);
        mCancel.setEnabled(true); mStatus.setText(R.string.local_working);
        mWorker.submit(() -> {
            mRunning = Thread.currentThread();
            Runnable update;
            try { checkCancelled(); update = work.run(); }
            catch (Exception error) { update = () -> mStatus.setText(R.string.local_failed); }
            finally { mRunning = null; }
            final Runnable result = update;
            runOnUiThread(() -> {
                mBusy.set(false);
                if (isFinishing() || isDestroyed()) return;
                for (Button button : mActions) button.setEnabled(true);
                mCancel.setEnabled(false);
                if (mCancelled) mStatus.setText(R.string.local_cancelled); else result.run();
            });
        });
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state); state.putString("export_id", mExportId);
    }
    @Override protected void onDestroy() {
        cancel(); mWorker.shutdownNow(); super.onDestroy();
    }
}
