// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.ServiceSpecificException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.auroraaosp.interconnect.system.IZeroTierSystem;

/** Internal client for primary-user control of the system ZeroTier node. */
final class ZeroTierSystemClient {
    private static final String NAME = "aurora_zerotier";

    static boolean enabled() {
        return android.os.UserHandle.myUserId() == android.os.UserHandle.USER_SYSTEM
                && android.os.SystemProperties.getBoolean("ro.aurora.zerotier.system", false);
    }

    static IZeroTierSystem find() {
        try {
            return IZeroTierSystem.Stub.asInterface(ServiceManager.checkService(NAME));
        } catch (SecurityException unavailable) {
            return null;
        }
    }

    static java.net.InetAddress assignedAddress(boolean ipv6) throws IOException {
        final var link = java.net.NetworkInterface.getByName("aurorazt0");
        if (link == null || !link.isUp()) return null;
        final var addresses = link.getInetAddresses();
        while (addresses.hasMoreElements()) {
            final var address = addresses.nextElement();
            if ((address instanceof java.net.Inet6Address) == ipv6
                    && !address.isLoopbackAddress() && !address.isLinkLocalAddress()
                    && !address.isAnyLocalAddress()) return address;
        }
        return null;
    }

    static java.net.Socket connect(String host, int port) throws IOException {
        final java.net.InetAddress target;
        try {
            target = android.net.InetAddresses.parseNumericAddress(host);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Expected a ZeroTier IP address", invalid);
        }
        final var service = find();
        requireRoute(service, target);
        final var local = assignedAddress(target instanceof java.net.Inet6Address);
        if (local == null) throw new IOException("ZeroTier address family is unavailable");
        final var socket = new java.net.Socket();
        try {
            socket.bind(new java.net.InetSocketAddress(local, 0));
            socket.connect(new java.net.InetSocketAddress(target, port), 10_000);
            requireRoute(service, target);
            socket.setSoTimeout(30_000);
            return socket;
        } catch (IOException | RuntimeException failure) {
            try {
                socket.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    private static void requireRoute(IZeroTierSystem service, java.net.InetAddress address)
            throws IOException {
        try {
            if (service == null || !service.hasRoute(address.getAddress())) {
                throw new IOException("No active ZeroTier route to the vault");
            }
        } catch (RemoteException | ServiceSpecificException | SecurityException failure) {
            throw new IOException("Could not verify the ZeroTier route", failure);
        }
    }

    static RetainedZeroTierIdentity.Identity readIdentity(IZeroTierSystem service,
            String networkId, String fingerprint) throws IOException {
        final byte[] secret;
        try {
            secret = service.readIdentity();
        } catch (RemoteException | ServiceSpecificException | SecurityException failure) {
            throw new IOException("Could not read the system node identity", failure);
        }
        if (secret.length == 0) return null;
        try {
            return new RetainedZeroTierIdentity.Identity(
                    new String(secret, StandardCharsets.US_ASCII), networkId, fingerprint);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("System node identity is invalid", invalid);
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    static void installIdentity(IZeroTierSystem service,
            RetainedZeroTierIdentity.Identity identity, boolean replace) throws IOException {
        final byte[] secret = identity.secret().getBytes(StandardCharsets.US_ASCII);
        try {
            final long expected = Long.parseUnsignedLong(identity.nodeId(), 16);
            if (service.installIdentity(secret, replace) != expected) {
                throw new IOException("System node identity did not match");
            }
        } catch (RemoteException | ServiceSpecificException | SecurityException failure) {
            throw new IOException("Could not install the system node identity", failure);
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }
}
