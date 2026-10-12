/*
 * Copyright (C) 2026 AuroraAOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.android.settings.deviceinfo.aboutphone

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemProperties
import android.text.format.Formatter
import android.widget.TextView
import androidx.preference.PreferenceScreen
import com.android.settings.R
import com.android.settingslib.core.AbstractPreferenceController
import com.android.settingslib.widget.LayoutPreference

/** Card header for About phone (uwu/Rising-style SW + HW rows). */
class PlasmaAboutDevicePreferenceController(context: Context) :
    AbstractPreferenceController(context) {

    override fun isAvailable(): Boolean = true

    override fun getPreferenceKey(): String = KEY_SW

    override fun displayPreference(screen: PreferenceScreen) {
        super.displayPreference(screen)
        val sw = screen.findPreference<LayoutPreference>(KEY_SW) ?: return
        sw.findViewById<TextView>(R.id.aurora_about_rom)?.text =
            mContext.getString(R.string.aurora_about_rom_name)
        sw.findViewById<TextView>(R.id.aurora_about_version)?.text =
            SystemProperties.get("ro.plasma.version", Build.DISPLAY)
        sw.findViewById<TextView>(R.id.aurora_about_device)?.text =
            Build.MODEL

        val hw = screen.findPreference<LayoutPreference>(KEY_HW) ?: return
        hw.findViewById<TextView>(R.id.aurora_about_hw_title)?.text = Build.MODEL
        hw.findViewById<TextView>(R.id.aurora_about_battery)?.text = batterySummary()
        hw.findViewById<TextView>(R.id.aurora_about_chipset)?.text = chipsetSummary()
        hw.findViewById<TextView>(R.id.aurora_about_display)?.text = displaySummary()
        hw.findViewById<TextView>(R.id.aurora_about_storage)?.text = storageSummary()
    }

    private fun batterySummary(): String {
        val unknown = mContext.getString(R.string.aurora_about_unknown)
        return try {
            val intent =
                mContext.registerReceiver(
                    null,
                    android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED),
                )
            val level = intent?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (level < 0) unknown else "${(level * 100) / scale}%"
        } catch (_: Exception) {
            unknown
        }
    }

    private fun chipsetSummary(): String {
        val unknown = mContext.getString(R.string.aurora_about_unknown)
        val soc = SystemProperties.get("ro.soc.model", "")
        if (soc.isNotBlank()) return soc
        val board = SystemProperties.get("ro.board.platform", "")
        return board.ifBlank { unknown }
    }

    private fun displaySummary(): String {
        val dm = mContext.resources.displayMetrics
        return "${dm.widthPixels} × ${dm.heightPixels}"
    }

    private fun storageSummary(): String {
        return try {
            val stat = StatFs(Environment.getDataDirectory().absolutePath)
            val total = stat.totalBytes
            val avail = stat.availableBytes
            val used = total - avail
            Formatter.formatFileSize(mContext, used) + " / " +
                Formatter.formatFileSize(mContext, total)
        } catch (_: Exception) {
            mContext.getString(R.string.aurora_about_unknown)
        }
    }

    companion object {
        const val KEY_SW = "aurora_about_sw_header"
        const val KEY_HW = "aurora_about_hw_header"
    }
}
