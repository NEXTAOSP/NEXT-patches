/*
 * PlasmaAOSP: PC Mode settings (full AxionParts PcModeScreen port).
 */
package com.android.axion.axpcmode.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.axion.axpcmode.R
import com.android.axion.axpcmode.services.PcModeBootstrapService
import com.android.axion.axpcmode.ui.theme.AxPcModeTheme
import com.android.axion.axpcmode.utils.PcModeController
import com.android.axion.compose.preferences.ClickablePreference
import com.android.axion.compose.preferences.PreferenceGroup
import com.android.axion.compose.preferences.SecureSettingSlider
import com.android.axion.compose.preferences.SecureSettingSwitch
import com.android.axion.compose.preferences.SettingsType
import com.android.axion.compose.preferences.SwitchPreference
import com.android.axion.compose.preferences.rememberSettingBoolean
import com.android.axion.compose.preferences.rememberSettingString
import com.android.axion.compose.preferences.rememberSettingsFlow
import com.android.axion.compose.scaffold.AxionScaffold

class PcModeSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PcModeBootstrapService.ensureStarted(this)
        enableEdgeToEdge()
        setContent {
            AxPcModeTheme {
                PcModeSettingsScreen(onBackClick = { finish() })
            }
        }
    }
}

@Composable
private fun PcModeSettingsScreen(onBackClick: () -> Unit) {
    AxionScaffold(title = stringResource(R.string.pc_mode_title), onBackClick = onBackClick) {
        paddingValues ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PreferenceGroup(title = stringResource(R.string.pref_category_general)) {
                item {
                    val context = LocalContext.current
                    val enabled by rememberSettingBoolean("ax_pc_mode", SettingsType.SECURE, false)
                    SwitchPreference(
                        title = stringResource(R.string.pref_enable_pc_mode_title),
                        summary = stringResource(R.string.pref_enable_pc_mode_summary),
                        checked = enabled,
                        onCheckedChange = { PcModeController.setEnabled(context, it) },
                    )
                }
            }

            PreferenceGroup(title = stringResource(R.string.pref_category_display)) {
                item {
                    SecureSettingSwitch(
                        settingKey = "ax_pc_mode_display_off",
                        title = stringResource(R.string.pref_pc_mode_screen_off_title),
                        summary = stringResource(R.string.pref_pc_mode_screen_off_summary),
                    )
                }
                item {
                    SecureSettingSwitch(
                        settingKey = "ax_pc_mode_secondary_only",
                        title = stringResource(R.string.pref_pc_mode_secondary_only_title),
                        summary = stringResource(R.string.pref_pc_mode_secondary_only_summary),
                    )
                }
                item { ResolutionPreference() }
                item {
                    SecureSettingSlider(
                        settingKey = "ax_pc_mode_density",
                        title = stringResource(R.string.pref_pc_mode_density_title),
                        summary = stringResource(R.string.pref_pc_mode_density_summary),
                        min = 120,
                        max = 420,
                        interval = 10,
                        defaultValue = 284,
                        unit = " dpi",
                    )
                }
                item {
                    SecureSettingSlider(
                        settingKey = "ax_pc_mode_secondary_density",
                        title = stringResource(R.string.pref_pc_mode_secondary_density_title),
                        summary = stringResource(R.string.pref_pc_mode_secondary_density_summary),
                        min = 100,
                        max = 320,
                        interval = 10,
                        defaultValue = 160,
                        unit = " dpi",
                    )
                }
            }

            PreferenceGroup(title = stringResource(R.string.pref_category_taskbar)) {
                item {
                    SecureSettingSlider(
                        settingKey = "ax_pc_mode_taskbar_timeout",
                        title = stringResource(R.string.pref_taskbar_timeout_title),
                        summary = stringResource(R.string.pref_taskbar_timeout_summary),
                        min = 1000,
                        max = 10000,
                        interval = 500,
                        defaultValue = 3000,
                        formatValue = { value: Int ->
                            if (value >= 1000) {
                                val seconds = value / 1000f
                                if (seconds == seconds.toInt().toFloat()) {
                                    "${seconds.toInt()}s"
                                } else {
                                    String.format("%.1fs", seconds)
                                }
                            } else {
                                "${value}ms"
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ResolutionPreference() {
    val flow = rememberSettingsFlow(SettingsType.SECURE)
    var showDialog by remember { mutableStateOf(false) }
    val currentResolution by
        rememberSettingString("ax_pc_mode_resolution_override", SettingsType.SECURE)

    ClickablePreference(
        title = stringResource(R.string.resolution_override_title),
        summary =
            if (currentResolution.isNotEmpty()) currentResolution
            else stringResource(R.string.resolution_default),
        onClick = { showDialog = true },
    )

    if (showDialog) {
        ResolutionDialog(
            currentValue = currentResolution,
            onDismiss = { showDialog = false },
            onConfirm = { newValue ->
                flow.putString("ax_pc_mode_resolution_override", newValue)
                showDialog = false
            },
        )
    }
}

private const val MIN_RESOLUTION_WIDTH = 640
private const val MIN_RESOLUTION_HEIGHT = 480
private const val MAX_RESOLUTION_DIMENSION = 4096
private const val MIN_ASPECT_RATIO = 0.5f
private const val MAX_ASPECT_RATIO = 3.0f

@Composable
private fun ResolutionDialog(
    currentValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(currentValue) }
    var error by remember { mutableStateOf<String?>(null) }
    val invalidFormatError = stringResource(R.string.resolution_invalid_format)
    val maxLimitError = stringResource(R.string.resolution_max_limit_error)
    val minLimitError = stringResource(R.string.resolution_min_limit_error)
    val oddDimensionError = stringResource(R.string.resolution_odd_dimension_error)
    val aspectRatioError = stringResource(R.string.resolution_aspect_error)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.resolution_dialog_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = null
                    },
                    label = { Text(stringResource(R.string.resolution_input_label)) },
                    isError = error != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (text.isEmpty()) {
                        onConfirm("")
                        return@TextButton
                    }
                    val parts = text.split("x", "X")
                    val width = parts.getOrNull(0)?.trim()?.toIntOrNull()
                    val height = parts.getOrNull(1)?.trim()?.toIntOrNull()
                    if (parts.size != 2 || width == null || height == null) {
                        error = invalidFormatError
                        return@TextButton
                    }
                    val aspect = width.toFloat() / height.toFloat()
                    error =
                        when {
                            width > MAX_RESOLUTION_DIMENSION ||
                                height > MAX_RESOLUTION_DIMENSION -> maxLimitError
                            width < MIN_RESOLUTION_WIDTH || height < MIN_RESOLUTION_HEIGHT ->
                                minLimitError
                            width % 2 != 0 || height % 2 != 0 -> oddDimensionError
                            aspect < MIN_ASPECT_RATIO || aspect > MAX_ASPECT_RATIO ->
                                aspectRatioError
                            else -> {
                                onConfirm("${width}x${height}")
                                null
                            }
                        }
                }
            ) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss() }) {
                Text(stringResource(R.string.action_cancel))
            }
            TextButton(onClick = { onConfirm("") }) {
                Text(stringResource(R.string.action_reset_default))
            }
        },
    )
}
