// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.nativecomplements

import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.local.sunwindowdemo.core.ui.ComplementsTheme
import dev.local.sunwindowdemo.core.ui.GroupTitle
import dev.local.sunwindowdemo.core.ui.SettingRow
import dev.local.sunwindowdemo.core.ui.SettingsGroup
import dev.local.sunwindowdemo.core.ui.SettingsPage
import dev.local.sunwindowdemo.core.ui.SliderRow
import dev.local.sunwindowdemo.core.ui.ToggleRow

class NativeComplementsActivity : ComponentActivity() {
    private var offset by mutableIntStateOf(0)
    private var notificationScale by mutableIntStateOf(100)
    private var systemScale by mutableIntStateOf(100)
    private var doubleTapSleep by mutableStateOf(false)
    private var sliderRevision by mutableIntStateOf(0)
    private val settingsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = readSettings()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ComplementsTheme {
                SettingsPage(title = stringResource(R.string.app_name)) { bottomInset ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(top = 8.dp, bottom = 24.dp + bottomInset)
                    ) {
                        GroupTitle(stringResource(R.string.home_screen))
                        SettingsGroup {
                            ToggleRow(
                                title = stringResource(R.string.workspace_double_tap),
                                subtitle = stringResource(R.string.workspace_double_tap_summary),
                                value = doubleTapSleep,
                                onChange = { write(DOUBLE_TAP_SLEEP, if (it) 1 else 0, 0) },
                            )
                        }
                        GroupTitle(stringResource(R.string.appearance))
                        key(sliderRevision) {
                            SettingsGroup {
                                SliderRow(
                                    title = stringResource(R.string.status_bar_offset),
                                    subtitle = stringResource(R.string.status_bar_offset_summary),
                                    value = offset,
                                    range = OFFSET_RANGE,
                                    unit = " dp",
                                    steps = 63,
                                    valueLabel = { getString(R.string.status_bar_offset_value, it) },
                                    onCommit = { write(OFFSET, it, 0) },
                                )
                                SliderRow(
                                    title = stringResource(R.string.status_bar_notification_size),
                                    value = notificationScale,
                                    range = SCALE_RANGE,
                                    unit = "%",
                                    steps = 39,
                                    onCommit = { write(NOTIFICATION_SCALE, it, 100) },
                                )
                                SliderRow(
                                    title = stringResource(R.string.status_bar_system_icon_size),
                                    value = systemScale,
                                    range = SCALE_RANGE,
                                    unit = "%",
                                    steps = 39,
                                    onCommit = { write(SYSTEM_SCALE, it, 100) },
                                )
                                if (offset != 0 || notificationScale != 100 || systemScale != 100) {
                                    SettingRow(
                                        title = stringResource(R.string.status_bar_default),
                                        onClick = {
                                            write(OFFSET, 0, 0)
                                            write(NOTIFICATION_SCALE, 100, 100)
                                            write(SYSTEM_SCALE, 100, 100)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        for (setting in listOf(OFFSET, NOTIFICATION_SCALE, SYSTEM_SCALE, DOUBLE_TAP_SLEEP)) {
            contentResolver.registerContentObserver(Settings.Secure.getUriFor(setting), false, settingsObserver)
        }
        readSettings()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(settingsObserver)
        super.onStop()
    }

    private fun readSettings() {
        offset = Settings.Secure.getInt(contentResolver, OFFSET, 0).coerceIn(OFFSET_RANGE)
        notificationScale = Settings.Secure.getInt(contentResolver, NOTIFICATION_SCALE, 100)
            .coerceIn(SCALE_RANGE)
        systemScale = Settings.Secure.getInt(contentResolver, SYSTEM_SCALE, 100).coerceIn(SCALE_RANGE)
        doubleTapSleep = Settings.Secure.getInt(contentResolver, DOUBLE_TAP_SLEEP, 0) == 1
    }

    private fun write(setting: String, value: Int, default: Int) {
        val saved = try {
            Settings.Secure.putString(contentResolver, setting, value.takeIf { it != default }?.toString())
        } catch (_: SecurityException) {
            false
        }
        readSettings()
        if (!saved) {
            sliderRevision++
            Toast.makeText(this, R.string.save_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private companion object {
        const val OFFSET = "aurora_status_bar_offset_dp"
        const val NOTIFICATION_SCALE = "aurora_status_bar_notification_icon_percent"
        const val SYSTEM_SCALE = "aurora_status_bar_system_icon_percent"
        const val DOUBLE_TAP_SLEEP = "aurora_workspace_double_tap_sleep"
        val OFFSET_RANGE = -32..32
        val SCALE_RANGE = 80..120
    }
}
