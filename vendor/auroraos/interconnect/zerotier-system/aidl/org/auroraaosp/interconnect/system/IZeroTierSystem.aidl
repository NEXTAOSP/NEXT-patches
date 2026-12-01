// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect.system;

/** Owns one system Ethernet attachment for the primary user's ZeroTier network. */
interface IZeroTierSystem {
    const int IDLE = 0;
    const int CONNECTING = 1;
    const int ONLINE = 2;
    const int RETRYING = 3;
    const int FAILED = 4;

    void start(long networkId, boolean allowGlobal, long restoredNodeId);
    void stop();
    int getState();
    int getLastError();
    long getNodeId();
    boolean hasRoute(in byte[] address);

    /** Empty when there is no system node identity yet. */
    byte[] readIdentity();

    /** Imports a first identity, or stages a replacement for a later start with its node ID. */
    long installIdentity(in byte[] identity, boolean replaceExisting);
}
