/*
 * Copyright (C) 2026 The AuroraAOSP Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.uwuaosp.settingsext.attestation;

import android.content.Context;
import android.provider.Settings;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** Secure settings helpers for Neoteric/AOSPA-style HideAppList. */
public final class HideAppListSecureSettings {
    private HideAppListSecureSettings() {
    }

    public static List<String> getPackages(Context context) {
        String value = Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.HIDE_APPLIST);
        if (value == null || value.isBlank() || value.equals(",")) {
            return Collections.emptyList();
        }
        return Arrays.stream(value.split(","))
                .filter(packageName -> !packageName.isBlank())
                .distinct()
                .collect(Collectors.toList());
    }

    public static void setPackages(Context context, List<String> packages) {
        String value = packages.stream()
                .filter(packageName -> packageName != null && !packageName.isBlank())
                .distinct()
                .sorted()
                .collect(Collectors.joining(","));
        Settings.Secure.putString(
                context.getContentResolver(),
                Settings.Secure.HIDE_APPLIST,
                value.isEmpty() ? null : value);
    }
}
