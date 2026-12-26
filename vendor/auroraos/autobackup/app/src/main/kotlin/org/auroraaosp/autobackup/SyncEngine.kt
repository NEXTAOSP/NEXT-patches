// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import org.json.JSONException

data class EngineResult(
    val ok: Boolean,
    val uploadedFiles: Int,
    val uploadedBytes: Long,
    val message: String,
    val cancelled: Boolean = false,
)

class SyncCancelledException : Exception("cancelled")

private class FileChangedException(path: String) : IOException("file changed while uploading: $path")

private class ResumeUploadException(val received: Long) : IOException("resume from server offset")

private data class UploadedFile(val key: String, val size: Long, val mtime: Long)

private data class TreeResult(val uploadedFiles: Int, val uploadedBytes: Long)

/**
 * Scans the selected SAF trees, uploads changed files in resumable chunks and
 * publishes one immutable snapshot per tree. It is a blocking engine; the
 * foreground service runs it on a worker thread.
 */
class SyncEngine(
    private val context: Context,
    private val config: BackupConfig,
    private val store: SyncStore,
    private val listener: Listener,
) {
    interface Listener {
        fun onStatus(text: String)
        fun onProgress(doneBytes: Long, totalBytes: Long, doneFiles: Int, totalFiles: Int)
    }

    fun run(cancelled: () -> Boolean): EngineResult {
        listener.onStatus(context.getString(R.string.sync_checking_zt))
        val zt = ZeroTierNetwork.inspect(config.host)
        if (config.requireZeroTier && !zt.usable()) {
            return EngineResult(false, 0, 0, ztProblem(zt))
        }
        val client = try {
            HostClient(config)
        } catch (error: Exception) {
            return EngineResult(false, 0, 0, describe(error))
        }
        listener.onStatus(context.getString(R.string.test_running))
        val info = try {
            client.info()
        } catch (error: Exception) {
            return EngineResult(false, 0, 0, describe(error))
        }
        if (info.protocol != 1) {
            return EngineResult(false, 0, 0, context.getString(R.string.sync_unsupported, info.protocol))
        }

        var uploadedFiles = 0
        var uploadedBytes = 0L
        var completedTrees = 0
        val failures = mutableListOf<String>()

        val syncTargets = mutableListOf<Pair<BackupDirectory, File?>>()
        config.directories.forEach { syncTargets += it to null }

        if (config.backupApps || config.backupSystemData || config.backupContactsAndSettings) {
            val outcome = try {
                SystemAndAppBackupEngine.runLocalArchives(
                    context = context,
                    config = config,
                    onStatus = { listener.onStatus(it) },
                    cancelled = cancelled,
                )
            } catch (_: SyncCancelledException) {
                return EngineResult(false, uploadedFiles, uploadedBytes, cancelledMessage(), true)
            }
            failures += outcome.warnings
            if (outcome.hasVbakArchives) {
                syncTargets += BackupDirectory(
                    SystemAndAppBackupEngine.LOCAL_VBAK_URI,
                    context.getString(R.string.tree_app_system_archives),
                ) to SystemAndAppBackupEngine.vbakDirectory()
            }
            if (outcome.hasSystemSnapshot) {
                syncTargets += BackupDirectory(
                    SystemAndAppBackupEngine.LOCAL_SYSTEM_SNAPSHOT_URI,
                    context.getString(R.string.tree_contacts_settings),
                ) to SystemAndAppBackupEngine.systemSnapshotDirectory(context)
            }
        }

        for ((directory, localDir) in syncTargets) {
            if (cancelled()) return EngineResult(false, uploadedFiles, uploadedBytes, cancelledMessage(), true)
            listener.onStatus(context.getString(R.string.sync_scanning, directory.label))
            val scan = try {
                if (localDir != null) {
                    TreeScanner.scanLocalDirectory(localDir, info.maxFiles, cancelled)
                } else {
                    TreeScanner.scan(context, Uri.parse(directory.uri), info.maxFiles, cancelled)
                }
            } catch (error: Exception) {
                failures += "${directory.label}: ${describe(error)}"
                continue
            }
            if (scan.errors.isNotEmpty()) {
                failures += "${directory.label}: " +
                    context.getString(R.string.sync_scan_errors, scan.errors.first())
                continue
            }
            if (scan.truncated) {
                failures += "${directory.label}: ${context.getString(R.string.sync_truncated)}"
                continue
            }
            try {
                val result = syncTree(client, info, directory, scan, cancelled)
                uploadedFiles += result.uploadedFiles
                uploadedBytes += result.uploadedBytes
                completedTrees++
            } catch (_: SyncCancelledException) {
                return EngineResult(false, uploadedFiles, uploadedBytes, cancelledMessage(), true)
            } catch (error: Exception) {
                failures += "${directory.label}: ${describe(error)}"
            }
        }
        if (cancelled()) return EngineResult(false, uploadedFiles, uploadedBytes, cancelledMessage(), true)

        val done = context.getString(R.string.sync_done, uploadedFiles, formatBytes(uploadedBytes))
        return when {
            failures.isEmpty() && uploadedFiles == 0 && completedTrees > 0 ->
                EngineResult(true, 0, 0, context.getString(R.string.sync_nothing))
            failures.isEmpty() ->
                EngineResult(true, uploadedFiles, uploadedBytes, done)
            completedTrees > 0 ->
                EngineResult(false, uploadedFiles, uploadedBytes, context.getString(R.string.sync_partial, failures.joinToString("; ")))
            else ->
                EngineResult(false, uploadedFiles, uploadedBytes, context.getString(R.string.sync_failed, failures.joinToString("; ")))
        }
    }

    private fun syncTree(
        client: HostClient,
        info: HostInfo,
        directory: BackupDirectory,
        scan: ScanResult,
        cancelled: () -> Boolean,
    ): TreeResult {
        val source = sourceId(directory.uri)
        val previous = store.files(source)
        val stored = store.pending(source)
        val run = if (stored != null && stored.started > 0) {
            stored
        } else {
            PendingRun(newRunId(), System.currentTimeMillis() / 1000).also {
                store.setPending(source, it)
            }
        }
        try {
            client.createRun(run.runId, source, directory.label, config.deviceName, run.started)
        } catch (error: HostException) {
            if (error.code != "run_conflict" && error.code != "run_committed") throw error
            val replacement = PendingRun(newRunId(), System.currentTimeMillis() / 1000)
            store.setPending(source, replacement)
            client.createRun(replacement.runId, source, directory.label, config.deviceName, replacement.started)
            return syncTreeWithRun(client, info, directory, scan, source, previous, replacement, cancelled)
        }
        return syncTreeWithRun(client, info, directory, scan, source, previous, run, cancelled)
    }

    private fun syncTreeWithRun(
        client: HostClient,
        info: HostInfo,
        directory: BackupDirectory,
        scan: ScanResult,
        source: String,
        previous: Map<String, IndexedFile>,
        run: PendingRun,
        cancelled: () -> Boolean,
    ): TreeResult {
        val filesByPath = scan.files.associateBy { it.path }
        val entries = mutableMapOf<String, CommitFile>()
        val uploads = mutableListOf<ScannedFile>()
        var skipped = scan.skipped

        for (file in scan.files) {
            if (cancelled()) throw SyncCancelledException()
            val old = previous[file.path]
            if (old != null && old.size == file.size && file.mtime > 0 &&
                old.mtime == file.mtime && old.sha256.length == 64
            ) {
                entries[file.path] = CommitFile(file.path, file.size, file.mtime, sha256 = old.sha256)
            } else if (file.size > info.maxFileBytes) {
                if (previous.containsKey(file.path)) {
                    throw IOException(context.getString(R.string.sync_file_too_large, file.path))
                }
                skipped++
            } else {
                uploads += file
            }
        }

        var uploadedBytes = 0L
        var doneFiles = 0
        val totalBytes = uploads.sumOf { it.size }
        listener.onProgress(0, totalBytes, 0, uploads.size)
        for (file in uploads) {
            if (cancelled()) throw SyncCancelledException()
            listener.onStatus(
                context.getString(R.string.sync_uploading, doneFiles + 1, uploads.size),
            )
            val uploaded = uploadFile(client, run.runId, file, cancelled) { delta ->
                uploadedBytes += delta
                listener.onProgress(uploadedBytes, totalBytes, doneFiles, uploads.size)
            }
            entries[file.path] = CommitFile(
                path = file.path,
                size = uploaded.size,
                mtime = uploaded.mtime,
                key = uploaded.key,
            )
            doneFiles++
            listener.onProgress(uploadedBytes, totalBytes, doneFiles, uploads.size)
        }

        listener.onStatus(context.getString(R.string.sync_committing, run.runId.take(12)))
        val manifest = commitWithRetry(client, info, run.runId, entries, filesByPath, cancelled) { delta ->
            uploadedBytes += delta
            listener.onProgress(uploadedBytes, totalBytes, doneFiles, uploads.size)
        }
        store.updateTree(source, directory.uri, manifest.files)
        store.clearPending(source)
        listener.onProgress(uploadedBytes, totalBytes, doneFiles, uploads.size)
        if (skipped > 0) {
            listener.onStatus(context.getString(R.string.sync_skipped, skipped))
        }
        return TreeResult(doneFiles, uploadedBytes)
    }

    private fun commitWithRetry(
        client: HostClient,
        info: HostInfo,
        runId: String,
        entries: MutableMap<String, CommitFile>,
        filesByPath: Map<String, ScannedFile>,
        cancelled: () -> Boolean,
        onBytes: (Long) -> Unit,
    ): BackupManifest {
        var manifest = try {
            client.commit(runId, entries.values.toList())
        } catch (error: HostException) {
            if (error.code != "missing_blobs" && error.code != "size_mismatch") throw error
            val retryPaths = error.paths.ifEmpty { entries.keys.toList() }
            for (path in retryPaths) {
                if (cancelled()) throw SyncCancelledException()
                val file = filesByPath[path] ?: continue
                val entry = entries[path] ?: continue
                entry.key?.let { key -> runCatching { client.deleteStaged(runId, key) } }
                if (file.size > info.maxFileBytes) {
                    entries.remove(path)
                    continue
                }
                val uploaded = uploadFile(client, runId, file, cancelled, onBytes)
                entries[path] = CommitFile(path, uploaded.size, uploaded.mtime, key = uploaded.key)
            }
            client.commit(runId, entries.values.toList())
        }
        return manifest
    }

    private fun uploadFile(
        client: HostClient,
        runId: String,
        file: ScannedFile,
        cancelled: () -> Boolean,
        onBytes: (Long) -> Unit,
    ): UploadedFile {
        var attempt = 0
        var size = file.size
        var mtime = file.mtime
        while (true) {
            attempt++
            if (attempt > 4) throw IOException("cannot upload ${file.path}: too many retries")
            if (cancelled()) throw SyncCancelledException()
            val stat = TreeScanner.stat(context, file)
            if (stat != null) {
                size = stat.first
                mtime = stat.second
            }
            val key = keyFor(file.path, size, mtime)
            try {
                var offset = client.stagedOffset(runId, key)
                if (offset > size) {
                    client.deleteStaged(runId, key)
                    offset = 0
                }
                if (offset < size) {
                    val input = if (file.uri.scheme == "file") {
                        FileInputStream(File(file.uri.path ?: throw IOException("invalid file path: ${file.path}")))
                    } else {
                        context.contentResolver.openInputStream(file.uri)
                    } ?: throw IOException("cannot open ${file.path}")
                    input.use { stream ->
                        skipFully(stream, offset)
                        val buffer = ByteArray(CHUNK_SIZE)
                        var position = offset
                        while (position < size) {
                            if (cancelled()) throw SyncCancelledException()
                            val want = minOf(CHUNK_SIZE.toLong(), size - position).toInt()
                            val read = readFully(stream, buffer, want)
                            if (read < want) throw FileChangedException(file.path)
                            uploadChunkWithRetry(client, runId, key, position, size, buffer, read)
                            position += read
                            onBytes(read.toLong())
                        }
                    }
                } else if (size == 0L) {
                    client.uploadChunk(runId, key, 0, 0, ByteArray(0), 0)
                }
                val after = TreeScanner.stat(context, file)
                if (after != null && (after.first != size || (mtime > 0 && after.second != mtime))) {
                    throw FileChangedException(file.path)
                }
                return UploadedFile(key, size, mtime)
            } catch (error: ResumeUploadException) {
                if (error.received > size) {
                    runCatching { client.deleteStaged(runId, key) }
                }
                continue
            } catch (error: FileChangedException) {
                runCatching { client.deleteStaged(runId, key) }
                if (attempt >= 3) throw error
                continue
            }
        }
    }

    private fun uploadChunkWithRetry(
        client: HostClient,
        runId: String,
        key: String,
        offset: Long,
        total: Long,
        buffer: ByteArray,
        length: Int,
    ) {
        var last: Exception? = null
        for (attempt in 0 until 3) {
            try {
                client.uploadChunk(runId, key, offset, total, buffer, length)
                return
            } catch (error: ResumeUploadException) {
                throw error
            } catch (error: OffsetMismatchException) {
                throw ResumeUploadException(error.received)
            } catch (error: HostException) {
                if (error.status !in 500..599) throw error
                last = error
            } catch (error: IOException) {
                last = error
            }
            if (attempt < 2) {
                try {
                    Thread.sleep(1_000L shl attempt)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("interrupted", interrupted)
                }
            }
        }
        throw last ?: IOException("chunk upload failed")
    }

    private fun ztProblem(status: ZeroTierStatus): String = when {
        !status.present -> context.getString(R.string.zt_missing)
        !status.up -> context.getString(R.string.zt_down)
        !status.hasRoutableAddress() -> context.getString(R.string.zt_no_address)
        status.target == null -> context.getString(R.string.zt_target_not_ip)
        !status.containsTarget() -> context.getString(
            R.string.zt_target_outside,
            config.host,
            status.addressSummary(),
        )
        else -> context.getString(R.string.sync_failed, "ZeroTier is not ready")
    }

    private fun cancelledMessage(): String = context.getString(R.string.sync_cancelled)

    private fun describe(error: Exception): String {
        if (error is HostException) {
            return when (error.code) {
                "unauthorized" -> context.getString(R.string.err_bad_token)
                else -> error.message ?: error.code
            }
        }
        if (error is javax.net.ssl.SSLException) {
            return context.getString(R.string.err_tls, error.message ?: "certificate verification failed")
        }
        if (error is java.net.ConnectException || error is java.net.SocketTimeoutException ||
            error is java.net.UnknownHostException
        ) {
            return context.getString(R.string.err_network, error.message ?: error.javaClass.simpleName)
        }
        if (error is JSONException) return "invalid response from host"
        return error.message ?: error.javaClass.simpleName
    }

    companion object {
        private const val CHUNK_SIZE = 8 * 1024 * 1024
        private val RANDOM = SecureRandom()

        fun sourceId(uri: String): String =
            sha256Hex(uri.toByteArray(Charsets.UTF_8)).substring(0, 16)

        fun keyFor(path: String, size: Long, mtime: Long): String {
            val material = "$path\u0000$size\u0000$mtime".toByteArray(Charsets.UTF_8)
            return sha256Hex(material).substring(0, 32)
        }

        private fun newRunId(): String {
            val bytes = ByteArray(16)
            RANDOM.nextBytes(bytes)
            return bytes.joinToString("") { String.format(Locale.US, "%02x", it.toInt() and 0xff) }
        }

        private fun sha256Hex(value: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(value).joinToString("") {
                String.format(Locale.US, "%02x", it.toInt() and 0xff)
            }

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val units = arrayOf("KiB", "MiB", "GiB", "TiB")
            var value = bytes.toDouble()
            var unit = -1
            while (value >= 1024 && unit < units.lastIndex) {
                value /= 1024
                unit++
            }
            return String.format(Locale.US, "%.1f %s", value, units[unit])
        }

        private fun skipFully(stream: InputStream, bytes: Long) {
            var remaining = bytes
            val scratch = ByteArray(8 * 1024)
            while (remaining > 0) {
                val skipped = stream.skip(remaining)
                if (skipped > 0) {
                    remaining -= skipped
                    continue
                }
                val read = stream.read(scratch, 0, minOf(remaining, scratch.size.toLong()).toInt())
                if (read < 0) throw IOException("unexpected end of file")
                remaining -= read
            }
        }

        private fun readFully(stream: InputStream, buffer: ByteArray, wanted: Int): Int {
            var total = 0
            while (total < wanted) {
                val read = stream.read(buffer, total, wanted - total)
                if (read < 0) break
                total += read
            }
            return total
        }
    }
}
