/*
 * Copyright (C) 2026 AuroraAOSP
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

package com.android.systemui.qs.flags

/**
 * VoltageOS 17 always uses Compose QS (the aconfig flag was removed upstream). Keep Alpha's
 * [QSComposeFragment] symbol so Ax media-host gating and apply scripts stay stable.
 */
@Suppress("NOTHING_TO_INLINE")
object QSComposeFragment {
    const val FLAG_NAME = "com.android.systemui.qs_ui_refactor_compose_fragment"

    @JvmStatic
    inline val isEnabled: Boolean
        get() = true
}
