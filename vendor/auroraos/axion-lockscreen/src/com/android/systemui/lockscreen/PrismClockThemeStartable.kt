// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.lockscreen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import com.android.systemui.CoreStartable
import com.android.systemui.broadcast.BroadcastDispatcher
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.plugins.keyguard.ui.clocks.ClockSettings
import javax.inject.Inject
import org.json.JSONObject

/**
 * Applies the optional `clock` section of the active Prism `.prism` pack to AOSP's
 * `LOCK_SCREEN_CUSTOM_CLOCK_FACE` setting. The pack can select an installed clock provider and
 * seed color without baking a clock implementation into SystemUI. The user's previous settings
 * are restored when the active pack no longer declares a clock.
 */
@SysUISingleton
class PrismClockThemeStartable @Inject constructor(
    private val context: Context,
    private val broadcastDispatcher: BroadcastDispatcher,
) : CoreStartable {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            applyActivePack()
        }
    }

    override fun start() {
        broadcastDispatcher.registerReceiver(
            receiver,
            IntentFilter("org.prismengine.action.THEME_CHANGED"),
        )
        applyActivePack()
    }

    private fun applyActivePack() {
        val clock = PrismLockScreenConfig.load().clock
        if (clock == null) {
            restore()
            return
        }
        val current = readCurrent()
        if (!prefs.contains(KEY_ORIGINAL)) {
            prefs.edit().putString(KEY_ORIGINAL, current.orEmpty()).apply()
        }
        if (!prefs.contains(KEY_ORIGINAL_STYLE)) {
            prefs.edit().putInt(KEY_ORIGINAL_STYLE, readStyle()).apply()
        }
        clock.style?.let { writeStyle(it) }
        val base = current?.let {
            runCatching { ClockSettings.fromJson(JSONObject(it)) }.getOrNull()
        } ?: ClockSettings()
        val updated = base.copy(
            clockId = clock.clockId ?: base.clockId,
            seedColor = clock.seedColor ?: base.seedColor,
        ).also { it.metadata = base.metadata }
        write(ClockSettings.toJson(updated).toString())
    }

    private fun restore() {
        if (prefs.contains(KEY_ORIGINAL)) {
            val original = prefs.getString(KEY_ORIGINAL, null).orEmpty()
            write(original.ifBlank { null })
        }
        if (prefs.contains(KEY_ORIGINAL_STYLE)) {
            writeStyle(prefs.getInt(KEY_ORIGINAL_STYLE, 0))
        }
        prefs.edit().remove(KEY_ORIGINAL).remove(KEY_ORIGINAL_STYLE).apply()
    }

    private fun readStyle(): Int = runCatching {
        Settings.Secure.getIntForUser(
            context.contentResolver,
            PENGUIN_CLOCK_STYLE,
            UserHandle.USER_CURRENT,
        )
    }.getOrDefault(0)

    private fun writeStyle(value: Int) {
        runCatching {
            Settings.Secure.putIntForUser(
                context.contentResolver,
                PENGUIN_CLOCK_STYLE,
                value,
                UserHandle.USER_CURRENT,
            )
        }.onFailure {
            Log.w(TAG, "Unable to apply Prism clock style", it)
        }
    }

    private fun readCurrent(): String? = runCatching {
        Settings.Secure.getStringForUser(
            context.contentResolver,
            Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_FACE,
            UserHandle.USER_CURRENT,
        )
    }.getOrNull()

    private fun write(value: String?) {
        runCatching {
            Settings.Secure.putStringForUser(
                context.contentResolver,
                Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_FACE,
                value,
                UserHandle.USER_CURRENT,
            )
        }.onFailure {
            Log.w(TAG, "Unable to apply Prism clock theme", it)
        }
    }

    companion object {
        private const val TAG = "PrismClockTheme"
        private const val PREFS = "prism_clock_theme"
        private const val KEY_ORIGINAL = "original_clock_settings"
        private const val KEY_ORIGINAL_STYLE = "original_clock_style"
        private const val PENGUIN_CLOCK_STYLE = "lock_screen_custom_clock_style"
    }
}
