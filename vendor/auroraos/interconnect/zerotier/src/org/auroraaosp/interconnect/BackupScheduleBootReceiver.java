// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restores opted-in ZeroTier and persisted backup scheduling after unlock or update. */
public final class BackupScheduleBootReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
        && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
    final long network = NetworkService.savedAutoConnectNetwork(context);
    if (network != 0) {
      try {
        context.startForegroundService(new Intent(context, NetworkService.class)
            .putExtra(NetworkService.EXTRA_NETWORK, network));
      } catch (IllegalStateException | SecurityException failure) {
        android.util.Log.w("AuroraInterconnect", "Could not start ZeroTier automatically", failure);
      }
    }
    final PendingResult result = goAsync();
    BackupScheduleService.restoreAsync(context, result::finish);
  }
}
