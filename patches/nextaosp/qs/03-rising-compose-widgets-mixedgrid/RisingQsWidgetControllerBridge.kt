// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.qs.panels.ui.compose

import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.prismengine.qs.AuroraQsContract

private val OMNIJAWS_WEATHER_URI: Uri =
    Uri.parse("content://org.omnirom.omnijaws.provider/weather")

/**
 * Drop-in Compose section embedded directly inside MistOS 17 `AxQsMixedGrid`.
 *
 * Automatically wires:
 * - Live Prism QS style (`rememberPrismQsStyle`)
 * - MistOS active image fill (`LocalAxQsImageFill.current` + `rememberAxQsImageBrush`)
 * - Live Android/SystemUI controllers (Media, Wi-Fi, Cellular, Bluetooth, Torch, OmniJaws Weather, RAM, Brightness, Volume)
 */
@Composable
fun RisingQsMixedGridSection(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prismStyle = rememberPrismQsStyle(context)
    val config = prismStyle.config
    if (!config.widgetsEnabled || config.widgetSpecs.isEmpty()) return

    val activeImageBrush = rememberAxQsImageBrush(LocalAxQsImageFill.current)
    val (state, actions) = rememberRisingQsWidgetBridge(context)

    if (config.widgetsPagerEnabled && config.widgetSpecs.size > 1) {
        RisingQsMixedGridWidgetHost(
            spec = config.widgetSpecs.first(),
            pagedSpecs = config.widgetSpecs,
            state = state,
            prismStyle = prismStyle,
            actions = actions,
            activeImageBrush = activeImageBrush,
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        )
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            var idx = 0
            while (idx < config.widgetSpecs.size) {
                val first = config.widgetSpecs[idx]
                val second = config.widgetSpecs.getOrNull(idx + 1)
                if (first.colSpan <= 2 && second != null && second.colSpan <= 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RisingQsWidgetCard(
                            spec = first,
                            state = state,
                            prismStyle = prismStyle,
                            actions = actions,
                            activeImageBrush = if (config.widgetsShareImageFill) activeImageBrush else null,
                            modifier = Modifier.weight(1f),
                        )
                        RisingQsWidgetCard(
                            spec = second,
                            state = state,
                            prismStyle = prismStyle,
                            actions = actions,
                            activeImageBrush = if (config.widgetsShareImageFill) activeImageBrush else null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    idx += 2
                } else {
                    RisingQsWidgetCard(
                        spec = first,
                        state = state,
                        prismStyle = prismStyle,
                        actions = actions,
                        activeImageBrush = if (config.widgetsShareImageFill) activeImageBrush else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    idx += 1
                }
            }
        }
    }
}

@Composable
fun rememberRisingQsWidgetBridge(
    context: Context,
): Pair<RisingQsWidgetState, RisingQsWidgetActions> {
    val appContext = context.applicationContext
    var state by remember { mutableStateOf(RisingQsWidgetState()) }
    var torchCameraId by remember { mutableStateOf<String?>(null) }
    val latestTorch by rememberUpdatedState(state.torchActive)

    // Observe camera torch state
    DisposableEffect(appContext) {
        val cm = appContext.getSystemService(CameraManager::class.java)
        val backFlashId = runCatching {
            cm?.cameraIdList?.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull()
        torchCameraId = backFlashId

        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == backFlashId) {
                    state = state.copy(torchActive = enabled)
                }
            }
        }
        runCatching { cm?.registerTorchCallback(callback, Handler(Looper.getMainLooper())) }
        onDispose {
            runCatching { cm?.unregisterTorchCallback(callback) }
        }
    }

    // Observe OmniJaws weather updates
    DisposableEffect(appContext) {
        val cr = appContext.contentResolver
        val weatherObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                val (temp, cond, city) = queryOmniJawsWeather(appContext)
                state = state.copy(
                    weatherTemp = temp,
                    weatherCondition = cond,
                    weatherCity = city,
                )
            }
        }
        runCatching {
            cr.registerContentObserver(OMNIJAWS_WEATHER_URI, true, weatherObserver)
        }
        onDispose {
            runCatching { cr.unregisterContentObserver(weatherObserver) }
        }
    }

    // Periodic lightweight snapshot refresh while QS is composed
    LaunchedEffect(appContext) {
        while (true) {
            val snapshot = withContext(Dispatchers.IO) {
                collectSystemSnapshot(appContext, latestTorch)
            }
            state = snapshot
            delay(2_500L)
        }
    }

    val actions = remember(appContext, torchCameraId) {
        object : RisingQsWidgetActions {
            override fun onMediaPrev() {
                activeMediaController(appContext)?.transportControls?.skipToPrevious()
            }

            override fun onMediaPlayPause() {
                val ctrl = activeMediaController(appContext) ?: return
                val playing = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
                if (playing) ctrl.transportControls.pause() else ctrl.transportControls.play()
            }

            override fun onMediaNext() {
                activeMediaController(appContext)?.transportControls?.skipToNext()
            }

            override fun onMediaOpen() {
                val pkg = activeMediaController(appContext)?.packageName
                val intent = if (!pkg.isNullOrBlank()) {
                    appContext.packageManager.getLaunchIntentForPackage(pkg)
                } else {
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
                }
                launchSafe(appContext, intent)
            }

            override fun onToggleWifi() {
                val wm = appContext.getSystemService(WifiManager::class.java)
                val toggled = runCatching {
                    @Suppress("DEPRECATION")
                    if (wm != null) wm.setWifiEnabled(!wm.isWifiEnabled) else false
                }.getOrDefault(false)
                if (!toggled) {
                    launchSafe(appContext, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                }
            }

            override fun onToggleCellular() {
                launchSafe(appContext, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            }

            override fun onToggleBluetooth() {
                val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter
                val toggled = runCatching {
                    @Suppress("DEPRECATION")
                    if (adapter != null) {
                        if (adapter.isEnabled) adapter.disable() else adapter.enable()
                    } else {
                        false
                    }
                }.getOrDefault(false)
                if (!toggled) {
                    launchSafe(appContext, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            }

            override fun onToggleTorch() {
                val id = torchCameraId ?: return
                val cm = appContext.getSystemService(CameraManager::class.java) ?: return
                runCatching { cm.setTorchMode(id, !latestTorch) }
            }

            override fun onOpenWeather() {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    setClassName("org.omnirom.omnijaws", "org.omnirom.omnijaws.SettingsActivity")
                }
                if (!launchSafe(appContext, intent)) {
                    launchSafe(appContext, Intent(Settings.ACTION_SETTINGS))
                }
            }

            override fun onTrimMemory() {
                val am = appContext.getSystemService(ActivityManager::class.java) ?: return
                runCatching {
                    am.runningAppProcesses?.forEach { proc ->
                        if (proc.importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED) {
                            proc.pkgList?.forEach { pkg ->
                                am.killBackgroundProcesses(pkg)
                            }
                        }
                    }
                }
            }

            override fun onBrightnessChange(fraction: Float) {
                val clamped = fraction.coerceIn(0f, 1f)
                state = state.copy(brightnessFraction = clamped)
                runCatching {
                    Settings.System.putInt(
                        appContext.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        (clamped * 255f).roundToInt().coerceIn(1, 255),
                    )
                }
            }

            override fun onVolumeChange(fraction: Float) {
                val clamped = fraction.coerceIn(0f, 1f)
                state = state.copy(volumeFraction = clamped)
                val am = appContext.getSystemService(AudioManager::class.java) ?: return
                runCatching {
                    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val target = (clamped * maxVol).roundToInt().coerceIn(0, maxVol)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                }
            }

            override fun onOpenSettings() {
                launchSafe(appContext, Intent(Settings.ACTION_SETTINGS))
            }

            override fun onOpenQsStudio() {
                if (!launchSafe(appContext, AuroraQsContract.createStudioIntent())) {
                    launchSafe(appContext, Intent(Settings.ACTION_SETTINGS))
                }
            }
        }
    }

    return state to actions
}

private fun activeMediaController(context: Context): MediaController? = runCatching {
    val msm = context.getSystemService(MediaSessionManager::class.java) ?: return null
    val sessions = msm.getActiveSessions(null)
    sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        ?: sessions.firstOrNull()
}.getOrNull()

private fun collectSystemSnapshot(
    context: Context,
    torchActive: Boolean,
): RisingQsWidgetState {
    val mediaCtrl = activeMediaController(context)
    val meta = mediaCtrl?.metadata
    val mediaTitle = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: "未在播放"
    val mediaArtist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() } ?: "点击打开播放器"
    val mediaPlaying = mediaCtrl?.playbackState?.state == PlaybackState.STATE_PLAYING

    val wm = context.getSystemService(WifiManager::class.java)
    val wifiActive = runCatching { wm?.isWifiEnabled == true }.getOrDefault(false)

    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = runCatching { cm?.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
    val cellularActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true

    val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    val btActive = runCatching { btAdapter?.isEnabled == true }.getOrDefault(false)

    val (temp, cond, city) = queryOmniJawsWeather(context)

    val am = context.getSystemService(ActivityManager::class.java)
    val memInfo = ActivityManager.MemoryInfo()
    val (ramLabel, ramFrac) = if (am != null) {
        am.getMemoryInfo(memInfo)
        val totalGb = memInfo.totalMem / (1024f * 1024f * 1024f)
        val usedGb = (memInfo.totalMem - memInfo.availMem).coerceAtLeast(0L) / (1024f * 1024f * 1024f)
        val label = String.format(Locale.US, "%.1f / %.1f GB", usedGb, totalGb)
        val frac = if (totalGb > 0f) (usedGb / totalGb).coerceIn(0f, 1f) else 0f
        label to frac
    } else {
        "-- / -- GB" to 0f
    }

    val brightnessFrac = runCatching {
        val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        (raw / 255f).coerceIn(0f, 1f)
    }.getOrDefault(0.5f)

    val audio = context.getSystemService(AudioManager::class.java)
    val volumeFrac = runCatching {
        if (audio != null) {
            val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            (audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol).coerceIn(0f, 1f)
        } else {
            0.5f
        }
    }.getOrDefault(0.5f)

    return RisingQsWidgetState(
        mediaTitle = mediaTitle,
        mediaArtist = mediaArtist,
        mediaPlaying = mediaPlaying,
        wifiLabel = "Wi-Fi",
        wifiActive = wifiActive,
        cellularLabel = "移动数据",
        cellularActive = cellularActive,
        bluetoothLabel = "蓝牙",
        bluetoothActive = btActive,
        torchActive = torchActive,
        weatherTemp = temp,
        weatherCondition = cond,
        weatherCity = city,
        ramUsedLabel = ramLabel,
        ramUsageFraction = ramFrac,
        brightnessFraction = brightnessFrac,
        volumeFraction = volumeFrac,
    )
}

private fun queryOmniJawsWeather(context: Context): Triple<String, String, String> = runCatching {
    context.contentResolver.query(OMNIJAWS_WEATHER_URI, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val city = c.getString(0).orEmpty()
            val cond = c.getString(1).orEmpty().ifBlank { "天气" }
            val temp = c.getString(3).orEmpty().ifBlank { "--" }
            val unit = c.getString(5).orEmpty().ifBlank { "°C" }
            return Triple("$temp$unit", cond, city)
        }
    }
    Triple("--°", "天气未更新", "")
}.getOrDefault(Triple("--°", "天气未更新", ""))

private fun launchSafe(context: Context, intent: Intent?): Boolean {
    if (intent == null) return false
    return runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
