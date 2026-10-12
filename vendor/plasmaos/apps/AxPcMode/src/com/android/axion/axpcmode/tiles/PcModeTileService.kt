/*
 * PlasmaAOSP: QS tile for Axion PC Mode (from AxionParts PcModeTileService).
 */
package com.android.axion.axpcmode.tiles

import android.app.StatusBarManager
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.android.axion.axpcmode.R
import com.android.axion.axpcmode.utils.PcModeController

class PcModeTileService : TileService() {

    private val settingsObserver =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                updateTileState()
            }
        }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val isEnabled = PcModeController.isEnabled(this)
        tile.state = if (isEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.qs_tile_pc_mode)
        tile.subtitle =
            if (isEnabled) getString(R.string.qs_tile_on) else getString(R.string.qs_tile_off)
        val iconRes =
            if (isEnabled) R.drawable.ic_qs_pc_mode else R.drawable.ic_qs_pc_mode_disabled
        tile.icon = Icon.createWithResource(this, iconRes)
        tile.updateTile()
    }

    override fun onStartListening() {
        super.onStartListening()
        contentResolver.registerContentObserver(
            android.provider.Settings.Secure.getUriFor(PcModeController.SETTING_KEY),
            false,
            settingsObserver,
        )
        updateTileState()
    }

    override fun onStopListening() {
        super.onStopListening()
        contentResolver.unregisterContentObserver(settingsObserver)
    }

    override fun onClick() {
        super.onClick()
        PcModeController.setEnabled(this, !PcModeController.isEnabled(this))
        updateTileState()
        getSystemService(StatusBarManager::class.java)?.collapsePanels()
    }
}
