package org.aliveclean;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;

/**
 * Bound by isolated :xiaomi_* wallpaper processes so AMS propagates their
 * perceptible OOM adjustment to the main org.aliveclean process, preventing
 * Cached Apps Freezer / LMK from stalling or dropping XiaomiState scene relays.
 */
public final class SceneKeepAliveService extends Service {
    private final IBinder binder = new Binder();

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }
}
