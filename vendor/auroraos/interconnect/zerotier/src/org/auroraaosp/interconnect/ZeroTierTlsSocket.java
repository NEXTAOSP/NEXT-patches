// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.net.InetAddresses;

import com.zerotier.sockets.ZeroTierNative;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketException;
import java.util.Arrays;
import java.util.Objects;

/** Adapts one libzt TCP connection for JSSE's layered TLS socket. */
final class ZeroTierTlsSocket extends Socket {
    private final InetAddress mAddress;
    private final int mPort;
    private final int mDescriptor;
    private boolean mClosed;
    private int mTimeout;

    ZeroTierTlsSocket(String host, int port) throws IOException {
        mAddress = InetAddresses.parseNumericAddress(host);
        mPort = port;
        final int family = mAddress instanceof Inet4Address
                ? ZeroTierNative.ZTS_AF_INET : ZeroTierNative.ZTS_AF_INET6;
        mDescriptor = ZeroTierNative.zts_bsd_socket(family, ZeroTierNative.ZTS_SOCK_STREAM, 0);
        if (mDescriptor < 0) throw new SocketException("Cannot open ZeroTier socket");
        try {
            setSoTimeout(15_000);
            if (ZeroTierNative.zts_set_send_timeout(mDescriptor, 15, 0) != 0
                    || ZeroTierNative.zts_connect(mDescriptor, mAddress.getHostAddress(),
                            port, 10_000) != 0) {
                throw new SocketException("Cannot connect to vault over ZeroTier");
            }
        } catch (IOException | RuntimeException error) {
            close();
            throw error;
        }
    }

    @Override public boolean isConnected() { return true; }
    @Override public boolean isClosed() { return mClosed; }
    @Override public InetAddress getInetAddress() { return mAddress; }
    @Override public int getPort() { return mPort; }
    @Override public int getSoTimeout() { return mTimeout; }

    @Override
    public void setSoTimeout(int timeout) throws SocketException {
        if (ZeroTierNative.zts_set_recv_timeout(mDescriptor, timeout / 1000,
                timeout % 1000 * 1000) != 0) {
            throw new SocketException("Cannot set ZeroTier receive timeout");
        }
        mTimeout = timeout;
    }

    @Override
    public InputStream getInputStream() {
        return new InputStream() {
            @Override public int read() throws IOException {
                final byte[] single = new byte[1];
                return read(single, 0, 1) < 0 ? -1 : single[0] & 0xff;
            }

            @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                Objects.checkFromIndexSize(offset, length, bytes.length);
                if (length == 0) return 0;
                if (mClosed) throw new SocketException("ZeroTier socket closed");
                final byte[] buffer = offset == 0 && length == bytes.length
                        ? bytes : new byte[length];
                final int count = ZeroTierNative.zts_bsd_read(mDescriptor, buffer);
                if (count > 0 && buffer != bytes) {
                    System.arraycopy(buffer, 0, bytes, offset, count);
                }
                if (count < 0) throw new SocketException("ZeroTier read failed");
                return count == 0 ? -1 : count;
            }
        };
    }

    @Override
    public OutputStream getOutputStream() {
        return new OutputStream() {
            @Override public void write(int value) throws IOException {
                write(new byte[]{(byte) value}, 0, 1);
            }

            @Override public void write(byte[] bytes, int offset, int length) throws IOException {
                Objects.checkFromIndexSize(offset, length, bytes.length);
                while (length > 0) {
                    if (mClosed) throw new SocketException("ZeroTier socket closed");
                    final int batch = Math.min(length, 64 * 1024);
                    final byte[] buffer = offset == 0 && batch == bytes.length
                            ? bytes : Arrays.copyOfRange(bytes, offset, offset + batch);
                    final int count = ZeroTierNative.zts_bsd_write(mDescriptor, buffer);
                    if (count <= 0) throw new SocketException("ZeroTier write failed");
                    offset += count;
                    length -= count;
                }
            }
        };
    }

    @Override
    public void close() {
        if (!mClosed) {
            mClosed = true;
            ZeroTierNative.zts_bsd_close(mDescriptor);
        }
    }
}
