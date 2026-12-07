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

package org.uwuaosp.settingsext

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.uwuaosp.compose.widget.preference.PreferenceRow
import org.uwuaosp.compose.widget.preference.SettingsSection
import org.uwuaosp.compose.widget.scaffold.SettingsScaffold
import org.uwuaosp.settingsext.aod.AodWallpaperSettingsActivity
import org.uwuaosp.settingsext.depthwallpaper.DepthWallpaperActivity
import org.uwuaosp.settingsext.lockscreen.LockscreenEditorActivity
import org.uwuaosp.settingsext.powermenu.PowerMenuSettingsActivity
import org.uwuaosp.settingsext.util.SettingsHomepageIcon
import org.uwuaosp.settingsext.volumepanel.VolumePanelSettingsActivity
import org.uwuaosp.settingsext.weather.LockscreenWeatherSettingsActivity

class AuroraSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SettingsExtTheme {
                AuroraSettingsHomeScreen(onNavigateUp = ::finish)
            }
        }
    }
}

private const val PRISM_STUDIO_PACKAGE = "org.prismengine.studio"
private const val PRISM_STUDIO_ACTIVITY = "org.prismengine.studio.StudioActivity"
private const val SYSTEMUI_PACKAGE = "com.android.systemui"
private const val KEYGUARD_WIDGETS_CONFIG = "lockscreen_widgets_config"
private const val KEYGUARD_WIDGET_CONFIG_ACTIVITY =
    "com.android.systemui.lockscreen.KeyguardWidgetConfigActivity"
private const val LOCK_CLOCK_PICKER_ACTIVITY =
    "com.android.systemui.clocks.PrismClockPickerActivity"

@Composable
private fun AuroraSettingsHomeScreen(onNavigateUp: () -> Unit) {
    val context = LocalContext.current
    var keyguardWidgetCount by remember { mutableStateOf(readKeyguardWidgetCount(context)) }
    val keyguardWidgetConfig = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            keyguardWidgetCount = readKeyguardWidgetCount(context)
        }
    }

    SettingsScaffold(
        title = stringResource(R.string.aurora_settings_title),
        showBackButton = true,
        onNavigateUp = onNavigateUp,
    ) {
        SettingsSection(title = stringResource(R.string.aurora_settings_category_prism)) {
            item {
                PreferenceRow(
                    title = stringResource(R.string.settings_ext_prism_studio_title),
                    summary = stringResource(R.string.settings_ext_prism_studio_summary),
                    iconContent = {
                        SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)
                    },
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent().setComponent(
                                    ComponentName(PRISM_STUDIO_PACKAGE, PRISM_STUDIO_ACTIVITY),
                                ),
                            )
                        }
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        SettingsSection(title = stringResource(R.string.aurora_settings_category_lockscreen)) {
            item {
                PreferenceRow(
                    title = stringResource(R.string.aurora_lockscreen_editor_title),
                    summary = stringResource(R.string.aurora_lockscreen_editor_summary),
                    iconContent = {
                        SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)
                    },
                    onClick = {
                        context.startActivity(
                            Intent(context, LockscreenEditorActivity::class.java),
                        )
                    },
                )
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.settings_ext_lock_clock_style_title),
                    summary = stringResource(R.string.settings_ext_lock_clock_style_summary),
                    iconContent = {
                        SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)
                    },
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent().setComponent(
                                    ComponentName(SYSTEMUI_PACKAGE, LOCK_CLOCK_PICKER_ACTIVITY),
                                ),
                            )
                        }
                    },
                )
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.settings_ext_keyguard_widgets_title),
                    summary = if (keyguardWidgetCount == 0) {
                        stringResource(R.string.settings_ext_keyguard_widgets_summary)
                    } else {
                        stringResource(R.string.settings_ext_keyguard_widgets_count, keyguardWidgetCount)
                    },
                    iconContent = {
                        SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)
                    },
                    onClick = {
                        keyguardWidgetConfig.launch(
                            Intent().setComponent(
                                ComponentName(SYSTEMUI_PACKAGE, KEYGUARD_WIDGET_CONFIG_ACTIVITY),
                            ),
                        )
                    },
                )
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.settings_ext_weather_entry_title),
                    summary = stringResource(R.string.settings_ext_weather_entry_summary),
                    iconContent = {
                        SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)
                    },
                    onClick = {
                        context.startActivity(
                            Intent(context, LockscreenWeatherSettingsActivity::class.java),
                        )
                    },
                )
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.depth_wallpaper_entry_title),
                    summary = stringResource(R.string.depth_wallpaper_entry_summary),
                    iconContent = {
                        SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)
                    },
                    onClick = {
                        context.startActivity(
                            Intent(context, DepthWallpaperActivity::class.java),
                        )
                    },
                )
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.aod_wallpaper_entry_title),
                    summary = stringResource(R.string.aod_wallpaper_entry_summary),
                    iconContent = {
                        SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)
                    },
                    onClick = {
                        context.startActivity(
                            Intent(context, AodWallpaperSettingsActivity::class.java),
                        )
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        SettingsSection(title = stringResource(R.string.aurora_settings_category_controls)) {
            item {
                PreferenceRow(
                    title = stringResource(R.string.aurora_volume_panel_title),
                    summary = stringResource(R.string.aurora_volume_panel_summary),
                    iconContent = {
                        SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)
                    },
                    onClick = {
                        context.startActivity(
                            Intent(context, VolumePanelSettingsActivity::class.java),
                        )
                    },
                )
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.aurora_power_menu_title),
                    summary = stringResource(R.string.aurora_power_menu_summary),
                    iconContent = {
                        SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)
                    },
                    onClick = {
                        context.startActivity(
                            Intent(context, PowerMenuSettingsActivity::class.java),
                        )
                    },
                )
            }
        }
    }
}

private fun readKeyguardWidgetCount(context: Context): Int {
    val raw = runCatching {
        Settings.System.getStringForUser(
            context.contentResolver,
            KEYGUARD_WIDGETS_CONFIG,
            UserHandle.myUserId(),
        )
    }.getOrNull().orEmpty()
    return runCatching { JSONArray(raw.ifBlank { "[]" }).length() }.getOrDefault(0)
}
