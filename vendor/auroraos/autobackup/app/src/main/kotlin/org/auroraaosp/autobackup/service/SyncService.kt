// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import org.auroraaosp.autobackup.ConfigStore
import org.auroraaosp.autobackup.R
import org.auroraaosp.autobackup.SyncEngine
import org.auroraaosp.autobackup.SyncStore

class SyncService : Service(), SyncEngine.Listener {
    companion object {
        const val ACTION_RUN = "org.auroraaosp.autobackup.action.RUN"
        const val ACTION_CANCEL = "org.auroraaosp.autobackup.action.CANCEL"
        const val EXTRA_MANUAL = "manual"

        @Volatile
        var running: Boolean = false
            private set
    }

    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var cancelled = false

    @Volatile
    private var lastStatus = ""

    @Volatile
    private var lastNotify = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelled = true
            lastStatus = getString(R.string.sync_cancelled)
            if (running) updateProgress(0, 0, true) else stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        running = true
        cancelled = false
        Notifications.createChannels(this)
        startForeground(
            Notifications.PROGRESS_ID,
            Notifications.progress(this, getString(R.string.sync_checking_zt), true, 0, 0),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        val config = ConfigStore.load(this)
        if (!config.isRunnable()) {
            finish(
                getString(R.string.notif_fail_title),
                getString(R.string.toast_not_configured),
                false,
            )
            return START_NOT_STICKY
        }
        wakeLock = (getSystemService(PowerManager::class.java)?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "aurora-backup:sync",
        ))?.apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
        worker = Thread({
            var title = getString(R.string.notif_fail_title)
            var text = getString(R.string.sync_failed, "unknown error")
            var ok = false
            try {
                val engine = SyncEngine(this, config, SyncStore(this), this)
                val result = engine.run { cancelled }
                title = when {
                    result.cancelled -> getString(R.string.notif_cancelled_title)
                    result.ok -> getString(R.string.notif_ok_title)
                    else -> getString(R.string.notif_fail_title)
                }
                text = result.message
                ok = result.ok
            } catch (error: Exception) {
                text = getString(R.string.sync_failed, error.message ?: error.javaClass.simpleName)
            } finally {
                finish(title, text, ok)
            }
        }, "aurora-backup-sync")
        worker?.start()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cancelled = true
        // Keep the flag while the worker is alive; its finally block clears it.
        if (worker?.isAlive != true) running = false
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onStatus(text: String) {
        lastStatus = text
        updateProgress(0, 0, true)
    }

    override fun onProgress(doneBytes: Long, totalBytes: Long, doneFiles: Int, totalFiles: Int) {
        updateProgress(doneBytes, totalBytes, totalBytes <= 0)
    }

    private fun updateProgress(done: Long, total: Long, indeterminate: Boolean) {
        val now = System.currentTimeMillis()
        if (!indeterminate && now - lastNotify < 500) return
        lastNotify = now
        val text = lastStatus.ifBlank { getString(R.string.notif_scanning) }
        val notification = Notifications.progress(this, text, indeterminate, done, total)
        getSystemService(android.app.NotificationManager::class.java)?.notify(Notifications.PROGRESS_ID, notification)
    }

    private fun finish(title: String, text: String, ok: Boolean) {
        releaseWakeLock()
        Notifications.showResult(this, title, text, ok)
        stopForeground(STOP_FOREGROUND_REMOVE)
        Notifications.cancelProgress(this)
        running = false
        stopSelf()
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.takeIf { it.isHeld }?.release()
        }
        wakeLock = null
    }
}
