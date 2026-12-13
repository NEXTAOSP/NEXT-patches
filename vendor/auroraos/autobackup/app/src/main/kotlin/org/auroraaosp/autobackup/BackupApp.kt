// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup

import android.app.Application
import org.auroraaosp.autobackup.service.Notifications

class BackupApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}
