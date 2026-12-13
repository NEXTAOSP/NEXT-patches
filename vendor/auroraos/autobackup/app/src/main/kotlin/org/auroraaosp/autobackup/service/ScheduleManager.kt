// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup.service

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.util.Log
import org.auroraaosp.autobackup.ConfigStore

object ScheduleManager {
    private const val JOB_ID = 0x0A0B0C
    private const val TAG = "AuroraBackupSchedule"

    fun ensureScheduled(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(JOB_ID)
        val config = ConfigStore.load(context)
        if (!config.isRunnable() || config.intervalHours <= 0) return
        val period = config.intervalHours * 60L * 60L * 1000L
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, BackupJobService::class.java))
            .setPersisted(true)
            .setPeriodic(period)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setBackoffCriteria(60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build()
        val result = scheduler.schedule(job)
        if (result != JobScheduler.RESULT_SUCCESS) {
            Log.w(TAG, "JobScheduler rejected the backup schedule: $result")
        }
    }

    fun cancel(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }
}
