package org.auroraos.ksuloading;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        // Heal sticky suspend left across soft-reboot before UI sync.
        if (!LoadingProps.isLockdown()) {
            AppSuspendHelper.clearLockdown(context);
        }
        LoadingController.get(context).start();
        LoadingController.get(context).sync();
    }
}
