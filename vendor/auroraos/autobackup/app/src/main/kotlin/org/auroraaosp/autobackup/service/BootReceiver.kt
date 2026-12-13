// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                Log.i(TAG, "restoring the backup schedule after ${intent.action}")
                ScheduleManager.ensureScheduled(context)
            }
        }
    }

    companion object {
        private const val TAG = "AuroraBackupBoot"
    }
}
