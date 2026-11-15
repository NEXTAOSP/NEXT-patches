// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Streams a single file to and from the vault. Storage remains opaque to the server. */
final class CloudSnapshot {
  private static final int BLOCK_SIZE = 4 * 1024 * 1024;
  private static final int MAX_BLOCKS = 50_000;
  private static final int MAX_MANIFEST = 4 * 1024 * 1024;
  private static final Object RESTORE_LOCK = new Object();
  private static final String CHUNK = "chunk";
  private static final String MANIFEST = "manifest";

  interface Transport {
    void putChunk(String digest, byte[] bytes) throws IOException;

    byte[] getChunk(String digest) throws IOException;

    String publish(byte[] snapshot) throws IOException;

    byte[] getSnapshot(String digest) throws IOException;
  }

  interface Progress {
    /** Confirmed logical source bytes, including server blocks reused on retries. */
    void confirmed(long bytes) throws IOException;
  }

  interface PublicationJournal {
    byte[] load() throws IOException;

    void save(byte[] request) throws IOException;
  }

  private final Transport mTransport;
  private final CloudCrypto mCrypto;

  CloudSnapshot(Transport transport, CloudCrypto crypto) {
    mTransport = transport;
    mCrypto = crypto;
  }

  String upload(String displayName, InputStream source)
      throws IOException, JSONException, GeneralSecurityException {
    return upload("file", displayName, source);
  }

  String upload(String type, String displayName, InputStream source)
      throws IOException, JSONException, GeneralSecurityException {
    return upload(type, displayName, source, null);
  }

  String upload(String type, String displayName, InputStream source, PublicationJournal journal)
      throws IOException, JSONException, GeneralSecurityException {
    return upload(type, displayName, source, journal, bytes -> {});
  }

  String upload(
      String type,
      String displayName,
      InputStream source,
      PublicationJournal journal,
      Progress progress)
      throws IOException, JSONException, GeneralSecurityException {
    if (displayName.isEmpty() || displayName.length() > 255) {
      throw new IOException("Invalid file name");
    }
    final JSONArray chunks = new JSONArray();
    long length = 0;
    final byte[] buffer = new byte[BLOCK_SIZE];
    int read;
    while ((read = readBlock(source, buffer, buffer.length)) != 0) {
      if (AppDataArchiveBridge.TYPE.equals(type)
          && length + read > AppDataArchiveBridge.MAX_BYTES) {
        throw new IOException("Application archive exceeds 8 GiB");
      }
      if (WallpaperBackup.TYPE.equals(type) && length + read > WallpaperBackup.MAX_BYTES) {
        throw new IOException("Wallpaper image exceeds 64 MiB");
      }
      if (chunks.length() == MAX_BLOCKS) throw new IOException("Too many file blocks");
      final byte[] ciphertext =
          mCrypto.encryptChunk(read == buffer.length ? buffer : Arrays.copyOf(buffer, read));
      final String digest = CloudCrypto.digest(ciphertext);
      mTransport.putChunk(digest, ciphertext);
      chunks.put(digest);
      length += read;
      progress.confirmed(length);
    }
    final JSONObject metadata =
        new JSONObject()
            .put("version", 1)
            .put("type", type)
            .put("name", displayName)
            .put("length", length)
            .put("chunks", chunks);
    final byte[] ciphertext =
        mCrypto.encrypt(MANIFEST, metadata.toString().getBytes(StandardCharsets.UTF_8));
    if (ciphertext.length > MAX_MANIFEST) throw new IOException("Manifest is too large");
    final byte[] header = (chunks + "\n").getBytes(StandardCharsets.US_ASCII);
    byte[] request = Arrays.copyOf(header, header.length + ciphertext.length);
    System.arraycopy(ciphertext, 0, request, header.length, ciphertext.length);
    if (journal != null) {
      final byte[] cached = journal.load();
      if (cached != null) {
        final JSONObject previous = decodeSnapshot(cached);
        if (previous.getString("type").equals(type)
            && previous.getString("name").equals(displayName)
            && previous.getLong("length") == length
            && previous.getJSONArray("chunks").toString().equals(chunks.toString())) {
          // Same bytes after an ambiguous publication outcome produce the
          // same snapshot ID; no duplicate snapshot after a lost response.
          request = cached;
        }
      }
      journal.save(request);
    }
    if (Thread.currentThread().isInterrupted()) {
      throw new java.io.InterruptedIOException("Transfer cancelled");
    }
    final String published = mTransport.publish(request);
    verifyDigest(published, request);
    return published;
  }

  JSONObject preview(String digest) throws IOException, JSONException, GeneralSecurityException {
    requireDigest(digest);
    final byte[] snapshot = mTransport.getSnapshot(digest);
    verifyDigest(digest, snapshot);
    return decodeSnapshot(snapshot);
  }

  private JSONObject decodeSnapshot(byte[] snapshot)
      throws IOException, JSONException, GeneralSecurityException {
    if (snapshot.length > 12 * 1024 * 1024) throw new IOException("Snapshot too large");
    int headerEnd = 0;
    while (headerEnd < snapshot.length && snapshot[headerEnd] != '\n') headerEnd++;
    if (headerEnd == snapshot.length || snapshot.length - headerEnd - 1 > MAX_MANIFEST) {
      throw new IOException("Invalid snapshot framing");
    }
    final byte[] ciphertext = Arrays.copyOfRange(snapshot, headerEnd + 1, snapshot.length);
    final JSONObject metadata =
        new JSONObject(new String(mCrypto.decrypt(MANIFEST, ciphertext), StandardCharsets.UTF_8));
    final JSONArray chunks = metadata.getJSONArray("chunks");
    final JSONArray header =
        new JSONArray(new String(snapshot, 0, headerEnd, StandardCharsets.US_ASCII));
    final long length = metadata.getLong("length");
    if (metadata.getInt("version") != 1
        || length < 0
        || length > (long) MAX_BLOCKS * BLOCK_SIZE
        || chunks.length() != (length + BLOCK_SIZE - 1) / BLOCK_SIZE
        || chunks.length() != header.length()) {
      throw new IOException("Invalid snapshot metadata");
    }
    for (int index = 0; index < chunks.length(); index++) {
      final String chunk = chunks.getString(index);
      requireDigest(chunk);
      if (!chunk.equals(header.getString(index))) {
        throw new IOException("Snapshot digest list mismatch");
      }
    }
    return metadata;
  }

  /** The caller provides a temporary destination and publishes it after success. */
  void restore(String digest, OutputStream destination)
      throws IOException, JSONException, GeneralSecurityException {
    final JSONObject metadata = preview(digest);
    final JSONArray chunks = metadata.getJSONArray("chunks");
    long remaining = metadata.getLong("length");
    for (int index = 0; index < chunks.length(); index++) {
      final String chunk = chunks.getString(index);
      final byte[] ciphertext = mTransport.getChunk(chunk);
      verifyDigest(chunk, ciphertext);
      final byte[] data = mCrypto.decrypt(CHUNK, ciphertext);
      if (data.length != Math.min(remaining, BLOCK_SIZE)) {
        throw new IOException("Invalid block size");
      }
      destination.write(data);
      remaining -= data.length;
    }
  }

  /**
   * Resume into app-private staging. Each durable plaintext block has an authenticated receipt
   * bound to this snapshot and block index. Recheck local bytes before skipping network reads. Only
   * a fully verified file leaves staging; the caller owns and must delete the returned file.
   */
  java.io.File restoreToFile(String digest, java.io.File cacheDirectory)
      throws IOException, JSONException, GeneralSecurityException {
    return restoreToFile(digest, cacheDirectory, bytes -> {});
  }

  java.io.File restoreToFile(String digest, java.io.File cacheDirectory, Progress progress)
      throws IOException, JSONException, GeneralSecurityException {
    synchronized (RESTORE_LOCK) {
      final JSONObject metadata = preview(digest);
      final JSONArray chunks = metadata.getJSONArray("chunks");
      final java.io.File root = new java.io.File(cacheDirectory, "vault-downloads");
      if (!root.isDirectory() && !root.mkdirs())
        throw new IOException("Cannot create restore cache");
      pruneRestores(root, digest);
      final java.io.File directory = new java.io.File(root, digest);
      if (!directory.isDirectory() && !directory.mkdir())
        throw new IOException("Cannot stage restore");
      directory.setLastModified(System.currentTimeMillis());
      final java.io.File dataFile = new java.io.File(directory, "data");
      final java.io.File receiptsFile = new java.io.File(directory, "receipts");
      final long length = metadata.getLong("length");
      try (var data = new java.io.RandomAccessFile(dataFile, "rw");
          var receipts = new java.io.RandomAccessFile(receiptsFile, "rw")) {
        final java.security.MessageDigest hash = java.security.MessageDigest.getInstance("SHA-256");
        final byte[] buffer = new byte[BLOCK_SIZE];
        int verified = 0;
        long offset = 0;
        long receiptEnd = 0;
        while (verified < chunks.length()) {
          checkRestoreInterrupted();
          final int size = (int) Math.min(length - offset, BLOCK_SIZE);
          if (data.length() - offset < size || receipts.length() - receiptEnd < 4) break;
          final int envelopeSize = receipts.readInt();
          if (envelopeSize < 29
              || envelopeSize > 256
              || receipts.length() - receipts.getFilePointer() < envelopeSize) break;
          final byte[] envelope = new byte[envelopeSize];
          receipts.readFully(envelope);
          final byte[] expected;
          try {
            expected = mCrypto.decrypt(receiptPurpose(digest, verified), envelope);
          } catch (GeneralSecurityException corruptReceipt) {
            // A valid remote manifest was already decrypted. Discard this untrusted
            // local suffix and fetch it again, without trusting the damaged receipt.
            break;
          }
          data.readFully(buffer, 0, size);
          hash.update(buffer, 0, size);
          if (!java.security.MessageDigest.isEqual(expected, hash.digest())) break;
          offset += size;
          receiptEnd = receipts.getFilePointer();
          verified++;
        }
        // A crash may have left a partial data block or receipt. Retain only verified pairs.
        data.setLength(offset);
        data.seek(offset);
        receipts.setLength(receiptEnd);
        receipts.seek(receiptEnd);
        progress.confirmed(offset);
        for (int index = verified; index < chunks.length(); index++) {
          checkRestoreInterrupted();
          final String chunk = chunks.getString(index);
          final byte[] ciphertext = mTransport.getChunk(chunk);
          verifyDigest(chunk, ciphertext);
          final byte[] plaintext = mCrypto.decrypt(CHUNK, ciphertext);
          if (plaintext.length != Math.min(length - offset, BLOCK_SIZE)) {
            throw new IOException("Invalid block size");
          }
          if (directory.getUsableSpace() < plaintext.length + 32L * 1024 * 1024) {
            throw new IOException("Not enough storage to stage restore");
          }
          final byte[] receipt =
              mCrypto.encrypt(receiptPurpose(digest, index), hash.digest(plaintext));
          data.write(plaintext);
          data.getFD().sync();
          receipts.writeInt(receipt.length);
          receipts.write(receipt);
          receipts.getFD().sync();
          offset += plaintext.length;
          progress.confirmed(offset);
        }
        if (data.length() != length) throw new IOException("Incomplete restored file");
        data.getFD().sync();
      }
      checkRestoreInterrupted();
      final java.io.File result =
          java.io.File.createTempFile("restore-", ".verified", cacheDirectory);
      if (!dataFile.renameTo(result)) {
        result.delete();
        throw new IOException("Cannot finalize staged restore");
      }
      receiptsFile.delete();
      directory.delete();
      return result;
    }
  }

  static void clearRestoreCache(java.io.File cacheDirectory) throws IOException {
    synchronized (RESTORE_LOCK) {
      final java.io.File root = new java.io.File(cacheDirectory, "vault-downloads");
      if (!root.exists()) return;
      final java.io.File[] entries = root.listFiles();
      if (entries == null) throw new IOException("Cannot inspect restore cache");
      for (java.io.File entry : entries) {
        if (!entry.isDirectory() || !entry.getName().matches("[a-f0-9]{64}")) continue;
        for (String name : new String[] {"data", "receipts"}) {
          final java.io.File file = new java.io.File(entry, name);
          if (file.exists() && !file.delete()) throw new IOException("Cannot clear restore cache");
        }
        if (!entry.delete()) throw new IOException("Cannot clear restore directory");
      }
    }
  }

  private static String receiptPurpose(String digest, int index) {
    return "restore/" + digest + "/" + index;
  }

  private static void checkRestoreInterrupted() throws java.io.InterruptedIOException {
    if (Thread.currentThread().isInterrupted()) {
      throw new java.io.InterruptedIOException("Restore cancelled");
    }
  }

  private static void pruneRestores(java.io.File root, String active) throws IOException {
    final java.io.File[] entries =
        root.listFiles(
            file ->
                file.isDirectory()
                    && file.getName().matches("[a-f0-9]{64}")
                    && !file.getName().equals(active));
    if (entries == null) throw new IOException("Cannot inspect restore cache");
    Arrays.sort(entries, java.util.Comparator.comparingLong(java.io.File::lastModified).reversed());
    final long oldest = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000;
    for (int index = 0; index < entries.length; index++) {
      // Retain at most three other interrupted downloads for up to one week.
      if (index < 3 && entries[index].lastModified() >= oldest) continue;
      new java.io.File(entries[index], "data").delete();
      new java.io.File(entries[index], "receipts").delete();
      entries[index].delete();
    }
  }

  static int readBlock(InputStream input, byte[] buffer, int length) throws IOException {
    int offset = 0;
    while (offset < length) {
      if (Thread.currentThread().isInterrupted()) {
        throw new java.io.InterruptedIOException("Transfer cancelled");
      }
      final int count = input.read(buffer, offset, length - offset);
      if (count < 0) break;
      if (count == 0) throw new IOException("Input returned no data");
      offset += count;
    }
    return offset;
  }

  private static void requireDigest(String digest) throws IOException {
    if (digest == null || !digest.matches("[a-f0-9]{64}")) {
      throw new IOException("Invalid object digest");
    }
  }

  private static void verifyDigest(String digest, byte[] data)
      throws IOException, GeneralSecurityException {
    if (!CloudCrypto.digest(data).equals(digest)) {
      throw new IOException("Object checksum mismatch");
    }
  }
}
