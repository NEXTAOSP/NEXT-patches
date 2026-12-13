// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup.service

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Intent
import android.util.Log
import org.auroraaosp.autobackup.ConfigStore
import org.auroraaosp.autobackup.R
import org.auroraaosp.autobackup.ZeroTierNetwork

class BackupJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        if (SyncService.running) return false
        val config = ConfigStore.load(this)
        if (!config.isRunnable()) {
            ScheduleManager.cancel(this)
            return false
        }
        if (config.requireZeroTier) {
            val status = ZeroTierNetwork.inspect(config.host)
            if (!status.usable()) return false
        }
        return try {
            val intent = Intent(this, SyncService::class.java)
                .putExtra(SyncService.EXTRA_MANUAL, false)
            startForegroundService(intent)
            false
        } catch (error: Exception) {
            Log.w(TAG, "cannot start the sync service", error)
            Notifications.showResult(
                this,
                getString(R.string.notif_fail_title),
                getString(R.string.sync_failed, error.message ?: "cannot start the backup service"),
                false,
            )
            false
        }
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val TAG = "AuroraBackupJob"
    }
}
