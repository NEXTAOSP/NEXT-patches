// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.Handler;
import android.os.SystemClock;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import com.zerotier.sockets.ZeroTierNode;

import java.io.File;
import java.net.InetAddress;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.json.JSONException;

/** Owns the process-wide ZeroTier node independently of the activity lifecycle. */
public final class NetworkService extends Service {
    static final String DISCONNECT = "org.auroraaosp.interconnect.DISCONNECT";
    static final String EXTRA_NETWORK = "network";
    static final String PREFERENCES = "network";
    private static final String CHANNEL = "zerotier";
    private static final int NOTIFICATION = 1;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final LocalBinder mBinder = new LocalBinder();
    private ZeroTierNode mNode;
    private Long mJoined;
    private Long mRequested;
    private int mStatus = R.string.disconnected;
    private boolean mRunning;
    private long mStartupDeadline;
    private final ExecutorService mDirectoryWorker = Executors.newSingleThreadExecutor();
    private final ArrayList<Runnable> mDirectoryListeners = new ArrayList<>();
    private Future<?> mDirectoryTask;
    private int mDirectoryGeneration;
    private X509Certificate mRouteCertificate;
    private CloudHttpsTransport.DirectoryRoute mDirectoryRoute;
    private int mDirectoryStatus = R.string.disconnected;
    private Runnable mDirectoryRetry;
    private final Runnable mPoll = new Runnable() {
        @Override
        public void run() {
            if (!mRunning) return;
            updateNetwork();
            if (mRunning) mHandler.postDelayed(this, 1000);
        }
    };

    final class LocalBinder extends Binder {
        String status() {
            final long id = mNode == null ? 0 : mNode.getId();
            return id > 0 ? getString(mStatus) + "\n"
                    + getString(R.string.node_id, String.format(Locale.ROOT, "%010x", id))
                    : getString(mStatus);
        }

        void disconnect() {
            endSession(R.string.disconnected);
        }

        void observeDirectory(Runnable listener) {
            if (!mDirectoryListeners.contains(listener)) mDirectoryListeners.add(listener);
            listener.run();
        }

        void stopObservingDirectory(Runnable listener) {
            mDirectoryListeners.remove(listener);
        }

        CloudHttpsTransport.DirectoryRoute routeFor(X509Certificate certificate) {
            return mStatus == R.string.connected && certificate != null
                    && certificate.equals(mRouteCertificate) ? mDirectoryRoute : null;
        }

        void refreshDirectory() {
            refreshSavedDirectory();
        }

        int directoryStatus() {
            return mDirectoryStatus;
        }

        InetAddress assignedAddress() {
            return NetworkService.this.assignedAddress();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, getString(R.string.app_name),
                        NotificationManager.IMPORTANCE_LOW));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && DISCONNECT.equals(intent.getAction())) {
            endSession(R.string.disconnected);
            return START_NOT_STICKY;
        }
        if (intent == null || !intent.hasExtra(EXTRA_NETWORK)) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        mRequested = intent.getLongExtra(EXTRA_NETWORK, 0);
        mStatus = R.string.connecting;
        invalidateDirectory();
        mRunning = true;
        mStartupDeadline = SystemClock.elapsedRealtime() + 90_000;
        startForeground(NOTIFICATION, notification());
        try {
            if (mNode == null) {
                final File directory = new File(getFilesDir(), "zerotier");
                final ZeroTierNode node = new ZeroTierNode();
                if ((!directory.isDirectory() && !directory.mkdir())
                        || node.initFromStorage(directory.getAbsolutePath()) != 0
                        || node.start() != 0) {
                    endSession(R.string.connection_failed);
                    return START_NOT_STICKY;
                }
                mNode = node;
            }
            mHandler.removeCallbacks(mPoll);
            mHandler.post(mPoll);
        } catch (LinkageError error) {
            Log.w("AuroraInterconnect", "ZeroTier SDK failed to load", error);
            endSession(R.string.connection_failed);
        }
        return START_NOT_STICKY;
    }

    private void updateNetwork() {
        if (!mNode.isOnline()) {
            if (mJoined == null && SystemClock.elapsedRealtime() >= mStartupDeadline) {
                endSession(R.string.connection_failed);
            } else {
                setStatus(R.string.connecting);
            }
            return;
        }
        if (!mRequested.equals(mJoined)) {
            if ((mJoined != null && mNode.leave(mJoined) != 0)
                    || mNode.join(mRequested) != 0) {
                endSession(R.string.connection_failed);
                return;
            }
            mJoined = mRequested;
            getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                    .putString(EXTRA_NETWORK, String.format(Locale.ROOT, "%016x", mJoined))
                    .apply();
        }
        setStatus(mNode.isNetworkTransportReady(mJoined) ? R.string.connected : R.string.waiting);
    }

    private void setStatus(int status) {
        if (mStatus == status) return;
        mStatus = status;
        if (status == R.string.connected) {
            refreshSavedDirectory();
            registerThisDevice();
        } else invalidateDirectory();
        getSystemService(NotificationManager.class).notify(NOTIFICATION, notification());
    }

    private void invalidateDirectory() {
        mDirectoryGeneration++;
        if (mDirectoryRetry != null) mHandler.removeCallbacks(mDirectoryRetry);
        mDirectoryRetry = null;
        if (mDirectoryTask != null) mDirectoryTask.cancel(true);
        mDirectoryTask = null;
        mDirectoryRoute = null;
        mRouteCertificate = null;
        mDirectoryStatus = mStatus == R.string.connected ? R.string.cloud_working : mStatus;
        notifyDirectoryListeners();
    }

    private void notifyDirectoryListeners() {
        for (Runnable listener : List.copyOf(mDirectoryListeners)) listener.run();
    }

    private void refreshSavedDirectory() {
        refreshSavedDirectory(0);
    }

    private void refreshSavedDirectory(int retry) {
        invalidateDirectory();
        if (!mRunning || mStatus != R.string.connected) return;
        final int generation = mDirectoryGeneration;
        mDirectoryTask = mDirectoryWorker.submit(() -> {
            try {
                final byte[] vaultJson = new VaultPairingStore(this).read();
                final byte[] directoryJson = new VaultPairingStore(
                        this, VaultPairingStore.Kind.DIRECTORY).read();
                if (vaultJson == null || directoryJson == null) {
                    mHandler.post(() -> {
                        if (generation != mDirectoryGeneration || !mRunning) return;
                        mDirectoryStatus = R.string.cloud_directory_missing;
                        notifyDirectoryListeners();
                    });
                    return;
                }
                final CloudPairing vault = CloudPairing.parse(vaultJson, "vault");
                final CloudPairing directory = CloudPairing.parse(directoryJson, "directory");
                final var transport = new CloudHttpsTransport(directory.endpoint(), directory.token(),
                        directory.certificate(), true);
                final var route = transport.findBackupDevice(vault.fingerprint());
                mHandler.post(() -> {
                    if (generation != mDirectoryGeneration || !mRunning) return;
                    mDirectoryRoute = route;
                    mRouteCertificate = vault.certificate();
                    mDirectoryStatus = route == null ? R.string.cloud_vault_not_found
                            : R.string.connected;
                    notifyDirectoryListeners();
                });
            } catch (IOException | GeneralSecurityException | JSONException
                    | RuntimeException | LinkageError error) {
                // Pairing credentials and remote URLs must stay out of the log.
                Log.w("AuroraInterconnect", "Saved directory refresh failed");
                mHandler.post(() -> {
                    if (generation != mDirectoryGeneration || !mRunning) return;
                    mDirectoryStatus = R.string.cloud_failed;
                    notifyDirectoryListeners();
                    if (retry < 4) {
                        mDirectoryRetry = () -> refreshSavedDirectory(retry + 1);
                        mHandler.postDelayed(mDirectoryRetry, 2_000L << retry);
                    }
                });
            }
        });
    }

    private Notification notification() {
        final PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, NetworkActivity.class), PendingIntent.FLAG_IMMUTABLE);
        final PendingIntent disconnect = PendingIntent.getService(this, 0,
                new Intent(this, NetworkService.class).setAction(DISCONNECT),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(mStatus))
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this,
                                android.R.drawable.ic_menu_close_clear_cancel),
                        getString(R.string.disconnect), disconnect).build())
                .build();
    }

    private InetAddress assignedAddress() {
        if (mNode == null || mJoined == null || mStatus != R.string.connected) return null;
        try {
            final InetAddress v4 = mNode.getIPv4Address(mJoined);
            if (routable(v4)) return v4;
        } catch (RuntimeException ignored) {
        }
        try {
            final InetAddress v6 = mNode.getIPv6Address(mJoined);
            if (routable(v6)) return v6;
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    private static boolean routable(InetAddress address) {
        return address != null && !address.isAnyLocalAddress() && !address.isLoopbackAddress()
                && !address.isMulticastAddress() && !address.isLinkLocalAddress();
    }

    private void registerThisDevice() {
        final InetAddress address = assignedAddress();
        if (address == null) return;
        mDirectoryWorker.execute(() -> {
            try {
                DeviceDirectory.register(this, address, DeviceDirectory.savedName(this));
            } catch (Exception ignored) {
                // Registration is best-effort; the personal cloud page can retry.
            }
        });
    }

    private void endSession(int status) {
        mHandler.removeCallbacks(mPoll);
        mRunning = false;
        mStatus = status;
        invalidateDirectory();
        mRequested = null;
        stopNode();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void stopNode() {
        if (mNode == null) return;
        if (mJoined != null) mNode.leave(mJoined);
        mNode.stop();
        mJoined = null;
        mNode = null;
    }

    @Override
    public void onDestroy() {
        mRunning = false;
        mStatus = R.string.disconnected;
        invalidateDirectory();
        mDirectoryWorker.shutdownNow();
        mDirectoryListeners.clear();
        mHandler.removeCallbacks(mPoll);
        stopNode();
        super.onDestroy();
    }
}
