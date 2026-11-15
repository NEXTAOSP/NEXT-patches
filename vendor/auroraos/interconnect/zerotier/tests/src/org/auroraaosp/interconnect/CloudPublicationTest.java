// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class CloudPublicationTest {
  private static final class MemoryVault implements CloudSnapshot.Transport {
    final Map<String, byte[]> chunks = new HashMap<>();
    final Map<String, byte[]> snapshots = new HashMap<>();
    boolean loseResponse;
    int newChunks;
    int reads;
    int failRead = -1;
    final Map<String, Integer> chunkReads = new HashMap<>();

    @Override
    public void putChunk(String id, byte[] bytes) {
      if (chunks.putIfAbsent(id, bytes.clone()) == null) newChunks++;
    }

    @Override
    public byte[] getChunk(String id) throws IOException {
      reads++;
      chunkReads.merge(id, 1, Integer::sum);
      if (reads == failRead) throw new IOException("Download disconnected");
      return chunks.get(id).clone();
    }

    @Override
    public String publish(byte[] data) throws IOException {
      try {
        final String id = CloudCrypto.digest(data);
        snapshots.put(id, data.clone());
        if (loseResponse) {
          loseResponse = false;
          throw new IOException("Lost response after commit");
        }
        return id;
      } catch (java.security.GeneralSecurityException error) {
        throw new IOException(error);
      }
    }

    @Override
    public byte[] getSnapshot(String id) {
      return snapshots.get(id).clone();
    }
  }

  private static final class Journal implements CloudSnapshot.PublicationJournal {
    byte[] saved;

    @Override
    public byte[] load() {
      return saved == null ? null : saved.clone();
    }

    @Override
    public void save(byte[] data) {
      saved = data.clone();
    }
  }

  private static byte[] bytes(int length) {
    final byte[] data = new byte[length];
    new java.util.Random(17).nextBytes(data);
    return data;
  }

  @Rule public final TemporaryFolder temporary = new TemporaryFolder();

  @Test
  public void interruptedDownloadResumesAcrossClientRecreation() throws Exception {
    final MemoryVault vault = new MemoryVault();
    final byte[] source = bytes(4 * 1024 * 1024 + 123);
    final byte[] key = bytes(32);
    final CloudSnapshot first = new CloudSnapshot(vault, new CloudCrypto(key));
    final String id = first.upload("file.bin", new ByteArrayInputStream(source));
    final java.io.File cache = temporary.newFolder();
    vault.failRead = 2;
    assertThrows(IOException.class, () -> first.restoreToFile(id, cache));
    final String firstChunk = first.preview(id).getJSONArray("chunks").getString(0);
    final var restarted = new CloudSnapshot(vault, new CloudCrypto(key));
    final java.io.File result = restarted.restoreToFile(id, cache);
    assertArrayEquals(source, java.nio.file.Files.readAllBytes(result.toPath()));
    assertEquals(Integer.valueOf(1), vault.chunkReads.get(firstChunk));
    assertEquals(3, vault.reads);
    assertFalse(new java.io.File(cache, "vault-downloads/" + id).exists());
    assertTrue(result.delete());
  }

  @Test
  public void damagedLocalDataIsFetchedAgain() throws Exception {
    assertDamagedDownloadRecovers("data", 0, false);
  }

  @Test
  public void damagedReceiptIsFetchedAgain() throws Exception {
    assertDamagedDownloadRecovers("receipts", 20, false);
  }

  @Test
  public void partialReceiptIsFetchedAgain() throws Exception {
    assertDamagedDownloadRecovers("receipts", 7, true);
  }

  private void assertDamagedDownloadRecovers(String file, long position, boolean truncate)
      throws Exception {
    final MemoryVault vault = new MemoryVault();
    final byte[] source = bytes(4 * 1024 * 1024 + 123);
    final var client = new CloudSnapshot(vault, new CloudCrypto(bytes(32)));
    final String id = client.upload("file.bin", new ByteArrayInputStream(source));
    final java.io.File cache = temporary.newFolder();
    vault.failRead = 2;
    assertThrows(IOException.class, () -> client.restoreToFile(id, cache));
    try (var damaged =
        new java.io.RandomAccessFile(
            new java.io.File(cache, "vault-downloads/" + id + "/" + file), "rw")) {
      if (truncate) damaged.setLength(position);
      else {
        damaged.seek(position);
        int value = damaged.read();
        damaged.seek(position);
        damaged.write(value ^ 1);
      }
    }
    final java.io.File result = client.restoreToFile(id, cache);
    assertArrayEquals(source, java.nio.file.Files.readAllBytes(result.toPath()));
    assertEquals(4, vault.reads);
    assertTrue(result.delete());
  }

  @Test
  public void wrongRecoveryKeyCannotUseLocalDownload() throws Exception {
    final MemoryVault vault = new MemoryVault();
    final byte[] key = bytes(32);
    final var client = new CloudSnapshot(vault, new CloudCrypto(key));
    final String id =
        client.upload("file.bin", new ByteArrayInputStream(bytes(4 * 1024 * 1024 + 3)));
    final java.io.File cache = temporary.newFolder();
    vault.failRead = 2;
    assertThrows(IOException.class, () -> client.restoreToFile(id, cache));
    key[0] ^= 1;
    final var wrong = new CloudSnapshot(vault, new CloudCrypto(key));
    assertThrows(
        java.security.GeneralSecurityException.class, () -> wrong.restoreToFile(id, cache));
    assertEquals(2, vault.reads);
    final java.io.File result = client.restoreToFile(id, cache);
    assertTrue(result.delete());
  }

  @Test
  public void emptySnapshotFinalizesWithoutChunks() throws Exception {
    final MemoryVault vault = new MemoryVault();
    final var client = new CloudSnapshot(vault, new CloudCrypto(bytes(32)));
    final String id = client.upload("empty.bin", new ByteArrayInputStream(new byte[0]));
    final java.io.File result = client.restoreToFile(id, temporary.newFolder());
    assertEquals(0, result.length());
    assertEquals(0, vault.reads);
    assertTrue(result.delete());
  }

  @Test
  public void clearDownloadCacheRemovesPartialPlaintext() throws Exception {
    final MemoryVault vault = new MemoryVault();
    final var client = new CloudSnapshot(vault, new CloudCrypto(bytes(32)));
    final String id =
        client.upload("file.bin", new ByteArrayInputStream(bytes(4 * 1024 * 1024 + 3)));
    final java.io.File cache = temporary.newFolder();
    vault.failRead = 2;
    assertThrows(IOException.class, () -> client.restoreToFile(id, cache));
    CloudSnapshot.clearRestoreCache(cache);
    assertEquals(0, new java.io.File(cache, "vault-downloads").list().length);
    final java.io.File result = client.restoreToFile(id, cache);
    assertEquals(4, vault.reads);
    assertTrue(result.delete());
  }

  @Test
  public void corruptedRemoteChunkNeverProducesVerifiedFile() throws Exception {
    final MemoryVault vault = new MemoryVault();
    final var client = new CloudSnapshot(vault, new CloudCrypto(bytes(32)));
    final byte[] source = bytes(333);
    final String id = client.upload("file.bin", new ByteArrayInputStream(source));
    final String chunk = client.preview(id).getJSONArray("chunks").getString(0);
    final byte[] original = vault.chunks.get(chunk).clone();
    vault.chunks.get(chunk)[40] ^= 1;
    final java.io.File cache = temporary.newFolder();
    assertThrows(IOException.class, () -> client.restoreToFile(id, cache));
    assertEquals(0, cache.listFiles(f -> f.getName().endsWith(".verified")).length);
    vault.chunks.put(chunk, original);
    final java.io.File result = client.restoreToFile(id, cache);
    assertArrayEquals(source, java.nio.file.Files.readAllBytes(result.toPath()));
    assertTrue(result.delete());
  }

  @Test
  public void cancellationKeepsDurableBlocksForRetry() throws Exception {
    final MemoryVault vault = new MemoryVault();
    final var client = new CloudSnapshot(vault, new CloudCrypto(bytes(32)));
    final byte[] source = bytes(4 * 1024 * 1024 + 123);
    final String id = client.upload("file.bin", new ByteArrayInputStream(source));
    final java.io.File cache = temporary.newFolder();
    vault.failRead = 2;
    assertThrows(IOException.class, () -> client.restoreToFile(id, cache));
    Thread.currentThread().interrupt();
    try {
      assertThrows(java.io.InterruptedIOException.class, () -> client.restoreToFile(id, cache));
    } finally {
      Thread.interrupted();
    }
    final java.io.File result = client.restoreToFile(id, cache);
    assertArrayEquals(source, java.nio.file.Files.readAllBytes(result.toPath()));
    assertEquals(3, vault.reads);
    assertTrue(result.delete());
  }

  @Test
  public void uploadProgressCountsConfirmedLogicalBytesAndStopsBeforePublication()
      throws Exception {
    final MemoryVault vault = new MemoryVault();
    final var client = new CloudSnapshot(vault, new CloudCrypto(bytes(32)));
    final byte[] source = bytes(4 * 1024 * 1024 + 77);
    final var progress = new java.util.ArrayList<Long>();
    client.upload("file", "source.bin", new ByteArrayInputStream(source), null, progress::add);
    assertEquals(java.util.List.of(4 * 1024 * 1024L, (long) source.length), progress);
    final int published = vault.snapshots.size();
    assertThrows(
        java.io.InterruptedIOException.class,
        () ->
            client.upload(
                "file",
                "other.bin",
                new ByteArrayInputStream(source),
                null,
                confirmed -> {
                  throw new java.io.InterruptedIOException("Task paused");
                }));
    assertEquals(published, vault.snapshots.size());
  }

  @Test
  public void lostResponseRetriesSameEncryptedManifestAndRestoresBytes() throws Exception {
    final MemoryVault vault = new MemoryVault();
    final Journal journal = new Journal();
    final CloudSnapshot client = new CloudSnapshot(vault, new CloudCrypto(bytes(32)));
    final byte[] source = bytes(4 * 1024 * 1024 + 123);
    vault.loseResponse = true;
    assertThrows(
        IOException.class,
        () -> client.upload("file", "example.bin", new ByteArrayInputStream(source), journal));
    final byte[] committed = journal.saved.clone();
    assertEquals(1, vault.snapshots.size());
    final int chunksBefore = vault.newChunks;
    final String id =
        client.upload("file", "example.bin", new ByteArrayInputStream(source), journal);
    assertArrayEquals(committed, journal.saved);
    assertEquals(1, vault.snapshots.size());
    assertEquals(chunksBefore, vault.newChunks);
    final var restored = new ByteArrayOutputStream();
    client.restore(id, restored);
    assertArrayEquals(source, restored.toByteArray());
  }

  @Test
  public void changedSourceDoesNotReuseOldPublication() throws Exception {
    final MemoryVault vault = new MemoryVault();
    final Journal journal = new Journal();
    final CloudSnapshot client = new CloudSnapshot(vault, new CloudCrypto(bytes(32)));
    final byte[] source = bytes(12345);
    final String first =
        client.upload("file", "same-name.bin", new ByteArrayInputStream(source), journal);
    source[100] ^= 1;
    final String second =
        client.upload("file", "same-name.bin", new ByteArrayInputStream(source), journal);
    assertNotEquals(first, second);
    final var restored = new ByteArrayOutputStream();
    client.restore(second, restored);
    assertArrayEquals(source, restored.toByteArray());
  }

  @Test
  public void corruptPublicationJournalIsRejectedBeforePublish() throws Exception {
    final MemoryVault vault = new MemoryVault();
    final Journal journal = new Journal();
    final CloudSnapshot client = new CloudSnapshot(vault, new CloudCrypto(bytes(32)));
    client.upload("file", "file.bin", new ByteArrayInputStream(bytes(20)), journal);
    journal.saved[journal.saved.length - 1] ^= 1;
    assertThrows(
        java.security.GeneralSecurityException.class,
        () -> client.upload("file", "file.bin", new ByteArrayInputStream(bytes(20)), journal));
    assertEquals(1, vault.snapshots.size());
  }
}
