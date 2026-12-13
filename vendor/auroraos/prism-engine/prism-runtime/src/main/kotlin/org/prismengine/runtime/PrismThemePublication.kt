// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Cross-process access to the pack committed by the system theme publisher. */
object PrismThemePublication {
    val activeUri: Uri = Uri.parse("content://org.prismengine.studio.theme/active.prism")

    /** Columns returned by the publisher for cache invalidation. */
    const val COLUMN_SIZE = "size"
    const val COLUMN_LAST_MODIFIED = "last_modified"

    private data class Stamp(val size: Long, val modified: Long)

    private data class Cached(val stamp: Stamp, val snapshot: PackSnapshot)

    /**
     * Every host process keeps at most one validated pack. [read] is called from Settings,
     * SystemUI and Launcher composition paths, so re-parsing the same 32 MiB archive on each
     * screen would cause visible jank and duplicate allocations.
     */
    @Volatile
    private var cached: Cached? = null

    fun sessionDirectory(context: Context): File = File(context.filesDir, "prism")

    fun activeFile(context: Context): File = File(sessionDirectory(context), "active.prism")

    /** Register before the initial load so concurrent publications are observed. */
    fun observe(context: Context): Flow<PackSnapshot> {
        val app = context.applicationContext
        return callbackFlow {
            val observer = object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    trySend(Unit)
                }
            }
            app.contentResolver.registerContentObserver(activeUri, false, observer)
            trySend(Unit)
            awaitClose { app.contentResolver.unregisterContentObserver(observer) }
        }.buffer(Channel.CONFLATED)
            .map { withContext(Dispatchers.IO) { read(app) } }
            .catch { failure ->
                if (failure !is Exception) throw failure
                emit(PackSnapshot(diagnostic = failure.message ?: failure.javaClass.simpleName))
            }
            .distinctUntilChanged { old, new -> old.matches(new) }
    }

    /** Call off the main thread. The caller must hold READ_ACTIVE_THEME. */
    fun read(context: Context): PackSnapshot {
        val app = context.applicationContext
        val stamp = queryStamp(app)
        val current = cached
        if (stamp != null && current?.stamp == stamp) return current.snapshot

        val snapshot = readUncached(app)
        if (stamp != null) cached = Cached(stamp, snapshot)
        return snapshot
    }

    private fun queryStamp(context: Context): Stamp? = runCatching {
        context.contentResolver.query(
            activeUri,
            arrayOf(COLUMN_SIZE, COLUMN_LAST_MODIFIED),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) Stamp(cursor.getLong(0), cursor.getLong(1)) else Stamp(0, 0)
        }
    }.getOrNull()

    private fun readUncached(context: Context): PackSnapshot {
        val input = try {
            context.contentResolver.openInputStream(activeUri)
        } catch (_: FileNotFoundException) {
            return PackSnapshot()
        } catch (_: SecurityException) {
            return PackSnapshot(diagnostic = "No permission to read the active Prism theme")
        } catch (failure: Exception) {
            return PackSnapshot(diagnostic = failure.message ?: failure.javaClass.simpleName)
        }
        return try {
            input?.use { stream ->
                PackSnapshot(PackIo.import(stream, File(context.cacheDir, "prism-read")))
            } ?: PackSnapshot()
        } catch (failure: Exception) {
            PackSnapshot(diagnostic = failure.message ?: failure.javaClass.simpleName)
        }
    }
}
