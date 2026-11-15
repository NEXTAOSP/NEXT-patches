// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.nio.file.Files;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class TransferQueueTest {
  private File directory;
  private Context context;
  private TransferQueue queue;
  private static final String PROFILE = "a".repeat(64);

  @Before
  public void setup() throws Exception {
    final Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
    directory = Files.createTempDirectory(target.getCacheDir().toPath(), "queue-test-").toFile();
    context =
        new ContextWrapper(target) {
          @Override
          public File getNoBackupFilesDir() {
            return directory;
          }
        };
    queue = new TransferQueue(context);
  }

  @After
  public void cleanup() throws Exception {
    try (var paths = Files.walk(directory.toPath())) {
      for (var path : paths.sorted(java.util.Comparator.reverseOrder()).toList())
        Files.delete(path);
    }
  }

  private String add() throws Exception {
    queue.enqueue(PROFILE, Uri.parse("content://test/doc/file"), "file.bin");
    return queue.list().get(queue.list().size() - 1).id();
  }

  @Test
  public void staleWorkerCannotCompletePausedOrRetriedTask() throws Exception {
    final String id = add();
    final var first = queue.claim(PROFILE);
    assertNotNull(first);
    queue.change(id, "paused");
    queue.finish(first, "complete", "b".repeat(64));
    assertEquals("paused", queue.list().get(0).state());
    queue.change(id, "pending");
    final var second = queue.claim(PROFILE);
    assertNotEquals(first.attempt(), second.attempt());
    assertFalse(queue.owns(first));
    assertTrue(queue.owns(second));
    queue.finish(first, "failed", "");
    assertEquals("running", queue.list().get(0).state());
    queue.finish(second, "complete", "b".repeat(64));
    assertEquals("complete", new TransferQueue(context).list().get(0).state());
  }

  @Test
  public void processRestartRequeuesRunningButPreservesPauseAndCancellation() throws Exception {
    add();
    final String paused = add();
    final String cancelled = add();
    queue.change(paused, "paused");
    queue.change(cancelled, "cancelled");
    final var previous = queue.claim(PROFILE);
    final var reopened = new TransferQueue(context);
    reopened.recover();
    assertFalse(reopened.owns(previous));
    assertEquals("pending", reopened.list().get(0).state());
    assertEquals("paused", reopened.list().get(1).state());
    assertEquals("cancelled", reopened.list().get(2).state());
    final var retry = reopened.claim(PROFILE);
    assertNotEquals(previous.attempt(), retry.attempt());
  }

  @Test
  public void taskCannotBeClaimedWithAnotherProfile() throws Exception {
    add();
    assertNull(queue.claim("c".repeat(64)));
    assertEquals("pending", queue.list().get(0).state());
    assertNotNull(queue.claim(PROFILE));
  }

  @Test
  public void malformedJournalDoesNotGetSilentlyReset() throws Exception {
    add();
    final File journal = new File(directory, "vault-transfer-queue.json");
    final byte[] malformed = "{broken journal".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    Files.write(journal.toPath(), malformed);
    assertThrows(java.io.IOException.class, () -> new TransferQueue(context).recover());
    assertArrayEquals(malformed, Files.readAllBytes(journal.toPath()));
  }

  @Test
  public void cancelledWorkerCannotRecreateClearedPublicationJournal() throws Exception {
    final String id = add();
    final var owned = queue.claim(PROFILE);
    queue.savePublication(context, owned, new byte[] {1, 2, 3});
    assertArrayEquals(new byte[] {1, 2, 3}, queue.loadPublication(context, owned));
    queue.change(id, "cancelled");
    queue.clearFinished(context);
    assertThrows(
        java.io.InterruptedIOException.class,
        () -> queue.savePublication(context, owned, new byte[] {4}));
    assertFalse(TransferJobService.publicationFile(context, id).exists());
  }

  @Test
  public void scheduleDeadlineAndTaskPersistTogetherWithoutDuplicateRuns() throws Exception {
    final long start = 1_000_000;
    queue.addPlan(PROFILE, Uri.parse("content://test/periodic"), "periodic.bin", 6, start);
    assertEquals(1, queue.materializeDue(context, start));
    final var first = queue.list().get(0);
    final var reopened = new TransferQueue(context);
    assertEquals(0, reopened.materializeDue(context, start));
    assertEquals(first.id(), reopened.plans().get(0).lastTask());
    assertEquals(start + 6 * 60 * 60 * 1000L, reopened.plans().get(0).nextDue());
    // Missed days cannot queue another attempt while the first remains outstanding.
    assertEquals(0, reopened.materializeDue(context, start + 20 * 24 * 60 * 60 * 1000L));
    assertEquals(1, reopened.list().size());
  }

  @Test
  public void completionAllowsOneNewCycleAndCoalescesMissedPeriods() throws Exception {
    final long start = 1_000_000;
    queue.addPlan(PROFILE, Uri.parse("content://test/periodic"), "periodic.bin", 24, start);
    queue.materializeDue(context, start);
    final var owned = queue.claim(PROFILE);
    queue.finish(owned, "complete", "e".repeat(64));
    final long muchLater = start + 20 * 24 * 60 * 60 * 1000L;
    assertEquals(1, queue.materializeDue(context, muchLater));
    assertEquals(1, queue.list().size());
    assertNotEquals(owned.id(), queue.list().get(0).id());
    assertEquals(muchLater + 24 * 60 * 60 * 1000L, queue.plans().get(0).nextDue());
    assertEquals(0, queue.materializeDue(context, muchLater));
  }

  @Test
  public void planPauseResumeAndRemovalInvalidateRunningAttempts() throws Exception {
    queue.addPlan(PROFILE, Uri.parse("content://test/periodic"), "periodic.bin", 24, 0);
    queue.materializeDue(context, 0);
    final var first = queue.claim(PROFILE);
    final String plan = queue.plans().get(0).id();
    queue.changePlan(context, plan, false, false);
    assertFalse(queue.owns(first));
    assertEquals("paused", queue.list().get(0).state());
    assertEquals(0, queue.materializeDue(context, 999_999_999));
    queue.changePlan(context, plan, true, false);
    final var resumed = queue.claim(PROFILE);
    assertNotNull(resumed);
    queue.changePlan(context, plan, false, true);
    assertTrue(queue.plans().isEmpty());
    assertFalse(queue.owns(resumed));
    queue.finish(resumed, "complete", "e".repeat(64));
    assertEquals("cancelled", queue.list().get(0).state());
  }

  @Test
  public void failedScheduledTaskRequiresAttentionBeforeNextCycle() throws Exception {
    queue.addPlan(PROFILE, Uri.parse("content://test/periodic"), "periodic.bin", 24, 0);
    queue.materializeDue(context, 0);
    final var owned = queue.claim(PROFILE);
    queue.finish(owned, "failed", "");
    assertEquals(0, queue.materializeDue(context, 999_999_999));
    assertEquals("failed", queue.list().get(0).state());
  }

  @Test
  public void versionOneQueueMigratesWithoutLosingExistingTasks() throws Exception {
    final String id = add();
    final File path = new File(directory, "vault-transfer-queue.json");
    final var root = new org.json.JSONObject(Files.readString(path.toPath()));
    root.put("version", 1);
    root.remove("plans");
    Files.writeString(path.toPath(), root.toString());
    final var reopened = new TransferQueue(context);
    assertEquals(id, reopened.list().get(0).id());
    assertTrue(reopened.plans().isEmpty());
    reopened.addPlan(PROFILE, Uri.parse("content://test/periodic"), "periodic.bin", 24, 0);
    assertEquals(id, reopened.list().get(0).id());
    assertEquals(3, new org.json.JSONObject(Files.readString(path.toPath())).getInt("version"));
  }

  @Test
  public void removingFinishedTaskDoesNotResetPlanDeadline() throws Exception {
    queue.addPlan(PROFILE, Uri.parse("content://test/periodic"), "periodic.bin", 24, 100);
    queue.materializeDue(context, 100);
    final var task = queue.claim(PROFILE);
    queue.finish(task, "complete", "e".repeat(64));
    final long deadline = queue.plans().get(0).nextDue();
    queue.clearFinished(context);
    assertEquals(0, queue.materializeDue(context, deadline - 1));
    assertEquals(1, queue.materializeDue(context, deadline));
    assertEquals(1, queue.list().size());
  }

  @Test
  public void invalidOrDuplicatePlanDoesNotChangeExistingJournal() throws Exception {
    final Uri uri = Uri.parse("content://test/periodic");
    queue.addPlan(PROFILE, uri, "periodic.bin", 24, 100);
    final File path = new File(directory, "vault-transfer-queue.json");
    final byte[] before = Files.readAllBytes(path.toPath());
    assertThrows(
        java.io.IOException.class, () -> queue.addPlan(PROFILE, uri, "periodic.bin", 24, 100));
    assertThrows(
        java.io.IOException.class,
        () -> queue.addPlan(PROFILE, Uri.parse("content://test/other"), "other.bin", 1, 100));
    assertArrayEquals(before, Files.readAllBytes(path.toPath()));
  }

  @Test
  public void fullQueueDoesNotAdvanceUnmaterializedPlanDeadline() throws Exception {
    queue.addPlan(PROFILE, Uri.parse("content://test/periodic"), "periodic.bin", 24, 100);
    for (int i = 0; i < 128; i++) add();
    assertEquals(0, queue.materializeDue(context, 100));
    assertEquals(100, queue.plans().get(0).nextDue());
    assertTrue(queue.plans().get(0).lastTask().isEmpty());
    queue.change(queue.list().get(0).id(), "cancelled");
    queue.clearFinished(context);
    assertEquals(1, queue.materializeDue(context, 200));
    assertEquals(128, queue.list().size());
  }

  @Test
  public void invalidPlanLinkCannotRemoveAnotherFilesTask() throws Exception {
    final String other = add();
    queue.addPlan(PROFILE, Uri.parse("content://test/periodic"), "periodic.bin", 24, 100);
    final File path = new File(directory, "vault-transfer-queue.json");
    final var root = new org.json.JSONObject(Files.readString(path.toPath()));
    root.getJSONArray("plans").getJSONObject(0).put("last_task", other);
    final String corrupt = root.toString();
    Files.writeString(path.toPath(), corrupt);
    assertThrows(java.io.IOException.class, () -> queue.materializeDue(context, 200));
    assertEquals(corrupt, Files.readString(path.toPath()));
  }

  @Test
  public void forgetCancelsEveryUnfinishedTaskAndRejectsOldResult() throws Exception {
    add();
    add();
    final var active = queue.claim(PROFILE);
    queue.addPlan(PROFILE, Uri.parse("content://test/periodic"), "periodic.bin", 24, 0);
    queue.cancelAll();
    assertTrue(queue.plans().isEmpty());
    assertEquals(0, queue.materializeDue(context, 999_999_999));
    queue.finish(active, "complete", "d".repeat(64));
    assertTrue(queue.list().stream().allMatch(t -> t.state().equals("cancelled")));
    assertNull(queue.claim(PROFILE));
  }

  @Test
  public void generatedPlanPersistsExactSourceAndSnapshotType() throws Exception {
    queue.addPlan(PROFILE, Uri.parse(BackupSource.SETTINGS), "Settings", 24, 0);
    assertEquals(1, queue.materializeDue(context, 0));
    final var task = new TransferQueue(context).claim(PROFILE);
    assertEquals(BackupSource.SETTINGS, task.uri());
    assertEquals(SystemPreferencesBackup.TYPE, BackupSource.type(task.uri()));
    assertEquals(WallpaperBackup.TYPE, BackupSource.type(BackupSource.HOME));
    assertEquals(WallpaperBackup.TYPE, BackupSource.type(BackupSource.LOCK));
    assertEquals("file", BackupSource.type("content://test/file"));
  }

  @Test
  public void unknownGeneratedSourcesCannotEnterJournal() throws Exception {
    for (String source :
        java.util.List.of(
            "aurora-backup:credentials",
            "aurora-backup:settings?extra=1",
            "aurora-backup://settings",
            "file:///data/system")) {
      assertFalse(BackupSource.valid(source));
      assertThrows(
          java.io.IOException.class,
          () -> queue.addPlan(PROFILE, Uri.parse(source), "Invalid", 24, 0));
      assertThrows(
          java.io.IOException.class, () -> queue.enqueue(PROFILE, Uri.parse(source), "Invalid"));
    }
    assertTrue(queue.list().isEmpty());
    assertTrue(queue.plans().isEmpty());
  }

  private File captured(String text) throws Exception {
    final File candidate = File.createTempFile("captured-", ".tmp", directory);
    Files.writeString(candidate.toPath(), text);
    return candidate;
  }

  @Test
  public void retryUsesOriginalCaptureAndNewCycleCapturesAgain() throws Exception {
    queue.addPlan(PROFILE, Uri.parse(BackupSource.SETTINGS), "Settings", 6, 0);
    queue.materializeDue(context, 0);
    final var first = queue.claim(PROFILE);
    final File original = queue.generatedSource(context, first, captured("first"));
    queue.change(first.id(), "paused");
    queue.change(first.id(), "pending");
    final var retry = queue.claim(PROFILE);
    assertNotEquals(first.attempt(), retry.attempt());
    assertEquals(original, queue.generatedSource(context, retry, null));
    final File changed = captured("changed");
    assertEquals(
        "first", Files.readString(queue.generatedSource(context, retry, changed).toPath()));
    assertTrue(changed.delete());
    queue.finish(retry, "complete", "b".repeat(64));
    queue.pruneGeneratedSources(context);
    assertFalse(original.exists());
    queue.materializeDue(context, 6L * 60 * 60 * 1000);
    final var next = queue.claim(PROFILE);
    assertNotEquals(retry.id(), next.id());
    assertNull(queue.generatedSource(context, next, null));
    assertEquals(
        "second",
        Files.readString(queue.generatedSource(context, next, captured("second")).toPath()));
  }

  @Test
  public void cancelledWorkerCannotRecreateCaptureAfterCleanup() throws Exception {
    queue.enqueue(PROFILE, Uri.parse(BackupSource.HOME), "Wallpaper");
    final var task = queue.claim(PROFILE);
    final File stored = queue.generatedSource(context, task, captured("image"));
    queue.change(task.id(), "cancelled");
    queue.pruneGeneratedSources(context);
    assertFalse(stored.exists());
    final File late = captured("late");
    assertThrows(
        java.io.InterruptedIOException.class, () -> queue.generatedSource(context, task, late));
    assertTrue(late.exists());
    assertFalse(BackupSource.stagedFile(context, task.id()).exists());
  }

  @Test
  public void versionTwoFilePlanUpgradesWithoutLosingDeadline() throws Exception {
    queue.addPlan(PROFILE, Uri.parse("content://test/file"), "File", 24, 120);
    final File path = new File(directory, "vault-transfer-queue.json");
    final var json = new org.json.JSONObject(Files.readString(path.toPath()));
    json.put("version", 2);
    Files.writeString(path.toPath(), json.toString());
    final var reopened = new TransferQueue(context);
    reopened.addPlan(PROFILE, Uri.parse(BackupSource.SETTINGS), "Settings", 6, 0);
    assertEquals(120, reopened.plans().get(0).nextDue());
    assertEquals(3, new org.json.JSONObject(Files.readString(path.toPath())).getInt("version"));
  }

  @Test
  public void cleanupKeepsPausedCaptureButRemovesOrphans() throws Exception {
    queue.enqueue(PROFILE, Uri.parse(BackupSource.SETTINGS), "Settings");
    final var task = queue.claim(PROFILE);
    final File stored = queue.generatedSource(context, task, captured("settings"));
    queue.change(task.id(), "paused");
    final File orphan = BackupSource.stagedFile(context, java.util.UUID.randomUUID().toString());
    Files.writeString(orphan.toPath(), "orphan");
    queue.pruneGeneratedSources(context);
    assertTrue(stored.exists());
    assertFalse(orphan.exists());
    queue.cancelAll();
    queue.pruneGeneratedSources(context);
    assertFalse(stored.exists());
  }

  @Test
  public void generatedOpenReusesPersistentCaptureWithoutCallingProvider() throws Exception {
    queue.enqueue(PROFILE, Uri.parse(BackupSource.SETTINGS), "Settings");
    final var task = queue.claim(PROFILE);
    queue.generatedSource(context, task, captured("frozen settings"));
    final Context strict =
        new ContextWrapper(context) {
          @Override
          public android.content.ContentResolver getContentResolver() {
            throw new AssertionError("Generated source must never query a content provider");
          }
        };
    try (var input = BackupSource.open(strict, new TransferQueue(context), task)) {
      assertEquals(
          "frozen settings",
          new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
    }
  }

  @Test
  public void invalidCaptureDoesNotPublishAndCanBeRetried() throws Exception {
    queue.enqueue(PROFILE, Uri.parse(BackupSource.SETTINGS), "Settings");
    final var task = queue.claim(PROFILE);
    final File empty = captured("");
    assertThrows(java.io.IOException.class, () -> queue.generatedSource(context, task, empty));
    final File large = captured("x".repeat(SystemPreferencesBackup.MAX_BYTES + 1));
    assertThrows(java.io.IOException.class, () -> queue.generatedSource(context, task, large));
    assertNull(queue.generatedSource(context, task, null));
    assertEquals(
        "valid",
        Files.readString(queue.generatedSource(context, task, captured("valid")).toPath()));
  }

  @Test
  public void oldVersionCannotSmuggleGeneratedSourceAndJournalIsPreserved() throws Exception {
    queue.enqueue(PROFILE, Uri.parse(BackupSource.SETTINGS), "Settings");
    final File path = new File(directory, "vault-transfer-queue.json");
    final var json = new org.json.JSONObject(Files.readString(path.toPath()));
    json.put("version", 2);
    final String invalid = json.toString();
    Files.writeString(path.toPath(), invalid);
    assertThrows(java.io.IOException.class, () -> new TransferQueue(context).list());
    assertEquals(invalid, Files.readString(path.toPath()));
  }

  @Test
  public void enqueueRestoreReusesUnfinishedTaskAndPersistsAfterRestart() throws Exception {
    final String snapshot = "b".repeat(64);
    assertTrue(queue.enqueueRestore(PROFILE, snapshot, "notes.txt", "file", ""));
    assertTrue(queue.enqueueRestore(PROFILE, snapshot, "notes.txt", "file", ""));
    assertEquals(1, queue.list().size());
    final TransferQueue.Task task = queue.list().get(0);
    assertEquals(RestoreSource.encode(snapshot, "file", ""), task.uri());
    assertTrue(RestoreSource.valid(task.uri()));
    final TransferQueue reloaded = new TransferQueue(context);
    assertEquals(task.id(), reloaded.list().get(0).id());
    assertEquals(
        4,
        new org.json.JSONObject(
                java.nio.file.Files.readString(
                    new File(directory, "vault-transfer-queue.json").toPath()))
            .getInt("version"));
  }

  @Test
  public void versionThreeJournalRejectsRestoreTasks() throws Exception {
    final String snapshot = "c".repeat(64);
    final String uri = RestoreSource.encode(snapshot, "file", "");
    java.nio.file.Files.writeString(
        new File(directory, "vault-transfer-queue.json").toPath(),
        new org.json.JSONObject()
            .put("version", 3)
            .put(
                "tasks",
                new org.json.JSONArray()
                    .put(
                        new org.json.JSONObject()
                            .put("id", java.util.UUID.randomUUID().toString())
                            .put("profile", PROFILE)
                            .put("uri", uri)
                            .put("name", "notes.txt")
                            .put("state", "pending")
                            .put("attempt", "")
                            .put("created", 1)
                            .put("snapshot", "")))
            .put("plans", new org.json.JSONArray())
            .toString());
    try {
      queue.list();
      fail("Restore tasks must not appear in a version 3 journal");
    } catch (java.io.IOException expected) {
    }
  }

  @Test
  public void restoreSourcesCannotBeScheduledAsBackupPlans() throws Exception {
    try {
      queue.addPlan(
          PROFILE,
          Uri.parse(RestoreSource.encode("d".repeat(64), "file", "")),
          "notes.txt",
          24,
          1);
      fail("Restore identities must not enter backup plans");
    } catch (java.io.IOException expected) {
    }
    assertTrue(queue.plans().isEmpty());
  }

  @Test
  public void typedContentUploadSurvivesReload() throws Exception {
    queue.enqueue(PROFILE, Uri.parse("content://test/doc/photo"), "photo.jpg", "media:image/jpeg");
    final TransferQueue.Task task = queue.list().get(0);
    assertEquals("media:image/jpeg", task.type());
    assertEquals("media:image/jpeg", new TransferQueue(context).list().get(0).type());
  }

  @Test
  public void appPlansAreRejectedByOldJournals() throws Exception {
    java.nio.file.Files.writeString(
        new File(directory, "vault-transfer-queue.json").toPath(),
        new org.json.JSONObject()
            .put("version", 3)
            .put("tasks", new org.json.JSONArray())
            .put(
                "plans",
                new org.json.JSONArray()
                    .put(
                        new org.json.JSONObject()
                            .put("id", java.util.UUID.randomUUID().toString())
                            .put("profile", PROFILE)
                            .put("uri", BackupSource.APP_PREFIX + "org.example.app")
                            .put("name", "Example")
                            .put("hours", 24)
                            .put("next_due", 1)
                            .put("enabled", true)
                            .put("last_task", "")))
            .toString());
    try {
      queue.plans();
      fail("App plans must not appear in a version 3 journal");
    } catch (java.io.IOException expected) {
    }
  }
}
