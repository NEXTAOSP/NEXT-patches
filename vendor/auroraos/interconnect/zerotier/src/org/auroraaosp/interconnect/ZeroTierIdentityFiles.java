// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.UUID;

/** Keeps a restored identity isolated until libzt has loaded and verified it. */
final class ZeroTierIdentityFiles {
    private static final String DEFAULT_DIRECTORY = "zerotier";
    private static final String RESTORE_PREFIX = "zerotier-restored-";
    private static final String RESTORED_DIRECTORY_PATTERN = "zerotier-restored-[0-9a-f-]{36}";
    private static final String SECRET = "identity.secret";
    private static final String PUBLIC = "identity.public";

    static File directory(Context context, String name) {
        if (name == null || !name.matches(RESTORED_DIRECTORY_PATTERN)) {
            name = DEFAULT_DIRECTORY;
        }
        return new File(context.getFilesDir(), name);
    }

    static RetainedZeroTierIdentity.Identity read(
            File directory, String networkId, String fingerprint) throws IOException {
        final byte[] secret = readBounded(new File(directory, SECRET));
        try {
            final String identity = new String(secret, StandardCharsets.US_ASCII).trim();
            final var saved = new RetainedZeroTierIdentity.Identity(identity, networkId, fingerprint);
            final String publicIdentity = Files.readString(
                    new File(directory, PUBLIC).toPath(), StandardCharsets.US_ASCII).trim();
            if (!saved.publicIdentity().equals(publicIdentity)) {
                throw new IOException("ZeroTier identity files do not match");
            }
            return saved;
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid ZeroTier identity", invalid);
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    private static byte[] readBounded(File file) throws IOException {
        try (var input = Files.newInputStream(file.toPath())) {
            final byte[] bytes = input.readNBytes(273);
            if (bytes.length < 270 || bytes.length > 272) {
                Arrays.fill(bytes, (byte) 0);
                throw new IOException("Invalid ZeroTier identity length");
            }
            return bytes;
        }
    }

    static String stage(Context context, RetainedZeroTierIdentity.Identity identity)
            throws IOException {
        final String name = RESTORE_PREFIX + UUID.randomUUID();
        final File directory = directory(context, name);
        if (!directory.mkdir()) throw new IOException("Cannot stage ZeroTier identity");
        boolean complete = false;
        try {
            Os.chmod(directory.getAbsolutePath(), 0700);
            write(new File(directory, SECRET), identity.secret());
            write(new File(directory, PUBLIC), identity.publicIdentity());
            sync(directory);
            sync(context.getFilesDir());
            complete = true;
            return name;
        } catch (ErrnoException error) {
            throw new IOException("Cannot secure staged ZeroTier identity", error);
        } finally {
            if (!complete) {
                new File(directory, SECRET).delete();
                new File(directory, PUBLIC).delete();
                directory.delete();
            }
        }
    }

    static void discardInterruptedRestores(Context context, String active) {
        // Snapshot names before any Activity or Service can start a new restore.
        final String[] interrupted = context.getFilesDir().list(
                (parent, name) -> name.matches(RESTORED_DIRECTORY_PATTERN) && !name.equals(active));
        if (interrupted == null || interrupted.length == 0) return;
        new Thread(() -> {
            for (String name : interrupted) discard(context, name);
        }, "ZeroTier identity cleanup").start();
    }

    static void discard(Context context, String name) {
        if (name == null || !name.matches(RESTORED_DIRECTORY_PATTERN)) return;
        final File directory = directory(context, name);
        try (var paths = Files.walk(directory.toPath())) {
            for (var path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException | java.io.UncheckedIOException failure) {
            android.util.Log.w("AuroraInterconnect", "Could not remove staged ZeroTier identity");
        }
    }

    private static void write(File file, String value) throws IOException, ErrnoException {
        final byte[] bytes = value.getBytes(StandardCharsets.US_ASCII);
        try (var output = new FileOutputStream(file)) {
            Os.chmod(file.getAbsolutePath(), 0600);
            output.write(bytes);
            output.getFD().sync();
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    private static void sync(File directory) throws ErrnoException {
        final var fd = Os.open(directory.getAbsolutePath(),
                OsConstants.O_RDONLY | OsConstants.O_CLOEXEC, 0);
        try {
            Os.fsync(fd);
        } finally {
            Os.close(fd);
        }
    }
}
