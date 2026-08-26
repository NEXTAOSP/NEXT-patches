/*
 * Copyright (C) 2026 PlasmaAOSP
 */
package com.custom.settings;

import android.content.Context;

import com.android.settings.core.BasePreferenceController;

public class TopLevelPlasmaOsPlusPreferenceController extends BasePreferenceController {

    public TopLevelPlasmaOsPlusPreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }
}
