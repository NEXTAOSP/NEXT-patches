/*
 * Copyright (C) 2026 NEXTAOSP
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

package org.auroraaosp.proxy.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.auroraaosp.proxy.ProxyPolicyStore

class ProxyTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val next = !ProxyPolicyStore.isOverrideEnabled(this)
        ProxyPolicyStore.setOverrideEnabled(this, next)
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val enabled = ProxyPolicyStore.isOverrideEnabled(this)
        val vpn = ProxyPolicyStore.getActiveVpnInfo(this)
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = when {
            !enabled -> "未接管"
            vpn.active -> vpn.appLabel ?: vpn.packageName ?: "已接管 VPN"
            else -> "等待 VPN"
        }
        tile.updateTile()
    }
}
