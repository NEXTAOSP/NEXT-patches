// SPDX-License-Identifier: Apache-2.0
package app.nectarlink.android.aurora

import android.content.Context
import android.os.IBinder
import android.util.Log
import app.nectarlink.android.R
import org.auroraaosp.interconnect.system.IZeroTierSystem
import java.net.NetworkInterface

/** Starts the system ZeroTier TAP before NectarLink's QUIC node. */
object ZeroTierSession {
    private const val TAG = "AuroraZeroTier"
    private const val SERVICE = "aurora_zerotier"
    const val PREFERENCES = "network"
    const val NETWORK = "network"
    const val AUTO_CONNECT = "auto_connect"

    fun systemEnabled(): Boolean = try {
        android.os.Process.myUid() / 100000 == 0 &&
            Class.forName("android.os.SystemProperties")
                .getMethod("getBoolean", String::class.java, Boolean::class.javaPrimitiveType)
                .invoke(null, "ro.aurora.zerotier.system", false) as Boolean
    } catch (_: Exception) {
        false
    }

    fun parseNetworkId(value: String): Long {
        if (!value.matches(Regex("[0-9a-fA-F]{16}"))) return 0
        return value.toLong(16)
    }

    fun tapReady(): Boolean = try {
        val link = NetworkInterface.getByName("aurorazt0")
        link != null && link.isUp
    } catch (_: Exception) {
        false
    }

    fun start(context: Context, restoredNodeId: Long = 0): Boolean {
        val prefs = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(AUTO_CONNECT, false) && !systemEnabled() && restoredNodeId == 0L) {
            return tapReady()
        }
        val network = parseNetworkId(prefs.getString(NETWORK, "") ?: "")
        if (network == 0L) return true
        val service = find() ?: return false
        return try {
            if (restoredNodeId != 0L || service.state != IZeroTierSystem.ONLINE) {
                service.start(network, false, restoredNodeId)
            }
            true
        } catch (failure: Exception) {
            Log.w(TAG, "system ZeroTier start failed", failure)
            false
        }
    }

    fun restoreNode(secret: ByteArray, networkId: Long, connect: Boolean): Long {
        val service = find() ?: throw IllegalStateException("system ZeroTier unavailable")
        service.stop()
        val nodeId = service.installIdentity(secret, true)
        if (connect && networkId != 0L) {
            service.start(networkId, false, nodeId)
        }
        return nodeId
    }

    fun stop() {
        try {
            find()?.stop()
        } catch (failure: Exception) {
            Log.w(TAG, "system ZeroTier stop failed", failure)
        }
    }

    fun statusLabel(context: Context): String {
        val service = find() ?: return context.getString(
            if (systemEnabled()) R.string.aurora_zt_status_missing else R.string.aurora_zt_status_app,
        )
        return try {
            when (service.state) {
                IZeroTierSystem.ONLINE -> context.getString(
                    R.string.aurora_zt_status_online,
                    "%010x".format(service.nodeId),
                )
                IZeroTierSystem.CONNECTING, IZeroTierSystem.RETRYING ->
                    context.getString(R.string.aurora_zt_status_connecting)
                IZeroTierSystem.FAILED ->
                    context.getString(R.string.aurora_zt_status_failed, service.lastError.toString())
                else -> context.getString(R.string.aurora_zt_status_idle)
            }
        } catch (_: Exception) {
            context.getString(R.string.aurora_zt_status_unavailable)
        }
    }

    fun waitForTap(timeoutMs: Long = 20_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (tapReady()) return true
            Thread.sleep(500)
        }
        return tapReady()
    }

    fun find(): IZeroTierSystem? {
        val binder = serviceBinder(SERVICE) ?: return null
        return IZeroTierSystem.Stub.asInterface(binder)
    }

    internal fun serviceBinder(name: String): IBinder? = try {
        Class.forName("android.os.ServiceManager")
            .getMethod("checkService", String::class.java)
            .invoke(null, name) as? IBinder
    } catch (_: Exception) {
        null
    }
}
