/*
 * Copyright (C) 2025 The InfinityX Project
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

package com.android.internal.util.infinity;

import android.app.ActivityThread;

/**
 * Workarounds for third-party apps that misbehave on AOSP / Lineage-like builds.
 */
public final class AppCompatUtils {

    /**
     * Apps that crash when Android 15+ predictive-back system animations run on
     * legacy activity stacks (common QQ/TIM symptom: back from WebView / QR scan).
     */
    private static final String[] PREDICTIVE_BACK_LEGACY_PACKAGES = {
            "com.tencent.mobileqq",
            "com.tencent.tim",
            "com.tencent.qqlite",
    };

    private AppCompatUtils() {
    }

    /** Force {@link android.view.KeyEvent#KEYCODE_BACK} instead of predictive back. */
    public static boolean forceLegacyBackForPackage(String packageName) {
        if (packageName == null) {
            return false;
        }
        for (String pkg : PREDICTIVE_BACK_LEGACY_PACKAGES) {
            if (pkg.equals(packageName)) {
                return true;
            }
        }
        return false;
    }

    /** True when {@code callingUid} owns the task (reorder, not a background launch). */
    public static boolean isSameAppTask(int taskEffectiveUid, int callingUid) {
        return taskEffectiveUid != 0 && taskEffectiveUid == callingUid;
    }

    /**
     * QQ/TIM enable StrictMode PENALTY_DEATH but leak receivers across Activity transitions
     * on AOSP; platform also force-kills on IntentReceiverLeakedViolation — downgrade to log.
     */
    public static boolean shouldRelaxStrictModeLeaks() {
        return forceLegacyBackForPackage(ActivityThread.currentPackageName());
    }
}
