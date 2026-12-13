// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.auroraaosp.proxy.data.DaemonClient
import org.auroraaosp.proxy.data.ProxyRepository
import org.json.JSONObject
import java.util.concurrent.Executors

/** Hourly, network-constrained subscription check. It never stops a running core. */
class ProfileSyncJobService : JobService() {
    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters): Boolean {
        executor.execute {
            val result = runBlocking { ProfileSync.run(applicationContext) }
            getSharedPreferences("profile_sync", MODE_PRIVATE).edit()
                .putString("last_error", result.errors.joinToString("\n"))
                .putLong("last_run", System.currentTimeMillis())
                .apply()
            jobFinished(params, false)
            executor.shutdown()
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        executor.shutdownNow()
        return true
    }
}

object ProfileSyncScheduler {
    private const val JOB_ID = 4210
    private const val INTERVAL_MS = 60 * 60 * 1000L

    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(JOB_ID)
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, ProfileSyncJobService::class.java))
            .setPersisted(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(INTERVAL_MS)
            .build()
        runCatching { scheduler.schedule(job) }
    }

    fun cancel(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }
}

object ProfileSync {
    data class Result(val updated: Int, val errors: List<String>)

    suspend fun run(context: Context): Result = withContext(Dispatchers.IO) {
        val repo = ProxyRepository(context)
        var state = repo.loadState()
        if (state.profiles.isEmpty()) return@withContext Result(0, emptyList())
        val daemon = DaemonClient()
        val status = daemon.getStatus()
        val overrides = state.settings.toDaemonOverrideJson()
        val errors = mutableListOf<String>()
        var updated = 0
        for (profile in state.profiles) {
            if (profile.url.isBlank()) continue
            val fetchedResult = repo.fetchSubscription(profile.url)
            if (fetchedResult.isFailure) {
                errors += "${profile.name}: ${fetchedResult.exceptionOrNull()?.message}"
                continue
            }
            val fetched = fetchedResult.getOrThrow()
            // Validate first. If it fails, the previous profile and running core stay untouched.
            val validated = daemon.compilePreview(fetched.content, false, overrides)
            if (validated.isFailure) {
                errors += "${profile.name}: ${validated.exceptionOrNull()?.message}"
                continue
            }
            // If the effective (compiled) config is identical, only refresh metadata.
            // Reloading an unchanged config would needlessly reset established connections.
            val oldContent = repo.readProfileContent(profile.id)
            val oldCompiled = if (oldContent.isBlank()) null else
                daemon.compilePreview(oldContent, false, overrides).getOrNull()
            val unchanged = oldCompiled != null &&
                oldCompiled.trim() == validated.getOrThrow().trim()
            if (!unchanged) {
                val isActiveRunning = status.isRunning && profile.id == state.activeProfileId
                if (isActiveRunning) {
                    val req = JSONObject()
                        .put("profile_yaml", fetched.content)
                        .put("subscription", false)
                        .put("overrides", overrides)
                    val reload = daemon.reload(req)
                    if (reload.isFailure) {
                        errors += "${profile.name}: 热重载失败 ${reload.exceptionOrNull()?.message}"
                        continue
                    }
                }
                repo.writeProfileContent(profile.id, fetched.content)
            }
            state = state.copy(profiles = state.profiles.map {
                if (it.id == profile.id) it.copy(
                    lastUpdatedMs = System.currentTimeMillis(),
                    uploadBytes = fetched.uploadBytes,
                    downloadBytes = fetched.downloadBytes,
                    totalBytes = fetched.totalBytes,
                    expireEpochSec = fetched.expireEpochSec,
                ) else it
            })
            updated++
        }
        if (updated > 0) repo.saveState(state)
        Result(updated, errors)
    }
}
