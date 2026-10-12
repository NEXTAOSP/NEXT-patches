/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.systemui.keyguard.ui.view.layout.blueprints

import android.util.Log
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.keyguard.shared.model.KeyguardBlueprint
import com.android.systemui.keyguard.shared.model.KeyguardSection
import com.android.systemui.keyguard.ui.view.layout.sections.AccessibilityActionsSection
import com.android.systemui.keyguard.ui.view.layout.sections.AodBurnInSection
import com.android.systemui.keyguard.ui.view.layout.sections.AodNotificationIconsSection
import com.android.systemui.keyguard.ui.view.layout.sections.AodPromotedNotificationSection
import com.android.systemui.keyguard.ui.view.layout.sections.AxDynamicBarKeyguardChipSection
import com.android.systemui.keyguard.ui.view.layout.sections.ClockSection
import com.android.systemui.keyguard.ui.view.layout.sections.DefaultDeviceEntrySection
import com.android.systemui.keyguard.ui.view.layout.sections.DefaultIndicationAreaSection
import com.android.systemui.keyguard.ui.view.layout.sections.DefaultIndicationAreaTopSection
import com.android.systemui.keyguard.ui.view.layout.sections.DefaultNotificationStackScrollLayoutSection
import com.android.systemui.keyguard.ui.view.layout.sections.DefaultSettingsPopupMenuSection
import com.android.systemui.keyguard.ui.view.layout.sections.DefaultShortcutsSection
import com.android.systemui.keyguard.ui.view.layout.sections.DefaultStatusBarSection
import com.android.systemui.keyguard.ui.view.layout.sections.DefaultUdfpsAccessibilityOverlaySection
import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardSectionsModule.Companion.KEYGUARD_AMBIENT_INDICATION_AREA_SECTION
import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardSectionsModule.Companion.KEYGUARD_BATTERY_CHARGING_SECTION
import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardSliceViewSection
import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardWeatherViewSection
import com.android.systemui.keyguard.ui.view.layout.sections.SmartspaceSection
import java.util.Optional
import javax.inject.Inject
import javax.inject.Named
import kotlin.jvm.optionals.getOrNull
import org.avium.systemui.lockscreen.CustomLockscreenClockManager
import org.avium.systemui.lockscreen.CustomLockscreenRepository
import org.avium.systemui.lockscreen.sections.CustomClockSection
import org.avium.systemui.lockscreen.sections.NotificationIconsSection

private const val AVIUM_BLUEPRINT_TAG = "AVIUM_BLUEPRINT"
private const val AURORA_AVIUM_MARKER = "AuroraOS: AviumUI"

/**
 * Default lockscreen blueprint with AuroraAOSP Avium 万象时钟 + Alpha Dynamic Bar coexistence.
 */
@SysUISingleton
@JvmSuppressWildcards
class DefaultKeyguardBlueprint
@Inject
constructor(
    private val accessibilityActionsSection: AccessibilityActionsSection,
    private val defaultIndicationAreaSection: DefaultIndicationAreaSection,
    private val defaultIndicationAreaTopSection: DefaultIndicationAreaTopSection,
    private val defaultDeviceEntrySection: DefaultDeviceEntrySection,
    private val defaultShortcutsSection: DefaultShortcutsSection,
    @Named(KEYGUARD_AMBIENT_INDICATION_AREA_SECTION)
    private val defaultAmbientIndicationAreaSection: Optional<KeyguardSection>,
    private val defaultSettingsPopupMenuSection: DefaultSettingsPopupMenuSection,
    @Named(KEYGUARD_BATTERY_CHARGING_SECTION)
    private val batteryChargingPopupMenuSection: Optional<KeyguardSection>,
    private val defaultStatusBarSection: DefaultStatusBarSection,
    private val defaultNotificationStackScrollLayoutSection:
        DefaultNotificationStackScrollLayoutSection,
    private val aodPromotedNotificationSection: AodPromotedNotificationSection,
    private val aodNotificationIconsSection: AodNotificationIconsSection,
    private val aodBurnInSection: AodBurnInSection,
    private val clockSection: ClockSection,
    private val smartspaceSection: SmartspaceSection,
    private val keyguardWeatherViewSection: KeyguardWeatherViewSection,
    private val keyguardSliceViewSection: KeyguardSliceViewSection,
    private val udfpsAccessibilityOverlaySection: DefaultUdfpsAccessibilityOverlaySection,
    private val axDynamicBarKeyguardChipSection: AxDynamicBarKeyguardChipSection,
    private val customLockscreenClockManager: CustomLockscreenClockManager,
    private val customClockSection: CustomClockSection,
    private val notificationIconsSection: NotificationIconsSection,
    private val customLockscreenRepository: CustomLockscreenRepository,
) : KeyguardBlueprint {
    override val id: String = DEFAULT

    override val sections: List<KeyguardSection>
        get() {
            val allSections =
                listOfNotNull(
                    accessibilityActionsSection,
                    defaultIndicationAreaSection,
                    defaultIndicationAreaTopSection,
                    axDynamicBarKeyguardChipSection,
                    defaultShortcutsSection,
                    defaultAmbientIndicationAreaSection.getOrNull(),
                    defaultSettingsPopupMenuSection,
                    batteryChargingPopupMenuSection.getOrNull(),
                    defaultStatusBarSection,
                    defaultNotificationStackScrollLayoutSection,
                    aodNotificationIconsSection,
                    aodPromotedNotificationSection,
                    smartspaceSection,
                    aodBurnInSection,
                    clockSection,
                    keyguardWeatherViewSection,
                    keyguardSliceViewSection,
                    defaultDeviceEntrySection,
                    udfpsAccessibilityOverlaySection,
                )

            return if (customLockscreenRepository.isEnabled.value) {
                Log.d(AVIUM_BLUEPRINT_TAG, "$AURORA_AVIUM_MARKER: custom lockscreen enabled")
                allSections.filterNot { section ->
                    section is ClockSection ||
                        section is SmartspaceSection ||
                        section is KeyguardSliceViewSection ||
                        section is KeyguardWeatherViewSection ||
                        section is DefaultNotificationStackScrollLayoutSection ||
                        section is AodNotificationIconsSection ||
                        section is AodPromotedNotificationSection ||
                        section is AxDynamicBarKeyguardChipSection
                } + customClockSection + notificationIconsSection
            } else {
                allSections
            }
        }

    companion object {
        const val DEFAULT = "default"
    }
}
