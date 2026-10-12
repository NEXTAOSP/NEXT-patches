/*
 * Copyright (C) 2026 AuroraAOSP
 */
package com.custom.settings;

import android.content.Context;

import com.android.settings.core.BasePreferenceController;

public class TopLevelAuroraOsPlusPreferenceController extends BasePreferenceController {

    public TopLevelAuroraOsPlusPreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }
}
