// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.ztaccount

import android.app.job.JobParameters
import android.app.job.JobService
import java.util.concurrent.Executors

class AutoJoinJobService : JobService() {
    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters): Boolean {
        executor.execute {
            val result = runCatching { AutoJoin.run(applicationContext) }
                .getOrDefault(AutoJoin.Result.RETRY)
            when (result) {
                AutoJoin.Result.RETRY -> JoinScheduler.scheduleNext(
                    applicationContext, JoinScheduler.RETRY_DELAY_MS)
                AutoJoin.Result.ONLINE, AutoJoin.Result.UNREGISTERED -> JoinScheduler.scheduleNext(
                    applicationContext, JoinScheduler.OK_DELAY_MS)
                AutoJoin.Result.DISABLED, AutoJoin.Result.NO_PAIRING -> JoinScheduler.cancel(
                    applicationContext)
            }
            jobFinished(params, false)
            executor.shutdown()
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        executor.shutdownNow()
        // If the system stopped us mid-attempt, try again soon.
        JoinScheduler.scheduleNext(applicationContext, JoinScheduler.RETRY_DELAY_MS)
        return false
    }
}
