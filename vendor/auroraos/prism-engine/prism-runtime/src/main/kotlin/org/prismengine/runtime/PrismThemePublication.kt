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
        val input = try {
            context.contentResolver.openInputStream(activeUri)
        } catch (_: FileNotFoundException) {
            return PackSnapshot()
        } catch (_: SecurityException) {
            return PackSnapshot(diagnostic = "No permission to read the active Prism theme")
        }
        return try {
            val pack = input?.use { PackIo.import(it, File(context.cacheDir, "prism-read")) }
            PackSnapshot(pack)
        } catch (failure: Exception) {
            PackSnapshot(diagnostic = failure.message ?: failure.javaClass.simpleName)
        }
    }
}
