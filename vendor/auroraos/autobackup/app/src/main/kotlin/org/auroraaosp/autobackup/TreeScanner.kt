// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.nio.file.Files
import java.util.ArrayDeque

data class ScannedFile(
    val treeUri: Uri,
    val documentId: String,
    val path: String,
    val uri: Uri,
    val size: Long,
    val mtime: Long,
)

data class ScanResult(
    val files: List<ScannedFile>,
    val skipped: Int,
    val errors: List<String>,
    val truncated: Boolean = false,
)

object TreeScanner {
    private const val MAX_DEPTH = 64
    private const val MAX_PATH = 4096
    private val PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    fun displayName(context: Context, treeUri: Uri): String {
        return try {
            val documentId = DocumentsContract.getTreeDocumentId(treeUri)
            val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
            context.contentResolver.query(
                documentUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            } ?: treeUri.lastPathSegment ?: treeUri.toString()
        } catch (_: Exception) {
            treeUri.lastPathSegment ?: treeUri.toString()
        }
    }

    fun scan(
        context: Context,
        treeUri: Uri,
        maxFiles: Int,
        cancelled: () -> Boolean,
    ): ScanResult {
        val files = mutableListOf<ScannedFile>()
        val errors = mutableListOf<String>()
        var skipped = 0
        var truncated = false
        val rootId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (error: Exception) {
            return ScanResult(emptyList(), 0, listOf(error.message ?: "tree is not readable"))
        }
        val queue = ArrayDeque<Pair<String, String>>()
        queue.add(rootId to "")
        var visitedDirectories = 0
        while (queue.isNotEmpty()) {
            if (cancelled()) break
            val (documentId, prefix) = queue.removeFirst()
            if (visitedDirectories++ > MAX_DEPTH * 1024) {
                truncated = true
                break
            }
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            try {
                context.contentResolver.query(children, PROJECTION, null, null, null)?.use { cursor ->
                    val idIndex = cursor.getColumnIndexOrThrow(PROJECTION[0])
                    val nameIndex = cursor.getColumnIndexOrThrow(PROJECTION[1])
                    val mimeIndex = cursor.getColumnIndexOrThrow(PROJECTION[2])
                    val sizeIndex = cursor.getColumnIndexOrThrow(PROJECTION[3])
                    val mtimeIndex = cursor.getColumnIndexOrThrow(PROJECTION[4])
                    while (cursor.moveToNext()) {
                        if (cancelled()) return@use
                        if (files.size >= maxFiles) {
                            truncated = true
                            return@use
                        }
                        val childId = cursor.getString(idIndex) ?: continue
                        val name = cursor.getString(nameIndex) ?: continue
                        if (name.isEmpty() || name == "." || name == ".." || name.contains('/') || name.contains('\\')) {
                            skipped++
                            continue
                        }
                        if (name.any { it < ' ' || it == '\u007f' }) {
                            skipped++
                            continue
                        }
                        val path = if (prefix.isEmpty()) name else "$prefix/$name"
                        if (path.length > MAX_PATH) {
                            skipped++
                            continue
                        }
                        val mime = cursor.getString(mimeIndex).orEmpty()
                        val size = if (cursor.isNull(sizeIndex)) -1L else cursor.getLong(sizeIndex)
                        val rawMtime = if (cursor.isNull(mtimeIndex)) 0L else cursor.getLong(mtimeIndex)
                        val mtime = if (rawMtime < 0) 0L else rawMtime
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (path.count { it == '/' } < MAX_DEPTH) {
                                queue.add(childId to path)
                            } else {
                                truncated = true
                            }
                        } else {
                            val resolvedSize = if (size >= 0) size else descriptorSize(context, treeUri, childId)
                            if (resolvedSize == null) {
                                if (errors.size < 20) errors += "cannot determine size: $path"
                                skipped++
                                continue
                            }
                            files += ScannedFile(
                                treeUri = treeUri,
                                documentId = childId,
                                path = path,
                                uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId),
                                size = resolvedSize,
                                mtime = mtime,
                            )
                        }
                    }
                } ?: run {
                    if (errors.size < 20) errors += "cannot list ${if (prefix.isEmpty()) "the selected directory" else prefix}"
                }
            } catch (error: SecurityException) {
                if (errors.size < 20) errors += "permission denied: ${if (prefix.isEmpty()) "root" else prefix}"
            } catch (error: Exception) {
                if (errors.size < 20) errors += (error.message ?: "cannot list directory").take(200)
            }
            if (truncated) break
        }
        files.sortBy { it.path }
        return ScanResult(files, skipped, errors, truncated)
    }

    fun scanLocalDirectory(
        root: File,
        maxFiles: Int,
        cancelled: () -> Boolean,
    ): ScanResult {
        if (!root.isDirectory || !root.canRead()) {
            return ScanResult(emptyList(), 0, listOf("directory is not readable: ${root.absolutePath}"))
        }
        val files = mutableListOf<ScannedFile>()
        val errors = mutableListOf<String>()
        var skipped = 0
        var truncated = false
        val rootUri = Uri.fromFile(root)
        val queue = ArrayDeque<Pair<File, String>>()
        queue.add(root to "")
        var visitedDirectories = 0
        while (queue.isNotEmpty()) {
            if (cancelled()) break
            val (dir, prefix) = queue.removeFirst()
            if (visitedDirectories++ > MAX_DEPTH * 1024) {
                truncated = true
                break
            }
            val children = dir.listFiles()
            if (children == null) {
                if (errors.size < 20) errors += "cannot list ${if (prefix.isEmpty()) root.name else prefix}"
                continue
            }
            for (child in children) {
                if (cancelled()) break
                if (files.size >= maxFiles) {
                    truncated = true
                    break
                }
                val name = child.name
                if (name.isEmpty() || name == "." || name == ".." || name.endsWith(".tmp") ||
                    name.contains('/') || name.contains('\\') || name.any { it < ' ' || it == '\u007f' }
                ) {
                    skipped++
                    continue
                }
                if (runCatching { Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)) {
                    skipped++
                    continue
                }
                val path = if (prefix.isEmpty()) name else "$prefix/$name"
                if (path.length > MAX_PATH) {
                    skipped++
                    continue
                }
                if (child.isDirectory) {
                    if (path.count { it == '/' } < MAX_DEPTH) {
                        queue.add(child to path)
                    } else {
                        truncated = true
                    }
                } else if (child.isFile && child.canRead()) {
                    files += ScannedFile(
                        treeUri = rootUri,
                        documentId = path,
                        path = path,
                        uri = Uri.fromFile(child),
                        size = child.length(),
                        mtime = child.lastModified().coerceAtLeast(0L),
                    )
                } else {
                    skipped++
                }
            }
            if (truncated) break
        }
        files.sortBy { it.path }
        return ScanResult(files, skipped, errors, truncated)
    }

    fun stat(context: Context, file: ScannedFile): Pair<Long, Long>? {
        if (file.uri.scheme == "file") {
            val localPath = file.uri.path ?: return null
            val f = File(localPath)
            if (!f.isFile) return null
            return f.length() to f.lastModified().coerceAtLeast(0L)
        }
        return try {
            context.contentResolver.query(
                file.uri,
                arrayOf(DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val size = if (cursor.isNull(0)) -1L else cursor.getLong(0)
                val rawMtime = if (cursor.isNull(1)) 0L else cursor.getLong(1)
                val mtime = if (rawMtime < 0) 0L else rawMtime
                size to mtime
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun descriptorSize(context: Context, treeUri: Uri, documentId: String): Long? {
        return try {
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                val length = descriptor.length
                if (length >= 0) length else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
