// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.proxy.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.auroraaosp.proxy.account.AccountStore
import org.auroraaosp.proxy.account.ZeroTierAccountClient
import org.auroraaosp.proxy.data.DaemonClient
import org.auroraaosp.proxy.data.PackageUidResolver
import org.auroraaosp.proxy.data.ProxyRepository
import org.auroraaosp.proxy.data.ZeroTierClient

class ProxyTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val daemon = DaemonClient()

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val status = daemon.getStatus()
            if (status.isRunning) {
                daemon.stop()
            } else {
                val repo = ProxyRepository(applicationContext)
                val state = repo.loadState()
                val payload = repo.buildStartRequestPayload(state, PackageUidResolver(applicationContext))
                payload.onSuccess { daemon.start(it) }
            }
            refreshTile()
        }
    }

    private fun refreshTile() {
        scope.launch {
            val status = daemon.getStatus()
            qsTile?.apply {
                state = when {
                    !status.daemonReachable -> Tile.STATE_UNAVAILABLE
                    status.isRunning -> Tile.STATE_ACTIVE
                    else -> Tile.STATE_INACTIVE
                }
                subtitle = when {
                    !status.daemonReachable -> "守护进程未就绪"
                    status.isRunning -> "无感透明代理"
                    else -> "已关闭"
                }
                updateTile()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

class ProxyBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        ProfileSyncScheduler.schedule(context)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = ProxyRepository(context.applicationContext)
                val state = repo.loadState()
                val accountConfig = AccountStore(context.applicationContext).config
                val accountRestored = accountConfig != null && runCatching {
                    ZeroTierAccountClient(ZeroTierClient()).restore(accountConfig)
                }.isSuccess
                if (!accountRestored && state.zeroTier.autoConnectOnBoot && state.zeroTier.activeNetworkId.isNotBlank()) {
                    val net = state.zeroTier.networks.find { it.networkId == state.zeroTier.activeNetworkId }
                    if (net != null) {
                        ZeroTierClient().start(net.networkId, net.allowGlobal)
                    }
                }
                if (state.settings.autoStartOnBoot && state.profiles.isNotEmpty()) {
                    val payload = repo.buildStartRequestPayload(state, PackageUidResolver(context.applicationContext))
                    payload.onSuccess { DaemonClient().start(it) }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class ProxyPackageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf(Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_CHANGED)) {
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val daemon = DaemonClient()
                val status = daemon.getStatus()
                if (!status.isRunning) return@launch
                // Re-apply resolved UID routing table cleanly when packages are installed/removed.
                val repo = ProxyRepository(context.applicationContext)
                val state = repo.loadState()
                val payload = repo.buildStartRequestPayload(state, PackageUidResolver(context.applicationContext))
                payload.onSuccess { daemon.start(it) }
            } finally {
                pending.finish()
            }
        }
    }
}
