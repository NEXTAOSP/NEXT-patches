// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Single-process, atomic journal. Attempt IDs prevent stale worker results after pause/cancel. */
final class TransferQueue {
  static final Object LOCK = new Object();
  private static final int MAX_BYTES = 512 * 1024;
  private static final int MAX_TASKS = 128;
  private static final Set<String> STATES =
      Set.of("pending", "running", "paused", "failed", "complete", "cancelled");
  private final AtomicFile file;

  record Task(
      String id,
      String profile,
      String uri,
      String name,
      String state,
      String attempt,
      long created,
      String snapshot,
      String type) {}

  record Plan(
      String id,
      String profile,
      String uri,
      String name,
      int hours,
      long nextDue,
      boolean enabled,
      String lastTask) {}

  private static final class State {
    final List<Task> tasks = new ArrayList<>();
    final List<Plan> plans = new ArrayList<>();
  }

  private static Task task(
      String id,
      String profile,
      String uri,
      String name,
      String state,
      String attempt,
      long created,
      String snapshot,
      String type) {
    return new Task(id, profile, uri, name, state, attempt, created, snapshot, type);
  }

  private static Task withState(Task current, String state, String attempt, String snapshot) {
    return task(
        current.id,
        current.profile,
        current.uri,
        current.name,
        state,
        attempt,
        current.created,
        snapshot,
        current.type);
  }


  TransferQueue(Context context) {
    file = new AtomicFile(new File(context.getNoBackupFilesDir(), "vault-transfer-queue.json"));
  }

  List<Task> list() throws IOException {
    synchronized (LOCK) {
      return List.copyOf(read());
    }
  }

  void saveProfile(TransferProfile profile, Context context)
      throws IOException, java.security.GeneralSecurityException {
    synchronized (LOCK) {
      for (Task task : read()) {
        if (!Set.of("complete", "cancelled").contains(task.state)
            && !task.profile.equals(profile.identity)) {
          throw new IOException("Finish or cancel existing transfers before changing profile");
        }
      }
      for (Plan plan : readState().plans) {
        if (!plan.profile.equals(profile.identity)) {
          throw new IOException("Remove existing backup plans before changing profile");
        }
      }
      MediaBackupSchedule.checkProfile(context, profile.identity);
      profile.save(context);
    }
  }

  void cancelAll() throws IOException {
    synchronized (LOCK) {
      final List<Task> tasks = read();
      for (int i = 0; i < tasks.size(); i++) {
        final Task task = tasks.get(i);
        if (!task.state.equals("complete"))
          tasks.set(i, withState(task, "cancelled", "", ""));
      }
      final State state = readState();
      state.tasks.clear();
      state.tasks.addAll(tasks);
      state.plans.clear();
      writeState(state);
    }
  }

  void enqueueCurrent(Context context, Uri uri, String name)
      throws IOException, java.security.GeneralSecurityException, JSONException {
    enqueueCurrent(context, uri, name, "");
  }

  void enqueueCurrent(Context context, Uri uri, String name, String type)
      throws IOException, java.security.GeneralSecurityException, JSONException {
    synchronized (LOCK) {
      final TransferProfile profile = TransferProfile.read(context);
      final boolean alreadyGranted =
          context.getContentResolver().getPersistedUriPermissions().stream()
              .anyMatch(p -> p.getUri().equals(uri) && p.isReadPermission());
      context
          .getContentResolver()
          .takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
      try {
        enqueue(profile.identity, uri, name, type);
      } catch (IOException | RuntimeException failure) {
        if (!alreadyGranted
            && read().stream().noneMatch(t -> t.uri.equals(uri.toString()))
            && readState().plans.stream().noneMatch(p -> p.uri.equals(uri.toString()))) {
          try {
            context
                .getContentResolver()
                .releasePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
          } catch (SecurityException ignored) {
          }
        }
        throw failure;
      }
    }
  }

  void enqueue(String profile, Uri uri, String name) throws IOException {
    enqueue(profile, uri, name, "");
  }

  void enqueue(String profile, Uri uri, String name, String type) throws IOException {
    if (!profile.matches("[a-f0-9]{64}")
        || !BackupSource.validPlan(uri.toString())
        || uri.toString().length() > 8192
        || name.isEmpty()
        || name.length() > 255
        || !BackupSource.consistentType(uri.toString(), type)) {
      throw new IOException("Invalid transfer input");
    }
    synchronized (LOCK) {
      final List<Task> tasks = read();
      if (tasks.size() >= MAX_TASKS) throw new IOException("Transfer queue full");
      tasks.add(
          task(
              UUID.randomUUID().toString(),
              profile,
              uri.toString(),
              name,
              "pending",
              "",
              System.currentTimeMillis(),
              "",
              type == null ? "" : type));
      write(tasks);
    }
  }

  boolean enqueueRestore(String profile, String snapshot, String name, String type, String dest)
      throws IOException {
    final String uri = RestoreSource.encode(snapshot, type, dest == null ? "" : dest);
    if (!profile.matches("[a-f0-9]{64}") || name.isEmpty() || name.length() > 255) {
      throw new IOException("Invalid restore input");
    }
    synchronized (LOCK) {
      final List<Task> tasks = read();
      for (Task current : tasks) {
        if (current.uri.equals(uri)
            && current.profile.equals(profile)
            && !Set.of("complete", "cancelled").contains(current.state)) {
          return true;
        }
      }
      if (tasks.size() >= MAX_TASKS) return false;
      tasks.add(
          task(
              UUID.randomUUID().toString(),
              profile,
              uri,
              name,
              "pending",
              "",
              System.currentTimeMillis(),
              "",
              ""));
      write(tasks);
      return true;
    }
  }

  /** Scanner retries the same reserved task after process death without duplicating it. */
  void enqueueGenerated(Context context, String source, String name)
      throws IOException, java.security.GeneralSecurityException, JSONException {
    if (!BackupSource.generated(source)) throw new IOException("Unsupported generated source");
    synchronized (LOCK) {
      enqueue(TransferProfile.read(context).identity, Uri.parse(source), name, "");
    }
  }

  boolean enqueueRestore(Context context, String snapshot, String name, String type, String dest)
      throws IOException, java.security.GeneralSecurityException, JSONException {
    synchronized (LOCK) {
      return enqueueRestore(TransferProfile.read(context).identity, snapshot, name, type, dest);
    }
  }

  boolean enqueueMedia(String id, String profile, String source, String name) throws IOException {
    if (!id.matches("[a-f0-9-]{36}") || !profile.matches("[a-f0-9]{64}")
        || !MediaBackupSchedule.validSource(source) || name.isEmpty() || name.length() > 255)
      throw new IOException("Invalid media task");
    synchronized (LOCK) {
      final List<Task> tasks = read();
      for (Task task : tasks) {
        if (!task.id.equals(id)) continue;
        if (!task.profile.equals(profile) || !task.uri.equals(source) || !task.name.equals(name))
          throw new IOException("Media task identity conflict");
        return true;
      }
      if (tasks.size() >= MAX_TASKS) return false;
      tasks.add(task(id, profile, source, name, "pending", "", System.currentTimeMillis(), "", ""));
      write(tasks);
      return true;
    }
  }

  Task claim(String profile) throws IOException {
    synchronized (LOCK) {
      final List<Task> tasks = read();
      for (int i = 0; i < tasks.size(); i++) {
        final Task task = tasks.get(i);
        if (!task.profile.equals(profile) || !task.state.equals("pending")) continue;
        final Task claimed = withState(task, "running", UUID.randomUUID().toString(), "");
        tasks.set(i, claimed);
        write(tasks);
        return claimed;
      }
      return null;
    }
  }

  void finish(Task owned, String state, String snapshot) throws IOException {
    if (!Set.of("complete", "failed", "pending").contains(state)
        || (!snapshot.isEmpty() && !snapshot.matches("[a-f0-9]{64}"))) {
      throw new IOException("Invalid transfer result");
    }
    synchronized (LOCK) {
      final List<Task> tasks = read();
      for (int i = 0; i < tasks.size(); i++) {
        final Task current = tasks.get(i);
        if (current.id.equals(owned.id)
            && current.state.equals("running")
            && current.attempt.equals(owned.attempt)) {
          tasks.set(i, withState(current, state, "", snapshot));
          write(tasks);
          return;
        }
      }
    }
  }

  boolean owns(Task owned) throws IOException {
    synchronized (LOCK) {
      return read().stream()
          .anyMatch(
              t ->
                  t.id.equals(owned.id)
                      && t.state.equals("running")
                      && t.attempt.equals(owned.attempt));
    }
  }

  byte[] loadPublication(Context context, Task owned) throws IOException {
    synchronized (LOCK) {
      if (!owns(owned)) throw new java.io.InterruptedIOException("Task no longer active");
      final AtomicFile publication =
          new AtomicFile(TransferJobService.publicationFile(context, owned.id));
      try (var input = publication.openRead()) {
        final byte[] bytes = input.readNBytes(12 * 1024 * 1024 + 1);
        if (bytes.length > 12 * 1024 * 1024) throw new IOException("Publication journal too large");
        return bytes;
      } catch (java.io.FileNotFoundException missing) {
        if (publication.getBaseFile().exists()) throw missing;
        return null;
      }
    }
  }

  void savePublication(Context context, Task owned, byte[] bytes) throws IOException {
    if (bytes.length == 0 || bytes.length > 12 * 1024 * 1024)
      throw new IOException("Invalid publication size");
    synchronized (LOCK) {
      if (!owns(owned)) throw new java.io.InterruptedIOException("Task no longer active");
      final AtomicFile publication =
          new AtomicFile(TransferJobService.publicationFile(context, owned.id));
      final FileOutputStream output = publication.startWrite();
      try {
        output.write(bytes);
        publication.finishWrite(output);
      } catch (IOException failed) {
        publication.failWrite(output);
        throw failed;
      }
    }
  }

  void change(String id, String state) throws IOException {
    if (!Set.of("pending", "paused", "cancelled").contains(state))
      throw new IOException("Invalid task action");
    synchronized (LOCK) {
      final List<Task> tasks = read();
      for (int i = 0; i < tasks.size(); i++) {
        final Task task = tasks.get(i);
        if (!task.id.equals(id)) continue;
        if (task.state.equals("complete") || task.state.equals("cancelled")) return;
        tasks.set(i, withState(task, state, "", ""));
        write(tasks);
        return;
      }
    }
  }

  /** Called once by the job owner before claiming tasks after a process/job restart. */
  void recover() throws IOException {
    synchronized (LOCK) {
      final List<Task> tasks = read();
      boolean changed = false;
      for (int i = 0; i < tasks.size(); i++) {
        final Task task = tasks.get(i);
        if (task.state.equals("running")) {
          tasks.set(i, withState(task, "pending", "", ""));
          changed = true;
        }
      }
      if (changed) write(tasks);
    }
  }

  void clearFinished(Context context) throws IOException {
    clearFinished(context, false);
  }

  void clearMediaFinished(Context context) throws IOException {
    clearFinished(context, true);
  }

  private void clearFinished(Context context, boolean mediaOnly) throws IOException {
    synchronized (LOCK) {
      final List<Task> tasks = read();
      final List<Task> removed = new ArrayList<>(tasks);
      MediaBackupSchedule.recordFinished(context, tasks);
      tasks.removeIf(t -> (t.state.equals("complete") || t.state.equals("cancelled"))
          && (!mediaOnly || MediaBackupSchedule.validSource(t.uri)));
      write(tasks);
      pruneGeneratedSources(context);
      pruneDownloads(context);
      for (Task task : removed) {
        if (tasks.stream().anyMatch(t -> t.id.equals(task.id))) continue;
        new AtomicFile(TransferJobService.publicationFile(context, task.id)).delete();
        if ("content".equals(Uri.parse(task.uri).getScheme())
            && tasks.stream().noneMatch(t -> t.uri.equals(task.uri))
            && readState().plans.stream().noneMatch(p -> p.uri.equals(task.uri))) {
          try {
            context
                .getContentResolver()
                .releasePersistableUriPermission(
                    Uri.parse(task.uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
          } catch (SecurityException ignored) {
          }
        }
      }
    }
  }

  List<Plan> plans() throws IOException {
    synchronized (LOCK) {
      return List.copyOf(readState().plans);
    }
  }

  void addCurrentPlan(Context context, Uri uri, String name, int hours)
      throws IOException, java.security.GeneralSecurityException, JSONException {
    synchronized (LOCK) {
      final TransferProfile profile = TransferProfile.read(context);
      final boolean granted =
          context.getContentResolver().getPersistedUriPermissions().stream()
              .anyMatch(p -> p.getUri().equals(uri) && p.isReadPermission());
      context
          .getContentResolver()
          .takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
      try {
        addPlan(profile.identity, uri, name, hours, System.currentTimeMillis());
      } catch (IOException | RuntimeException failed) {
        final State state = readState();
        if (!granted
            && state.tasks.stream().noneMatch(t -> t.uri.equals(uri.toString()))
            && state.plans.stream().noneMatch(p -> p.uri.equals(uri.toString()))) {
          try {
            context
                .getContentResolver()
                .releasePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
          } catch (SecurityException ignored) {
          }
        }
        throw failed;
      }
    }
  }

  void addGeneratedPlan(Context context, String source, String name, int hours)
      throws IOException, java.security.GeneralSecurityException, JSONException {
    if (!BackupSource.generated(source)) throw new IOException("Unsupported generated source");
    synchronized (LOCK) {
      final TransferProfile profile = TransferProfile.read(context);
      addPlan(profile.identity, Uri.parse(source), name, hours, System.currentTimeMillis());
    }
  }

  /** Ownership check and atomic rename share cancellation's lock. */
  File generatedSource(Context context, Task owned, File candidate) throws IOException {
    synchronized (LOCK) {
      if (!BackupSource.generated(owned.uri) || !owns(owned)) {
        throw new java.io.InterruptedIOException("Generated task no longer active");
      }
      final File destination = BackupSource.stagedFile(context, owned.id);
      if (destination.isFile()) return destination;
      if (candidate == null) return null;
      final long limit =
          BackupSource.SETTINGS.equals(owned.uri)
              ? SystemPreferencesBackup.MAX_BYTES
              : BackupSource.app(owned.uri)
                  ? AppDataArchiveBridge.MAX_BYTES
                  : WallpaperBackup.MAX_BYTES;
      if (!candidate.isFile() || candidate.length() <= 0 || candidate.length() > limit) {
        throw new IOException("Invalid captured source");
      }
      java.nio.file.Files.move(
          candidate.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
      return destination;
    }
  }

  void pruneGeneratedSources(Context context) throws IOException {
    synchronized (LOCK) {
      final List<Task> tasks = read();
      final File[] files =
          context
              .getNoBackupFilesDir()
              .listFiles(file -> file.getName().matches("transfer-[a-f0-9-]{36}\\.source"));
      if (files == null) throw new IOException("Cannot inspect captured sources");
      for (File source : files) {
        final String id = source.getName().substring(9, 45);
        if (tasks.stream()
            .anyMatch(t -> t.id.equals(id) && !Set.of("complete", "cancelled").contains(t.state)))
          continue;
        if (!source.delete()) throw new IOException("Cannot remove captured source");
      }
    }
  }

  File saveDownload(Context context, Task owned, File verified) throws IOException {
    synchronized (LOCK) {
      if (!RestoreSource.valid(owned.uri) || !owns(owned)) {
        throw new java.io.InterruptedIOException("Restore task no longer active");
      }
      final File destination = downloadFile(context, owned.id);
      if (destination.isFile()) return destination;
      if (verified == null || !verified.isFile()) {
        throw new IOException("Invalid restored file");
      }
      java.nio.file.Files.move(
          verified.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
      return destination;
    }
  }

  void pruneDownloads(Context context) throws IOException {
    synchronized (LOCK) {
      final List<Task> tasks = read();
      final File[] files =
          context
              .getNoBackupFilesDir()
              .listFiles(file -> file.getName().matches("transfer-[a-f0-9-]{36}\\.download"));
      if (files == null) throw new IOException("Cannot inspect restored files");
      for (File source : files) {
        final String id = source.getName().substring(9, 45);
        if (keepDownload(tasks, id)) continue;
        if (!source.delete()) throw new IOException("Cannot remove restored file");
      }
    }
  }

  private static boolean keepDownload(List<Task> tasks, String id) {
    for (Task task : tasks) {
      if (!task.id.equals(id) || !RestoreSource.valid(task.uri)) continue;
      if (!Set.of("complete", "cancelled").contains(task.state)) return true;
      try {
        if (task.state.equals("complete") && RestoreSource.needsManualFinish(task.uri)) return true;
      } catch (IOException ignored) {
        return true;
      }
    }
    return false;
  }

  static File downloadFile(Context context, String id) {
    if (!id.matches("[a-f0-9-]{36}")) throw new IllegalArgumentException("Invalid task ID");
    return new File(context.getNoBackupFilesDir(), "transfer-" + id + ".download");
  }


  // Package-private clock-explicit primitive for deterministic device tests.
  void addPlan(String profile, Uri uri, String name, int hours, long now) throws IOException {
    if (!profile.matches("[a-f0-9]{64}")
        || !BackupSource.validPlan(uri.toString())
        || uri.toString().length() > 8192
        || name.isEmpty()
        || name.length() > 255
        || !Set.of(6, 24, 168).contains(hours)
        || now < 0) throw new IOException("Invalid backup plan");
    synchronized (LOCK) {
      final State state = readState();
      if (state.plans.size() >= 32) throw new IOException("Too many backup plans");
      if (state.plans.stream()
          .anyMatch(p -> p.profile.equals(profile) && p.uri.equals(uri.toString()))) {
        throw new IOException("A backup plan already exists for this file");
      }
      state.plans.add(
          new Plan(
              UUID.randomUUID().toString(), profile, uri.toString(), name, hours, now, true, ""));
      writeState(state);
    }
  }

  void changePlan(Context context, String id, boolean enabled, boolean remove) throws IOException {
    synchronized (LOCK) {
      final State state = readState();
      for (int i = 0; i < state.plans.size(); i++) {
        final Plan plan = state.plans.get(i);
        if (!plan.id.equals(id)) continue;
        if (!remove && plan.enabled == enabled) return;
        for (int j = 0; j < state.tasks.size(); j++) {
          final Task task = state.tasks.get(j);
          if (!task.id.equals(plan.lastTask)
              || Set.of("complete", "cancelled").contains(task.state)) continue;
          // Pause/resume the plan's outstanding task as well as future cycles.
          final String newState = remove ? "cancelled" : enabled ? "pending" : "paused";
          state.tasks.set(j, withState(task, newState, "", ""));
        }
        if (remove) state.plans.remove(i);
        else
          state.plans.set(
              i,
              new Plan(
                  plan.id,
                  plan.profile,
                  plan.uri,
                  plan.name,
                  plan.hours,
                  plan.nextDue,
                  enabled,
                  plan.lastTask));
        writeState(state);
        if (remove
            && !BackupSource.generated(plan.uri)
            && state.tasks.stream().noneMatch(t -> t.uri.equals(plan.uri))
            && state.plans.stream().noneMatch(p -> p.uri.equals(plan.uri))) {
          try {
            context
                .getContentResolver()
                .releasePersistableUriPermission(
                    Uri.parse(plan.uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
          } catch (SecurityException ignored) {
          }
        }
        return;
      }
    }
  }

  /** Task creation and advancing the deadline share one atomic journal write. */
  int materializeDue(Context context, long now) throws IOException {
    if (now < 0) throw new IOException("Invalid schedule clock");
    synchronized (LOCK) {
      final State state = readState();
      final List<Task> removed = new ArrayList<>();
      int count = 0;
      for (int i = 0; i < state.plans.size(); i++) {
        final Plan plan = state.plans.get(i);
        if (!plan.enabled || plan.nextDue > now) continue;
        final Task previous =
            state.tasks.stream().filter(t -> t.id.equals(plan.lastTask)).findFirst().orElse(null);
        // A paused, failed, queued or running attempt needs attention, not a duplicate.
        if (previous != null && !Set.of("complete", "cancelled").contains(previous.state)) continue;
        if (state.tasks.size() >= MAX_TASKS && previous == null) continue;
        if (previous != null) {
          state.tasks.remove(previous);
          removed.add(previous);
        }
        final String id = UUID.randomUUID().toString();
        final long interval = plan.hours * 60L * 60L * 1000L;
        if (now > Long.MAX_VALUE - interval) throw new IOException("Schedule clock overflow");
        state.tasks.add(task(id, plan.profile, plan.uri, plan.name, "pending", "", now, "", ""));
        // Coalesce missed cycles; never enqueue a burst of historical backups.
        state.plans.set(
            i,
            new Plan(
                plan.id, plan.profile, plan.uri, plan.name, plan.hours, now + interval, true, id));
        count++;
      }
      if (count > 0) {
        writeState(state);
        for (Task old : removed)
          new AtomicFile(TransferJobService.publicationFile(context, old.id)).delete();
      }
      return count;
    }
  }

  private List<Task> read() throws IOException {
    return readState().tasks;
  }

  private State readState() throws IOException {
    final State state = new State();
    final List<Task> tasks = state.tasks;
    try (var input = file.openRead()) {
      final byte[] raw = input.readNBytes(MAX_BYTES + 1);
      if (raw.length > MAX_BYTES) throw new IOException("Transfer queue too large");
      final JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
      final int version = root.getInt("version");
      if (version < 1 || version > 4)
        throw new IOException("Unsupported transfer queue");
      final JSONArray entries = root.getJSONArray("tasks");
      if (entries.length() > MAX_TASKS) throw new IOException("Transfer queue full");
      final var ids = new java.util.HashSet<String>();
      for (int i = 0; i < entries.length(); i++) {
        final JSONObject e = entries.getJSONObject(i);
        final String type = version < 4 ? "" : e.optString("type", "");
        if (version == 4 && !e.has("type")) throw new IOException("Invalid transfer journal");
        final Task task =
            task(
                e.getString("id"),
                e.getString("profile"),
                e.getString("uri"),
                e.getString("name"),
                e.getString("state"),
                e.getString("attempt"),
                e.getLong("created"),
                e.getString("snapshot"),
                type);
        if (!task.id.matches("[a-f0-9-]{36}")
            || !ids.add(task.id)
            || !task.profile.matches("[a-f0-9]{64}")
            || !STATES.contains(task.state)
            || !(BackupSource.validPlan(task.uri) || RestoreSource.valid(task.uri))
            || (version < 3 && BackupSource.generated(task.uri))
            || (version < 4 && (RestoreSource.valid(task.uri) || !type.isEmpty() || BackupSource.app(task.uri)))
            || task.uri.length() > 8192
            || task.name.isEmpty()
            || task.name.length() > 255
            || task.created < 0
            || (task.state.equals("running")
                ? !task.attempt.matches("[a-f0-9-]{36}")
                : !task.attempt.isEmpty())
            || (!task.snapshot.isEmpty() && !task.snapshot.matches("[a-f0-9]{64}"))
            || !BackupSource.consistentType(task.uri, task.type)) {
          throw new IOException("Invalid transfer journal");
        }
        tasks.add(task);
      }
      final JSONArray plans = version == 1 ? new JSONArray() : root.getJSONArray("plans");
      if (plans.length() > 32) throw new IOException("Too many backup plans");
      ids.clear();
      for (int i = 0; i < plans.length(); i++) {
        final JSONObject e = plans.getJSONObject(i);
        if (!(e.get("enabled") instanceof Boolean)) throw new IOException("Invalid plan state");
        final Plan plan =
            new Plan(
                e.getString("id"),
                e.getString("profile"),
                e.getString("uri"),
                e.getString("name"),
                e.getInt("hours"),
                e.getLong("next_due"),
                e.getBoolean("enabled"),
                e.getString("last_task"));
        if (!plan.id.matches("[a-f0-9-]{36}")
            || !ids.add(plan.id)
            || !plan.profile.matches("[a-f0-9]{64}")
            || !BackupSource.validPlan(plan.uri)
            || RestoreSource.valid(plan.uri)
            || (version < 3 && BackupSource.generated(plan.uri))
            || (version < 4 && BackupSource.app(plan.uri))
            || plan.uri.length() > 8192
            || plan.name.isEmpty()
            || plan.name.length() > 255
            || !Set.of(6, 24, 168).contains(plan.hours)
            || plan.nextDue < 0
            || (!plan.lastTask.isEmpty() && !plan.lastTask.matches("[a-f0-9-]{36}"))) {
          throw new IOException("Invalid backup plan");
        }
        final Task linked =
            tasks.stream().filter(t -> t.id.equals(plan.lastTask)).findFirst().orElse(null);
        if (linked != null
            && (!linked.profile.equals(plan.profile)
                || !linked.uri.equals(plan.uri)
                || !linked.name.equals(plan.name))) {
          throw new IOException("Backup plan task identity mismatch");
        }
        if (!plan.lastTask.isEmpty()
            && state.plans.stream().anyMatch(p -> p.lastTask.equals(plan.lastTask))) {
          throw new IOException("Backup plans cannot share an active task");
        }
        state.plans.add(plan);
      }
    } catch (java.io.FileNotFoundException missing) {
      if (file.getBaseFile().exists()) throw missing;
    } catch (JSONException malformed) {
      throw new IOException("Invalid transfer journal", malformed);
    }
    return state;
  }

  private void write(List<Task> tasks) throws IOException {
    final State state = readState();
    state.tasks.clear();
    state.tasks.addAll(tasks);
    writeState(state);
  }

  private void writeState(State state) throws IOException {
    try {
      final List<Task> tasks = state.tasks;
      final JSONArray entries = new JSONArray();
      for (Task task : tasks)
        entries.put(
            new JSONObject()
                .put("id", task.id)
                .put("profile", task.profile)
                .put("uri", task.uri)
                .put("name", task.name)
                .put("state", task.state)
                .put("attempt", task.attempt)
                .put("created", task.created)
                .put("snapshot", task.snapshot)
                .put("type", task.type));
      final JSONArray plans = new JSONArray();
      for (Plan plan : state.plans)
        plans.put(
            new JSONObject()
                .put("id", plan.id)
                .put("profile", plan.profile)
                .put("uri", plan.uri)
                .put("name", plan.name)
                .put("hours", plan.hours)
                .put("next_due", plan.nextDue)
                .put("enabled", plan.enabled)
                .put("last_task", plan.lastTask));
      final byte[] raw =
          new JSONObject()
              .put("version", 4)
              .put("tasks", entries)
              .put("plans", plans)
              .toString()
              .getBytes(StandardCharsets.UTF_8);
      if (raw.length > MAX_BYTES) throw new IOException("Transfer journal too large");
      final FileOutputStream output = file.startWrite();
      try {
        output.write(raw);
        file.finishWrite(output);
      } catch (IOException error) {
        file.failWrite(output);
        throw error;
      }
    } catch (JSONException malformed) {
      throw new IOException("Cannot encode transfer journal", malformed);
    }
  }
}
