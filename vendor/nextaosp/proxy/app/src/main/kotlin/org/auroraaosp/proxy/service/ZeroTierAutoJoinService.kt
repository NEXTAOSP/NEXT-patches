// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.auroraaosp.proxy.account.AccountApiClient
import org.auroraaosp.proxy.account.AccountDeviceIds
import org.auroraaosp.proxy.account.AccountDeviceKey
import org.auroraaosp.proxy.account.AccountStore
import org.auroraaosp.proxy.account.AccountZtConfig
import org.auroraaosp.proxy.account.ZeroTierAccountClient
import org.auroraaosp.proxy.data.ZeroTierClient
import org.auroraaosp.proxy.data.ZeroTierSettingsStore

object ZeroTierJoinScheduler {
    private const val JOB_ID = 4201
    const val RETRY_DELAY_MS = 2 * 60 * 1000L
    const val OK_DELAY_MS = 3 * 60 * 60 * 1000L

    fun schedule(context: Context) = scheduleNext(context, 0L)

    /** Schedule only if enabled and no pending job exists (safe for Activity onCreate). */
    fun ensureScheduled(context: Context) {
        val settings = ZeroTierSettingsStore(context).load()
        if (!settings.autoConnectOnBoot) return
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(JOB_ID) != null) return
        scheduleNext(context, OK_DELAY_MS)
    }

    fun scheduleNext(context: Context, delayMs: Long) {
        val settings = ZeroTierSettingsStore(context).load()
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(JOB_ID)
        if (!settings.autoConnectOnBoot) return
        val job = JobInfo.Builder(
            JOB_ID,
            ComponentName(context, ZeroTierAutoJoinJobService::class.java),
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

class ZeroTierAutoJoinJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                val nextDelay = runAutoJoin()
                if (nextDelay != null) {
                    ZeroTierJoinScheduler.scheduleNext(applicationContext, nextDelay)
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        activeJob?.cancel()
        activeJob = null
        return false
    }

    override fun onDestroy() {
        activeJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runAutoJoin(): Long? {
        val settings = ZeroTierSettingsStore(applicationContext).load()
        if (!settings.autoConnectOnBoot) return null
        val zt = ZeroTierClient()
        val status = zt.getStatus(settings.activeNetworkId)
        if (status.isOnline) {
            return ZeroTierJoinScheduler.OK_DELAY_MS
        }

        val accountStore = AccountStore(applicationContext)
        val savedCfg = accountStore.config
        if (savedCfg != null) {
            val ok = runCatching { ZeroTierAccountClient(zt).restore(savedCfg) }.isSuccess
            return if (ok) ZeroTierJoinScheduler.OK_DELAY_MS else ZeroTierJoinScheduler.RETRY_DELAY_MS
        }

        val ids = runCatching { AccountDeviceIds.read(applicationContext) }.getOrNull()
        if (ids != null && accountStore.serverUrl.isNotBlank()) {
            val lookupResult = runCatching {
                val api = AccountApiClient(applicationContext, accountStore)
                val key = AccountDeviceKey.publicKeyBase64()
                api.lookup(ids, key)
            }.getOrNull()
            if (lookupResult != null) {
                val statusStr = lookupResult.optString("status", "")
                val ztObj = lookupResult.optJSONObject("zerotier")
                if (statusStr == "registered" && ztObj != null) {
                    val cfg = runCatching { AccountZtConfig.fromApi(ztObj) }.getOrNull()
                    if (cfg != null) {
                        accountStore.saveConfig(cfg)
                        val devId = lookupResult.optString("device_id", "")
                        if (devId.isNotBlank()) accountStore.saveDeviceId(devId)
                        ZeroTierSettingsStore(applicationContext).upsertNetwork(
                            cfg.networkId,
                            "账户同步",
                            cfg.allowGlobal,
                        )
                        runCatching { ZeroTierAccountClient(zt).restore(cfg) }
                    }
                }
                return ZeroTierJoinScheduler.OK_DELAY_MS
            }
            return ZeroTierJoinScheduler.RETRY_DELAY_MS
        }

        val active = settings.networks.firstOrNull { it.networkId == settings.activeNetworkId }
            ?: settings.networks.firstOrNull()
        if (active != null) {
            val ok = zt.start(active.networkId, active.allowGlobal).isSuccess
            return if (ok) ZeroTierJoinScheduler.OK_DELAY_MS else ZeroTierJoinScheduler.RETRY_DELAY_MS
        }
        return ZeroTierJoinScheduler.OK_DELAY_MS
    }
}

class ZeroTierBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Log.i("AuroraZeroTier", "Scheduling ZeroTier auto-join on $action")
            ZeroTierJoinScheduler.schedule(context.applicationContext)
        }
    }
}
