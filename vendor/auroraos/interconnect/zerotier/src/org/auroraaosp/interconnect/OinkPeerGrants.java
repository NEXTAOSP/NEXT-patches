// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;

/** Local grants for an authenticated Oink device. Pairing itself grants no access. */
final class OinkPeerGrants {
    enum Capability {
        INPUT(1),
        CLIPBOARD(2),
        FILES(4),
        AUDIO(8);

        final int bit;
        Capability(int bit) {
            this.bit = bit;
        }
    }

    private static final String PREFERENCES = "oink_peer_grants";
    private static final Object LOCK = new Object();
    private final SharedPreferences mPreferences;

    OinkPeerGrants(Context context) {
        mPreferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    boolean allows(String authenticatedPeer, Capability capability) {
        if (!validPeer(authenticatedPeer)) return false;
        synchronized (LOCK) {
            try {
                return (mPreferences.getInt(authenticatedPeer, 0) & capability.bit) != 0;
            } catch (ClassCastException corrupt) {
                return false;
            }
        }
    }

    /** Called only after the user confirms a grant for the currently paired device. */
    void set(String peer, Capability capability, boolean allowed) throws IOException {
        requirePeer(peer);
        synchronized (LOCK) {
            int previous;
            try {
                previous = mPreferences.getInt(peer, 0);
            } catch (ClassCastException corrupt) {
                previous = 0;
            }
            final int next = allowed ? previous | capability.bit : previous & ~capability.bit;
            final var edit = mPreferences.edit();
            if (next == 0) edit.remove(peer);
            else edit.putInt(peer, next);
            if (!edit.commit()) throw new IOException("Could not persist Oink permission");
        }
    }

    /** Revocation does not change the upstream roster or cancel other peers' grants. */
    void revokePeer(String peer) throws IOException {
        requirePeer(peer);
        synchronized (LOCK) {
            if (!mPreferences.edit().remove(peer).commit()) {
                throw new IOException("Could not revoke Oink permissions");
            }
        }
    }

    private static void requirePeer(String peer) {
        if (!validPeer(peer)) throw new IllegalArgumentException("Invalid Oink device ID");
    }

    private static boolean validPeer(String peer) {
        return peer != null && peer.matches("[0-9a-f]{64}");
    }
}
