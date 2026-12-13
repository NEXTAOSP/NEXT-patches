// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.ztaccount

import android.os.IBinder
import org.auroraaosp.interconnect.system.IZeroTierSystem

class ZeroTierException(message: String) : Exception(message)

/** Thin client for the system ZeroTier service. */
object ZeroTierBridge {
    private const val SERVICE = "aurora_zerotier"

    data class Status(
        val available: Boolean,
        val state: Int,
        val nodeId: Long,
    )

    fun status(): Status {
        val service = find() ?: return Status(false, IZeroTierSystem.IDLE, 0)
        return try {
            Status(true, service.getState(), service.getNodeId())
        } catch (_: Exception) {
            Status(false, IZeroTierSystem.IDLE, 0)
        }
    }

    fun serviceAvailable(): Boolean = find() != null

    fun nodeHex(nodeId: Long): String =
        java.lang.Long.toUnsignedString(nodeId, 16).padStart(10, '0')

    /** Starts a fresh node, waits for its identity, and returns a config ready for upload. */
    fun joinNew(networkId: Long, timeoutMs: Long = 45_000): ZtConfig {
        val service = find() ?: throw ZeroTierException("service")
        try {
            service.stop()
            service.start(networkId, false, 0L)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException("interrupted")
                val state = service.getState()
                if (state == IZeroTierSystem.FAILED) {
                    throw ZeroTierException("failed")
                }
                val nodeId = service.getNodeId()
                if (nodeId != 0L) {
                    val identity = runCatching { service.readIdentity() }.getOrNull()
                    if (identity != null && identity.size == 270) {
                        return ZtConfig(
                            networkId = networkId,
                            nodeId = nodeId,
                            identity = identity,
                            allowGlobal = false,
                        )
                    }
                }
                Thread.sleep(500)
            }
            throw ZeroTierException("timeout")
        } catch (failure: Exception) {
            runCatching { service.stop() }
            if (failure is InterruptedException) throw failure
            if (failure is ZeroTierException) throw failure
            throw ZeroTierException("failed:${failure.message ?: failure.javaClass.simpleName}")
        }
    }

    /** Reinstalls a saved identity and starts the same network. */
    fun restore(config: ZtConfig) {
        val service = find() ?: throw ZeroTierException("service")
        try {
            service.stop()
            val nodeId = service.installIdentity(config.identity, true)
            if (nodeId == 0L) throw ZeroTierException("identity")
            if (config.nodeId != 0L && nodeId != config.nodeId) {
                throw ZeroTierException("identity")
            }
            service.start(config.networkId, config.allowGlobal, nodeId)
        } catch (failure: Exception) {
            if (failure is ZeroTierException) throw failure
            throw ZeroTierException("failed:${failure.message ?: failure.javaClass.simpleName}")
        }
    }

    fun stop() {
        runCatching { find()?.stop() }
    }

    private fun find(): IZeroTierSystem? = try {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("checkService", String::class.java)
            .invoke(null, SERVICE) as? IBinder
        binder?.let { IZeroTierSystem.Stub.asInterface(it) }
    } catch (_: Exception) {
        null
    }
}
