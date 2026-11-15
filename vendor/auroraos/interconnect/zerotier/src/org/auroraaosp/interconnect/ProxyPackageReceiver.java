// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Re-resolves the persisted package policy when apps or the current user change. */
public final class ProxyPackageReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    if (intent == null || intent.getAction() == null) return;
    final PendingResult result = goAsync();
    new Thread(
            () -> {
              try {
                new ProxyService(context).reresolve();
              } catch (Exception failure) {
                Log.w("AuroraInterconnect", "Proxy policy re-resolution failed");
              } finally {
                result.finish();
              }
            })
        .start();
  }
}
