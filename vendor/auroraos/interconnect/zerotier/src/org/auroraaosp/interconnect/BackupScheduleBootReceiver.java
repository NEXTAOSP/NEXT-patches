// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restores persisted scheduling after unlock or an app update; does not start ZeroTier. */
public final class BackupScheduleBootReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
        && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
    final PendingResult result = goAsync();
    BackupScheduleService.restoreAsync(context, result::finish);
  }
}
