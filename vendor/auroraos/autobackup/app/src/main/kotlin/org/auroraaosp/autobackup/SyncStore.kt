// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.json.JSONObject

data class IndexedFile(val size: Long, val mtime: Long, val sha256: String)

data class PendingRun(val runId: String, val started: Long)

class TreeState(
    val uri: String,
    val files: MutableMap<String, IndexedFile> = mutableMapOf(),
    var lastSuccess: Long = 0,
)

/**
 * Small persistent index of the last committed snapshot per selected tree, plus
 * the current resumable run id. It contains no credentials or file content.
 */
class SyncStore(context: Context) {
    private val file = File(context.filesDir, "sync-store.json")
    private val trees = mutableMapOf<String, TreeState>()
    private val pending = mutableMapOf<String, PendingRun>()

    init {
        load()
    }

    fun files(source: String): Map<String, IndexedFile> = trees[source]?.files ?: emptyMap()

    fun pending(source: String): PendingRun? = pending[source]

    fun setPending(source: String, run: PendingRun) {
        pending[source] = run
        save()
    }

    fun clearPending(source: String) {
        if (pending.remove(source) != null) save()
    }

    fun updateTree(source: String, uri: String, files: List<ManifestFile>) {
        val state = trees.getOrPut(source) { TreeState(uri) }
        state.files.clear()
        for (file in files) {
            if (file.sha256.length != 64) continue
            state.files[file.path] = IndexedFile(file.size, file.mtime, file.sha256)
        }
        state.lastSuccess = System.currentTimeMillis()
        save()
    }

    fun lastSuccess(): Long = trees.values.maxOfOrNull { it.lastSuccess } ?: 0

    private fun load() {
        if (!file.exists()) return
        try {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val treeObject = json.optJSONObject("trees") ?: JSONObject()
            for (source in treeObject.keys()) {
                val item = treeObject.optJSONObject(source) ?: continue
                val filesObject = item.optJSONObject("files") ?: JSONObject()
                val state = TreeState(item.optString("uri"), mutableMapOf(), item.optLong("last_success", 0))
                for (path in filesObject.keys()) {
                    val entry = filesObject.optJSONObject(path) ?: continue
                    val sha = entry.optString("sha256")
                    if (sha.length != 64) continue
                    state.files[path] = IndexedFile(
                        size = entry.optLong("size", -1),
                        mtime = entry.optLong("mtime", 0),
                        sha256 = sha,
                    )
                }
                trees[source] = state
            }
            val pendingObject = json.optJSONObject("pending") ?: JSONObject()
            for (source in pendingObject.keys()) {
                val item = pendingObject.optJSONObject(source) ?: continue
                val run = item.optString("run")
                if (run.length == 32 && run.all { it in "0123456789abcdef" }) {
                    pending[source] = PendingRun(run, item.optLong("started", 0))
                }
            }
        } catch (_: Exception) {
            trees.clear()
            pending.clear()
        }
    }

    @Synchronized
    private fun save() {
        val treeObject = JSONObject()
        for ((source, state) in trees) {
            val filesObject = JSONObject()
            for ((path, entry) in state.files) {
                filesObject.put(
                    path,
                    JSONObject()
                        .put("size", entry.size)
                        .put("mtime", entry.mtime)
                        .put("sha256", entry.sha256),
                )
            }
            treeObject.put(
                source,
                JSONObject()
                    .put("uri", state.uri)
                    .put("last_success", state.lastSuccess)
                    .put("files", filesObject),
            )
        }
        val pendingObject = JSONObject()
        for ((source, run) in pending) {
            pendingObject.put(source, JSONObject().put("run", run.runId).put("started", run.started))
        }
        val json = JSONObject()
            .put("version", 1)
            .put("trees", treeObject)
            .put("pending", pendingObject)
        val temporary = File(file.parentFile, "${file.name}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(json.toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            if (!temporary.renameTo(file)) {
                if (!file.delete() || !temporary.renameTo(file)) {
                    throw IOException("cannot replace sync index")
                }
            }
        } catch (error: IOException) {
            temporary.delete()
            throw error
        }
    }
}
