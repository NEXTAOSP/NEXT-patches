// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlinx.serialization.Serializable

/**
 * Optional system-level theme declarations compiled from `system/<domain>.json` entries inside
 * a `.prism` archive. Core UI hosts (`:prism-core`) never depend on these; only privileged AOSP
 * bridges (`:prism-system-bridge`) and `:prism-studio` consume them.
 */
data class PrismSystemTheme(
    val icons: SystemIconsSpec? = null,
    val audio: SystemAudioSpec? = null,
    val haptics: SystemHapticsSpec? = null,
    val qsHeader: SystemQsHeaderSpec? = null,
    val udfps: SystemUdfpsSpec? = null,
    val wallpaper: SystemWallpaperSpec? = null,
) {
    val isEmpty: Boolean
        get() = icons == null && audio == null && haptics == null &&
            qsHeader == null && udfps == null && wallpaper == null
}

@Serializable
data class SystemIconsSpec(
    /** Maps `<targetPackage>/<drawableName>` (e.g. `com.android.systemui/ic_qs_wifi`) to `resources/<sha256>.(png|webp)`. */
    val system: Map<String, String> = emptyMap(),
    /** Maps app package names (e.g. `com.android.settings`) to launcher icon `resources/<sha256>.(png|webp)`. */
    val launcher: Map<String, String> = emptyMap(),
)

@Serializable
data class SystemAudioSpec(
    val ringtone: String? = null,
    val notification: String? = null,
    val alarm: String? = null,
    val lock: String? = null,
    val unlock: String? = null,
    val trusted: String? = null,
    val charging: String? = null,
    val wirelessCharging: String? = null,
    /** UI sound effects mapped by AOSP SoundEffectsHelper key (e.g. `click`, `keypress_standard`, `navigation_up`). */
    val effects: Map<String, String> = emptyMap(),
)

@Serializable
enum class HapticPrimitiveKind {
    CLICK, TICK, LOW_TICK, THUD, SPIN, QUICK_RISE, QUICK_FALL, SLOW_RISE,
}

@Serializable
data class HapticPrimitiveStep(
    val primitive: HapticPrimitiveKind,
    val scale: Float = 1f,
    val delayMs: Int = 0,
)

@Serializable
data class HapticWaveformSpec(
    val timingsMs: List<Long>,
    val amplitudes: List<Int> = emptyList(),
    val repeat: Int = -1,
)

@Serializable
data class SystemHapticsSpec(
    /** Interaction event key (e.g. `click`, `toggle`, `qs_tile`, `slider`, `back_gesture`, `udfps_success`, `udfps_error`). */
    val interactions: Map<String, List<HapticPrimitiveStep>> = emptyMap(),
    val ringtoneWaveform: HapticWaveformSpec? = null,
    val notificationWaveform: HapticWaveformSpec? = null,
)

@Serializable
data class SystemQsHeaderSpec(
    val image: String? = null,
    /** Optional time-of-day image map (`morning`, `afternoon`, `evening`, `night`). */
    val daylight: Map<String, String> = emptyMap(),
    val heightDp: Int = 148,
    val scrimAlpha: Float = 0.28f,
    val blurRadiusDp: Float = 0f,
)

@Serializable
data class SystemUdfpsSpec(
    val icon: String? = null,
    val animationFrames: List<String> = emptyList(),
    val frameDurationMs: Int = 33,
    val motionFunction: String? = null,
    val sizeDp: Int = 64,
)

@Serializable
data class SystemWallpaperSpec(
    val home: String? = null,
    val lock: String? = null,
)

internal object SystemCapabilities {
    const val FONT = "system.font.v1"
    const val ICONS = "system.icons.v1"
    const val AUDIO = "system.audio.v1"
    const val HAPTICS = "system.haptics.v1"
    const val QS_HEADER = "system.qs_header.v1"
    const val UDFPS = "system.udfps.v1"
    const val WALLPAPER = "system.wallpaper.v1"

    val ALL = setOf(FONT, ICONS, AUDIO, HAPTICS, QS_HEADER, UDFPS, WALLPAPER)
}

internal val SYSTEM_DOCUMENTS = setOf("icons", "audio", "haptics", "qs_header", "udfps", "wallpaper")

private val IMAGE_RESOURCE_PATH = Regex("resources/[0-9a-f]{64}\\.(png|jpg|webp)")
private val ICON_RESOURCE_PATH = Regex("resources/[0-9a-f]{64}\\.(png|webp)")
private val AUDIO_RESOURCE_PATH = Regex("resources/[0-9a-f]{64}\\.ogg")
private val SYSTEM_ICON_KEY = Regex("[a-zA-Z][a-zA-Z0-9_.]*/[a-zA-Z0-9_]+")
private val AUDIO_EFFECT_KEY = Regex("[a-z][a-z0-9_]{0,47}")
private val DAYLIGHT_SLOTS = setOf("morning", "afternoon", "evening", "night")

internal fun compileSystemTheme(
    systemDocs: Map<String, kotlinx.serialization.json.JsonObject>,
    capabilities: Set<String>,
    resources: Map<String, ByteArray>,
): PrismSystemTheme {
    fun requireRes(path: String, pattern: Regex, kind: String) {
        require(pattern.matches(path)) { "Invalid $kind resource path: $path" }
        require(path in resources) { "Missing referenced $kind resource: $path" }
    }

    val icons = systemDocs["icons"]?.let { obj ->
        require(SystemCapabilities.ICONS in capabilities) { "system/icons.json requires capability ${SystemCapabilities.ICONS}" }
        PackJson.decodeStrict<SystemIconsSpec>(obj).also { spec ->
            require(spec.system.size <= 512 && spec.launcher.size <= 512) { "System icons count limit exceeded" }
            spec.system.forEach { (k, v) ->
                require(SYSTEM_ICON_KEY.matches(k)) { "Invalid system icon key: $k" }
                requireRes(v, ICON_RESOURCE_PATH, "icon")
            }
            spec.launcher.forEach { (k, v) ->
                require(PACKAGE_NAME.matches(k)) { "Invalid launcher package key: $k" }
                requireRes(v, ICON_RESOURCE_PATH, "launcher icon")
            }
        }
    }

    val audio = systemDocs["audio"]?.let { obj ->
        require(SystemCapabilities.AUDIO in capabilities) { "system/audio.json requires capability ${SystemCapabilities.AUDIO}" }
        PackJson.decodeStrict<SystemAudioSpec>(obj).also { spec ->
            listOfNotNull(
                spec.ringtone, spec.notification, spec.alarm,
                spec.lock, spec.unlock, spec.trusted,
                spec.charging, spec.wirelessCharging,
            ).forEach { requireRes(it, AUDIO_RESOURCE_PATH, "audio") }
            require(spec.effects.size <= 32) { "Too many audio effect mappings" }
            spec.effects.forEach { (k, v) ->
                require(AUDIO_EFFECT_KEY.matches(k)) { "Invalid audio effect key: $k" }
                requireRes(v, AUDIO_RESOURCE_PATH, "audio effect")
            }
        }
    }

    val haptics = systemDocs["haptics"]?.let { obj ->
        require(SystemCapabilities.HAPTICS in capabilities) { "system/haptics.json requires capability ${SystemCapabilities.HAPTICS}" }
        PackJson.decodeStrict<SystemHapticsSpec>(obj).also { spec ->
            require(spec.interactions.size <= 32) { "Too many haptic interaction mappings" }
            spec.interactions.forEach { (event, steps) ->
                require(AUDIO_EFFECT_KEY.matches(event)) { "Invalid haptic event key: $event" }
                require(steps.size in 1..16) { "Haptic composition for $event must have 1..16 steps" }
                steps.forEach { step ->
                    require(step.scale.isFinite() && step.scale in 0.05f..1f) { "Haptic scale out of range" }
                    require(step.delayMs in 0..1000) { "Haptic delay out of range" }
                }
            }
            fun validateWaveform(wf: HapticWaveformSpec?, label: String) {
                if (wf == null) return
                require(wf.timingsMs.size in 1..64) { "$label timings must have 1..64 entries" }
                require(wf.timingsMs.all { it in 0L..5000L }) { "$label timing out of range" }
                require(wf.amplitudes.isEmpty() || wf.amplitudes.size == wf.timingsMs.size) { "$label amplitudes length mismatch" }
                require(wf.amplitudes.all { it in 0..255 }) { "$label amplitude out of range" }
                require(wf.repeat in -1 until wf.timingsMs.size) { "$label repeat index out of range" }
            }
            validateWaveform(spec.ringtoneWaveform, "ringtoneWaveform")
            validateWaveform(spec.notificationWaveform, "notificationWaveform")
        }
    }

    val qsHeader = systemDocs["qs_header"]?.let { obj ->
        require(SystemCapabilities.QS_HEADER in capabilities) { "system/qs_header.json requires capability ${SystemCapabilities.QS_HEADER}" }
        PackJson.decodeStrict<SystemQsHeaderSpec>(obj).also { spec ->
            spec.image?.let { requireRes(it, IMAGE_RESOURCE_PATH, "qs_header image") }
            spec.daylight.forEach { (slot, path) ->
                require(slot in DAYLIGHT_SLOTS) { "Invalid daylight slot: $slot" }
                requireRes(path, IMAGE_RESOURCE_PATH, "qs_header daylight image")
            }
            require(spec.heightDp in 64..320) { "qs_header heightDp out of range" }
            require(spec.scrimAlpha.isFinite() && spec.scrimAlpha in 0f..0.9f) { "qs_header scrimAlpha out of range" }
            require(spec.blurRadiusDp.isFinite() && spec.blurRadiusDp in 0f..48f) { "qs_header blurRadiusDp out of range" }
        }
    }

    val udfps = systemDocs["udfps"]?.let { obj ->
        require(SystemCapabilities.UDFPS in capabilities) { "system/udfps.json requires capability ${SystemCapabilities.UDFPS}" }
        PackJson.decodeStrict<SystemUdfpsSpec>(obj).also { spec ->
            spec.icon?.let { requireRes(it, ICON_RESOURCE_PATH, "udfps icon") }
            require(spec.animationFrames.size <= 48) { "udfps animationFrames limit exceeded" }
            spec.animationFrames.forEach { requireRes(it, ICON_RESOURCE_PATH, "udfps frame") }
            require(spec.frameDurationMs in 16..250) { "udfps frameDurationMs out of range" }
            require(spec.sizeDp in 36..128) { "udfps sizeDp out of range" }
        }
    }

    val wallpaper = systemDocs["wallpaper"]?.let { obj ->
        require(SystemCapabilities.WALLPAPER in capabilities) { "system/wallpaper.json requires capability ${SystemCapabilities.WALLPAPER}" }
        PackJson.decodeStrict<SystemWallpaperSpec>(obj).also { spec ->
            spec.home?.let { requireRes(it, IMAGE_RESOURCE_PATH, "home wallpaper") }
            spec.lock?.let { requireRes(it, IMAGE_RESOURCE_PATH, "lock wallpaper") }
        }
    }

    return PrismSystemTheme(icons, audio, haptics, qsHeader, udfps, wallpaper)
}
