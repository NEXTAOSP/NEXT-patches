// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.os.Build;
import android.content.pm.PackageManager;
import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Persistent file upload queue. No transfer lifetime is tied to this Activity. */
public final class TransfersActivity extends InterconnectActivity {
  private static final int SELECT = 1;
  private static final int SELECT_PLAN = 2;
  private static final int SAVE_DOWNLOAD = 3;
  private static final int MEDIA_PERMISSION = 4;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private TransferQueue queue;
  private TextView status;
  private LinearLayout rows;
  private boolean busy;
  private boolean refreshOnStart;
  private Button add;
  private Button refresh;
  private Button clear;
  private Button plan;
  private Button generatedPlan;
  private Button mediaPlan;
  private Button appPlan;
  private String pendingSaveTask;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    setTitle(R.string.transfer_title);
    if (state != null) pendingSaveTask = state.getString("pending_save_task");
    queue = new TransferQueue(this);
    final LinearLayout content = column();
    final LinearLayout actions = section(content, R.string.ui_transfer_actions);
    final LinearLayout plans = section(content, R.string.ui_plans);
    add =
        button(
            actions,
            R.string.transfer_add,
            () ->
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    SELECT));
    plan =
        button(
            plans,
            R.string.backup_plan_add,
            () ->
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    SELECT_PLAN));
    generatedPlan = button(plans, R.string.backup_plan_generated, this::chooseGeneratedPlan);
    mediaPlan = button(plans, R.string.backup_plan_media_enable, this::toggleMediaPlan);
    appPlan = button(plans, R.string.backup_plan_apps, this::chooseAppPlan);
    refresh = button(actions, R.string.transfer_refresh, this::refresh);
    clear =
        button(
            actions,
            R.string.transfer_clear,
            () ->
                run(
                    () -> {
                      queue.clearFinished(this);
                    }));
    status = new TextView(this);
    statusText(status);
    content.addView(status);
    rows = new LinearLayout(this);
    rows.setOrientation(LinearLayout.VERTICAL);
    content.addView(rows);
    showPage(content);
    refresh();
  }

  @Override
  protected void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    state.putString("pending_save_task", pendingSaveTask);
  }

  @Override
  protected void onStart() {
    super.onStart();
    if (refreshOnStart && !busy) refresh();
    refreshOnStart = true;
  }

  private Button button(LinearLayout parent, int label, Runnable action) {
    final Button button = new Button(this);
    styleButton(button);
    button.setText(label);
    button.setOnClickListener(v -> action.run());
    parent.addView(button);
    return button;
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request == SAVE_DOWNLOAD) {
      if (result == RESULT_OK && data != null && data.getData() != null && pendingSaveTask != null) {
        final Uri target = data.getData();
        final String id = pendingSaveTask;
        pendingSaveTask = null;
        run(() -> saveDownload(id, target));
      } else pendingSaveTask = null;
      return;
    }
    if ((request != SELECT && request != SELECT_PLAN)
        || result != RESULT_OK
        || data == null
        || data.getData() == null) return;
    if (request == SELECT_PLAN) {
      new AlertDialog.Builder(this)
          .setTitle(R.string.backup_plan_add)
          .setItems(
              new String[] {
                getString(R.string.backup_plan_6h),
                getString(R.string.backup_plan_daily),
                getString(R.string.backup_plan_weekly)
              },
              (dialog, index) -> addSelection(data, new int[] {6, 24, 168}[index]))
          .setNegativeButton(android.R.string.cancel, null)
          .show();
    } else addSelection(data, 0);
  }

  private void chooseGeneratedPlan() {
    final String[] sources = {BackupSource.SETTINGS, BackupSource.HOME, BackupSource.LOCK};
    final String[] labels = {
      getString(R.string.cloud_backup_settings),
      getString(R.string.backup_plan_home),
      getString(R.string.backup_plan_lock)
    };
    new AlertDialog.Builder(this)
        .setTitle(R.string.backup_plan_generated)
        .setItems(
            labels,
            (dialog, source) -> {
              new AlertDialog.Builder(this)
                  .setTitle(labels[source])
                  .setItems(
                      new String[] {
                        getString(R.string.backup_plan_6h),
                        getString(R.string.backup_plan_daily),
                        getString(R.string.backup_plan_weekly)
                      },
                      (d, interval) ->
                          run(
                              () ->
                                  queue.addGeneratedPlan(
                                      this,
                                      sources[source],
                                      labels[source],
                                      new int[] {6, 24, 168}[interval])))
                  .setNegativeButton(android.R.string.cancel, null)
                  .show();
            })
        .setNegativeButton(android.R.string.cancel, null)
        .show();
  }

  private void addSelection(Intent data, int hours) {
    final Uri uri = data.getData();
    run(
        () -> {
          if (!"content".equals(uri.getScheme())
              || (data.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) == 0
              || (data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0) {
            throw new IOException("Provider does not support durable file access");
          }
          String name = getString(R.string.cloud_unknown_document);
          try (var cursor =
              getContentResolver()
                  .query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0))
              name = cursor.getString(0);
          }
          if (hours == 0) queue.enqueueCurrent(this, uri, name);
          else queue.addCurrentPlan(this, uri, name, hours);
          BackupScheduleService.reconcile(this);
        });
  }

  private interface Action {
    void run() throws Exception;
  }

  private void run(Action action) {
    if (busy) return;
    busy = true;
    enable(false);
    worker.execute(
        () -> {
          boolean failed = false;
          List<TransferQueue.Task> tasks = List.of();
          List<TransferQueue.Plan> plans = List.of();
          try {
            action.run();
            queue.pruneGeneratedSources(this);
            queue.pruneDownloads(this);
            BackupScheduleService.reconcile(this);
            tasks = queue.list();
            plans = queue.plans();
          } catch (Exception error) {
            failed = true;
          }
          final List<TransferQueue.Task> loaded = tasks;
          final List<TransferQueue.Plan> loadedPlans = plans;
          final boolean error = failed;
          runOnUiThread(
              () -> {
                busy = false;
                if (isDestroyed() || isFinishing()) return;
                enable(true);
                if (error) {
                  status.setText(R.string.transfer_failed);
                  return;
                }
                status.setText(R.string.transfer_explanation);
                render(loaded, loadedPlans);
              });
        });
  }

  private void enable(boolean enabled) {
    add.setEnabled(enabled);
    refresh.setEnabled(enabled);
    clear.setEnabled(enabled);
    plan.setEnabled(enabled);
    generatedPlan.setEnabled(enabled);
    mediaPlan.setEnabled(enabled);
    appPlan.setEnabled(enabled);
    for (int i = 0; i < rows.getChildCount(); i++) rows.getChildAt(i).setEnabled(enabled);
  }

  private void refresh() {
    run(() -> {});
  }

  private void render(List<TransferQueue.Task> tasks, List<TransferQueue.Plan> plans) {
    rows.removeAllViews();
    final TextView heading = new TextView(this);
    heading.setText(R.string.backup_plan_explanation);
    rows.addView(heading);
    final TextView media = new TextView(this);
    media.setText(
        getString(
            R.string.backup_plan_media_status,
            getString(
                MediaBackupSchedule.enabled(this)
                    ? R.string.backup_plan_media_pause
                    : R.string.backup_plan_media_enable)));
    rows.addView(media);
    mediaPlan.setText(
        MediaBackupSchedule.enabled(this)
            ? R.string.backup_plan_media_pause
            : R.string.backup_plan_media_enable);
    for (var plan : plans) {
      final Button row = new Button(this);
      styleButton(row);
      final String next =
          plan.enabled()
              ? getString(
                  R.string.backup_plan_next,
                  java.text.DateFormat.getDateTimeInstance()
                      .format(new java.util.Date(plan.nextDue())))
              : getString(R.string.backup_plan_disabled);
      row.setText(getString(R.string.backup_plan_row, plan.name(), plan.hours(), next));
      row.setOnClickListener(
          v -> {
            if (busy) return;
            new AlertDialog.Builder(this)
                .setTitle(plan.name())
                .setItems(
                    new String[] {
                      getString(
                          plan.enabled()
                              ? R.string.backup_plan_pause
                              : R.string.backup_plan_enable),
                      getString(R.string.backup_plan_remove)
                    },
                    (dialog, which) -> {
                      if (which == 0)
                        run(() -> queue.changePlan(this, plan.id(), !plan.enabled(), false));
                      else
                        new AlertDialog.Builder(this)
                            .setTitle(R.string.backup_plan_remove)
                            .setMessage(R.string.backup_plan_remove_confirmation)
                            .setPositiveButton(
                                R.string.backup_plan_remove,
                                (d, w) -> run(() -> queue.changePlan(this, plan.id(), false, true)))
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                    })
                .show();
          });
      rows.addView(row);
    }
    for (var task : tasks) {
      final Button row = new Button(this);
      styleButton(row);
      row.setText(task.name() + "\n" + getString(stateLabel(task)));
      row.setOnClickListener(
          v -> {
            if (busy || task.state().equals("cancelled")) return;
            if (task.state().equals("complete")) {
              if (RestoreSource.valid(task.uri())) finishDownload(task);
              return;
            }
            final boolean runnable = task.state().equals("paused") || task.state().equals("failed");
            new AlertDialog.Builder(this)
                .setTitle(task.name())
                .setItems(
                    new String[] {
                      getString(runnable ? R.string.transfer_resume : R.string.transfer_pause),
                      getString(R.string.transfer_cancel)
                    },
                    (dialog, which) ->
                        run(
                            () -> {
                              queue.change(
                                  task.id(),
                                  which == 1 ? "cancelled" : runnable ? "pending" : "paused");
                              if (which == 0 && runnable) TransferJobService.schedule(this);
                            }))
                .show();
          });
      rows.addView(row);
    }
    if (tasks.isEmpty()) {
      final TextView empty = new TextView(this);
      empty.setText(R.string.transfer_empty);
      rows.addView(empty);
    }
  }

  private int stateLabel(TransferQueue.Task task) {
    if (RestoreSource.valid(task.uri())) {
      return switch (task.state()) {
        case "pending" -> R.string.transfer_pending;
        case "running" -> R.string.transfer_download_running;
        case "paused" -> R.string.transfer_paused;
        case "complete" -> R.string.transfer_download_complete;
        case "cancelled" -> R.string.transfer_cancelled;
        default -> R.string.transfer_source_failed;
      };
    }
    return switch (task.state()) {
      case "pending" -> R.string.transfer_pending;
      case "running" -> R.string.transfer_running;
      case "paused" -> R.string.transfer_paused;
      case "complete" -> R.string.transfer_complete;
      case "cancelled" -> R.string.transfer_cancelled;
      default -> R.string.transfer_source_failed;
    };
  }


  private void toggleMediaPlan() {
    if (MediaBackupSchedule.enabled(this)) {
      run(() -> MediaBackupSchedule.disable(this));
      return;
    }
    if (Build.VERSION.SDK_INT >= 33 && !MediaBackupSchedule.hasPermission(this)) {
      requestPermissions(
          new String[] {Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO},
          MEDIA_PERMISSION);
      return;
    }
    run(
        () -> {
          MediaBackupSchedule.enable(this);
          BackupScheduleService.reconcile(this);
        });
  }

  @Override
  public void onRequestPermissionsResult(int request, String[] permissions, int[] granted) {
    super.onRequestPermissionsResult(request, permissions, granted);
    if (request != MEDIA_PERMISSION) return;
    if (MediaBackupSchedule.hasPermission(this)) {
      run(
          () -> {
            MediaBackupSchedule.enable(this);
            BackupScheduleService.reconcile(this);
          });
    } else status.setText(R.string.backup_plan_media_permission);
  }

  private void chooseAppPlan() {
    if (checkSelfPermission("android.permission.APP_DATA_BACKUP")
        != PackageManager.PERMISSION_GRANTED) {
      status.setText(R.string.cloud_app_permission);
      return;
    }
    if (busy) return;
    busy = true;
    enable(false);
    worker.execute(
        () -> {
          try {
            final var manager =
                getSystemService(android.app.appbackup.AppDataBackupRestoreManager.class);
            if (manager == null) throw new IOException("Application backup service unavailable");
            final var applications = new java.util.ArrayList<>(manager.getInstalledApps());
            applications.removeIf(app -> getPackageName().equals(app.getPackageName()));
            applications.sort(
                java.util.Comparator.comparing(
                    android.app.appbackup.AppBackupInfo::getLabel, String.CASE_INSENSITIVE_ORDER));
            runOnUiThread(
                () -> {
                  busy = false;
                  enable(true);
                  if (isDestroyed() || isFinishing()) return;
                  if (applications.isEmpty()) {
                    status.setText(R.string.cloud_app_none);
                    return;
                  }
                  final String[] labels =
                      applications.stream()
                          .map(app -> app.getLabel() + "\n" + app.getPackageName())
                          .toArray(String[]::new);
                  new AlertDialog.Builder(this)
                      .setTitle(R.string.backup_plan_apps)
                      .setItems(
                          labels,
                          (dialog, index) -> choosePlanInterval(
                              applications.get(index).getLabel(),
                              BackupSource.APP_PREFIX + applications.get(index).getPackageName()))
                      .setNegativeButton(android.R.string.cancel, null)
                      .show();
                });
          } catch (Exception error) {
            runOnUiThread(
                () -> {
                  busy = false;
                  enable(true);
                  if (!isDestroyed() && !isFinishing()) status.setText(R.string.transfer_failed);
                });
          }
        });
  }

  private void choosePlanInterval(String name, String source) {
    new AlertDialog.Builder(this)
        .setTitle(name)
        .setItems(
            new String[] {
              getString(R.string.backup_plan_6h),
              getString(R.string.backup_plan_daily),
              getString(R.string.backup_plan_weekly)
            },
            (dialog, interval) ->
                run(
                    () ->
                        queue.addGeneratedPlan(
                            this, source, name, new int[] {6, 24, 168}[interval])))
        .setNegativeButton(android.R.string.cancel, null)
        .show();
  }

  private void finishDownload(TransferQueue.Task task) {
    try {
      if (!RestoreSource.needsManualFinish(task.uri())) return;
      if (AppDataArchiveBridge.TYPE.equals(RestoreSource.type(task.uri()))) {
        inspectDownload(task);
        return;
      }
      pendingSaveTask = task.id();
      startActivityForResult(
          new Intent(Intent.ACTION_CREATE_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("application/octet-stream")
              .putExtra(Intent.EXTRA_TITLE, task.name()),
          SAVE_DOWNLOAD);
    } catch (java.io.IOException error) {
      status.setText(R.string.transfer_failed);
    }
  }

  private void inspectDownload(TransferQueue.Task task) throws java.io.IOException {
    final java.io.File staged = TransferQueue.downloadFile(this, task.id());
    if (!staged.isFile()) throw new java.io.IOException("Downloaded archive missing");
    final android.widget.EditText password = new android.widget.EditText(this);
    password.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    password.setHint(R.string.cloud_app_passphrase_hint);
    new AlertDialog.Builder(this)
        .setTitle(R.string.transfer_import_app)
        .setMessage(R.string.cloud_app_import_explanation)
        .setView(password)
        .setPositiveButton(
            R.string.cloud_app_inspect,
            (dialog, which) -> {
              final String passphrase = password.getText().toString();
              password.setText("");
              run(
                  () -> {
                    final var manager =
                        getSystemService(android.app.appbackup.AppDataBackupRestoreManager.class);
                    if (manager == null)
                      throw new IOException("Application backup service unavailable");
                    final String archiveId;
                    try (var descriptor =
                        android.os.ParcelFileDescriptor.open(
                            staged, android.os.ParcelFileDescriptor.MODE_READ_ONLY)) {
                      archiveId = manager.importBackup(descriptor, passphrase);
                    }
                    final var record =
                        manager.getBackupRecord(archiveId, AppDataArchiveBridge.DIRECTORY);
                    if (record == null) throw new IOException("Imported archive unavailable");
                    runOnUiThread(() -> confirmImportedRestore(record, passphrase));
                  });
            })
        .setNegativeButton(android.R.string.cancel, null)
        .show();
  }

  private void confirmImportedRestore(
      android.app.appbackup.BackupRecord record, String passphrase) {
    if (isDestroyed() || isFinishing()) return;
    new AlertDialog.Builder(this)
        .setTitle(R.string.cloud_app_restore)
        .setMessage(
            getString(
                    R.string.cloud_app_restore_preview,
                    record.getLabel(),
                    record.getPackageName(),
                    record.getVersionName(),
                    record.getVersionCode())
                + "\n"
                + getString(R.string.cloud_app_restore_warning))
        .setPositiveButton(
            R.string.cloud_restore,
            (dialog, which) ->
                run(
                    () -> {
                      final var result = new AppDataArchiveBridge(this).restore(record.getId(), passphrase);
                      if (!result.isSuccess()) throw new IOException("Application restore failed");
                    }))
        .setNegativeButton(android.R.string.cancel, null)
        .show();
  }

  private void saveDownload(String id, Uri target) throws Exception {
    final java.io.File staged = TransferQueue.downloadFile(this, id);
    if (!staged.isFile()) throw new IOException("Downloaded file missing");
    try (var input = new java.io.FileInputStream(staged);
        var output = getContentResolver().openOutputStream(target, "wt")) {
      if (output == null) throw new IOException("Cannot open restore destination");
      final byte[] buffer = new byte[64 * 1024];
      int size;
      while ((size = input.read(buffer)) > 0) output.write(buffer, 0, size);
    }
  }

  @Override
  protected void onDestroy() {
    worker.shutdownNow();
    super.onDestroy();
  }
}
