// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.Application;

/** Discards interrupted identity restores before the new process starts handling requests. */
public final class InterconnectApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        final var preferences = getSharedPreferences(NetworkService.PREFERENCES, MODE_PRIVATE);
        ZeroTierIdentityFiles.discardInterruptedRestores(this,
                preferences.getString(NetworkService.ACTIVE_IDENTITY, null));
    }
}
