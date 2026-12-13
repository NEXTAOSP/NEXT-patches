// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.ztaccount

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context

object JoinScheduler {
    private const val JOB_ID = 4201
    const val RETRY_DELAY_MS = 2 * 60 * 1000L
    const val OK_DELAY_MS = 3 * 60 * 60 * 1000L

    /** Schedule an immediate attempt (boot, pairing change, switch on). */
    fun schedule(context: Context) = scheduleNext(context, 0L)

    fun scheduleNext(context: Context, delayMs: Long) {
        val prefs = Prefs(context)
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(JOB_ID)
        if (!prefs.autoJoin) return
        if (!prefs.hasPairing && prefs.config == null) return
        val job = JobInfo.Builder(
            JOB_ID,
            ComponentName(context, AutoJoinJobService::class.java),
        )
            .setPersisted(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(delayMs.coerceAtLeast(0L))
            .build()
        runCatching { scheduler.schedule(job) }
    }

    fun cancel(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }
}
