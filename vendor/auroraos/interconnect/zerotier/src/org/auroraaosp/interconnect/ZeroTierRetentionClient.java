// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.ServiceSpecificException;
import java.io.IOException;
import org.auroraaosp.hardware.ztretention.IZeroTierRetention;

/** Exchanges sealed records with the device's declared retention HAL. */
final class ZeroTierRetentionClient {
    private static final String INSTANCE = IZeroTierRetention.DESCRIPTOR + "/default";

    static boolean isAvailable() {
        try {
            return ServiceManager.checkService(INSTANCE) != null;
        } catch (SecurityException denied) {
            return false;
        }
    }

    byte[] read() throws IOException {
        try {
            final byte[] sealed = service().readRecord();
            return sealed.length == 0 ? null : sealed;
        } catch (RemoteException | ServiceSpecificException | SecurityException failure) {
            throw new IOException("Could not read the retained identity", failure);
        }
    }

    void write(byte[] sealed) throws IOException {
        try {
            service().writeRecord(sealed);
        } catch (RemoteException | ServiceSpecificException | SecurityException failure) {
            throw new IOException("Could not save the retained identity", failure);
        }
    }

    void delete() throws IOException {
        try {
            service().deleteRecord();
        } catch (RemoteException | ServiceSpecificException | SecurityException failure) {
            throw new IOException("Could not delete the retained identity", failure);
        }
    }

    private static IZeroTierRetention service() throws IOException {
        final var binder = ServiceManager.checkService(INSTANCE);
        if (binder == null) throw new IOException("Device identity retention service unavailable");
        return IZeroTierRetention.Stub.asInterface(binder);
    }
}
