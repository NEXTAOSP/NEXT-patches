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
import com.zerotier.sockets.ZeroTierNative;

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
    static final String AUTO_CONNECT = "auto_connect";
    private static final String RESTORE_DIRECTORY = "restore_directory";
    static final String ACTIVE_IDENTITY = "active_identity";
    private static final String CHANNEL = "zerotier";
    private static final int NOTIFICATION = 1;
    // Values from the pinned libzt ZTS_NETWORK_STATUS_* enum.
    private static final int NETWORK_OK = 1;
    private static final int NETWORK_ACCESS_DENIED = 2;
    private static final int NETWORK_NOT_FOUND = 3;
    private static final int NETWORK_PORT_ERROR = 4;
    private static final int NETWORK_CLIENT_TOO_OLD = 5;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final LocalBinder mBinder = new LocalBinder();
    private ZeroTierNode mNode;
    private org.auroraaosp.interconnect.system.IZeroTierSystem mSystemNode;
    private static final ExecutorService SYSTEM_WORKER = Executors.newSingleThreadExecutor();
    private int mSystemGeneration;
    private long mSystemNodeId;
    private RetainedZeroTierIdentity.Identity mRestoredIdentity;
    private Long mJoined;
    private Long mRequested;
    private String mCandidateDirectory;
    private long mCandidateId;
    private int mStatus = R.string.disconnected;
    private boolean mRunning;
    private long mStartupDeadline;
    private int mLastConnectionError;
    private long mJoinRetryAt;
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
            final long id = mNode == null ? mSystemNodeId : mNode.getId();
            final String status = id > 0 ? getString(mStatus) + "\n"
                    + getString(R.string.node_id, String.format(Locale.ROOT, "%010x", id))
                    : getString(mStatus);
            final InetAddress address = mStatus == R.string.connected ? assignedAddress() : null;
            final String addressLine = address == null ? "" : "\n"
                    + getString(R.string.zerotier_assigned_address, address.getHostAddress());
            final String backend = getString(ZeroTierSystemClient.enabled()
                    ? R.string.zerotier_backend_system : R.string.zerotier_backend_app);
            final String error = mLastConnectionError == 0 ? "" : "\n"
                    + getString(R.string.zerotier_error_code, mLastConnectionError);
            return status + addressLine + "\n" + backend + error;
        }

        void disconnect() {
            disconnectAndDisableAutoConnect();
        }

        java.io.File identityDirectory() {
            return activeIdentityDirectory();
        }

        String joinedNetworkId() {
            return mCandidateDirectory == null && mStatus == R.string.connected && mJoined != null
                    ? String.format(Locale.ROOT, "%016x", mJoined) : null;
        }

        boolean isRestoringIdentity() {
            return mCandidateDirectory != null;
        }

        boolean canRestoreIdentity() {
            return !mRunning && mCandidateDirectory == null;
        }

        boolean restoreIdentity(String directory, RetainedZeroTierIdentity.Identity identity) {
            if (!canRestoreIdentity()) return false;
            mCandidateDirectory = directory;
            mRestoredIdentity = identity;
            mCandidateId = Long.parseUnsignedLong(identity.nodeId(), 16);
            try {
                startForegroundService(new Intent(NetworkService.this, NetworkService.class)
                        .putExtra(RESTORE_DIRECTORY, directory)
                        .putExtra(EXTRA_NETWORK, parseNetworkId(identity.networkId())));
                return true;
            } catch (RuntimeException failure) {
                mCandidateDirectory = null;
                mRestoredIdentity = null;
                mCandidateId = 0;
                throw failure;
            }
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
            disconnectAndDisableAutoConnect();
            return START_NOT_STICKY;
        }
        final String requestedDirectory = intent == null ? null
                : intent.getStringExtra(RESTORE_DIRECTORY);
        if (!java.util.Objects.equals(requestedDirectory, mCandidateDirectory)) {
            if (requestedDirectory != null && !mRunning && mCandidateDirectory == null) {
                stopSelf(startId);
            }
            return START_NOT_STICKY;
        }
        final long network = intent == null ? savedAutoConnectNetwork(this)
                : intent.getLongExtra(EXTRA_NETWORK, 0);
        if (network == 0) {
            if (!mRunning) stopSelf(startId);
            return START_NOT_STICKY;
        }
        mRequested = network;
        mJoinRetryAt = 0;
        mLastConnectionError = 0;
        mStatus = R.string.connecting;
        invalidateDirectory();
        mRunning = true;
        mStartupDeadline = SystemClock.elapsedRealtime() + 90_000;
        startForeground(NOTIFICATION, notification());
        if (ZeroTierSystemClient.enabled()) {
            startSystemNode(network);
            mHandler.removeCallbacks(mPoll);
            mHandler.post(mPoll);
            return START_NOT_STICKY;
        }
        try {
            if (mNode == null) {
                final File directory = mCandidateDirectory == null ? activeIdentityDirectory()
                        : ZeroTierIdentityFiles.directory(this, mCandidateDirectory);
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

    private void startSystemNode(long network) {
        final int generation = ++mSystemGeneration;
        final var restored = mRestoredIdentity;
        final File source = activeIdentityDirectory();
        final String networkId = String.format(Locale.ROOT, "%016x", network);
        SYSTEM_WORKER.execute(() -> {
            final var system = ZeroTierSystemClient.find();
            if (system == null) {
                mHandler.post(() -> {
                    if (generation != mSystemGeneration || !mRunning) return;
                    if (SystemClock.elapsedRealtime() >= mStartupDeadline) {
                        endSession(R.string.zerotier_system_unavailable);
                        return;
                    }
                    setStatus(R.string.zerotier_system_starting);
                    mHandler.postDelayed(() -> {
                        if (generation == mSystemGeneration && mRunning) startSystemNode(network);
                    }, 5000);
                });
                return;
            }
            try {
                final var existing = ZeroTierSystemClient.readIdentity(system, networkId, "");
                if (restored != null) {
                    system.stop();
                    ZeroTierSystemClient.installIdentity(system, restored, true);
                } else if (existing == null && new File(source, "identity.secret").isFile()) {
                    ZeroTierSystemClient.installIdentity(system,
                            ZeroTierIdentityFiles.read(source, networkId, ""), false);
                }
                system.start(network, false,
                        restored == null ? 0 : Long.parseUnsignedLong(restored.nodeId(), 16));
                mHandler.post(() -> {
                    if (generation != mSystemGeneration || !mRunning) return;
                    mSystemNode = system;
                    mJoined = network;
                });
            } catch (java.io.IOException | android.os.RemoteException | RuntimeException failure) {
                mHandler.post(() -> {
                    if (generation == mSystemGeneration && mRunning) {
                        endSession(restored == null ? R.string.connection_failed
                                : R.string.zerotier_restore_failed);
                    }
                });
            }
        });
    }

    private void pollSystemNode() {
        if (mSystemNode == null) return;
        try {
            final int state = mSystemNode.getState();
            mSystemNodeId = mSystemNode.getNodeId();
            if (mCandidateDirectory != null) {
                if (mSystemNodeId == mCandidateId && mSystemNodeId != 0) {
                    final boolean saved = getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                            .putString(EXTRA_NETWORK, String.format(Locale.ROOT, "%016x", mRequested))
                            .commit();
                    if (!saved) {
                        endSession(R.string.zerotier_restore_failed);
                        return;
                    }
                    discardCandidate();
                } else if (mSystemNodeId != 0
                        || state == org.auroraaosp.interconnect.system.IZeroTierSystem.FAILED
                        || SystemClock.elapsedRealtime() >= mStartupDeadline) {
                    endSession(R.string.zerotier_restore_failed);
                    return;
                } else {
                    return;
                }
            }
            if (state == org.auroraaosp.interconnect.system.IZeroTierSystem.FAILED) {
                mLastConnectionError = mSystemNode.getLastError();
                endSession(R.string.zerotier_system_failed);
                return;
            }
            final int status = switch (state) {
                case org.auroraaosp.interconnect.system.IZeroTierSystem.ONLINE -> R.string.connected;
                case org.auroraaosp.interconnect.system.IZeroTierSystem.RETRYING ->
                        R.string.zerotier_retrying;
                default -> R.string.connecting;
            };
            setStatus(status);
        } catch (android.os.RemoteException | RuntimeException error) {
            endSession(R.string.connection_failed);
        }
    }

    private void stopSystemNode() {
        if (!ZeroTierSystemClient.enabled()) return;
        ++mSystemGeneration;
        mSystemNode = null;
        mSystemNodeId = 0;
        mJoined = null;
        SYSTEM_WORKER.execute(() -> {
            final var service = ZeroTierSystemClient.find();
            if (service == null) return;
            try {
                service.stop();
            } catch (android.os.RemoteException | RuntimeException error) {
                Log.w("AuroraInterconnect", "Could not stop the ZeroTier system node");
            }
        });
    }

    private File activeIdentityDirectory() {
        return ZeroTierIdentityFiles.directory(this,
                getSharedPreferences(PREFERENCES, MODE_PRIVATE).getString(ACTIVE_IDENTITY, null));
    }

    private boolean verifyCandidate() {
        if (mCandidateDirectory == null) return true;
        final long id = mNode.getId();
        if (id == 0 && SystemClock.elapsedRealtime() < mStartupDeadline) return false;
        if (id != mCandidateId || id == 0) {
            endSession(R.string.zerotier_restore_failed);
            return false;
        }
        final var preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE);
        final String previousDirectory = preferences.getString(ACTIVE_IDENTITY, null);
        final String previousNetwork = preferences.getString(EXTRA_NETWORK, null);
        if (!preferences.edit().putString(ACTIVE_IDENTITY, mCandidateDirectory)
                .putString(EXTRA_NETWORK, String.format(Locale.ROOT, "%016x", mRequested))
                .commit()) {
            preferences.edit().putString(ACTIVE_IDENTITY, previousDirectory)
                    .putString(EXTRA_NETWORK, previousNetwork).commit();
            endSession(R.string.zerotier_restore_failed);
            return false;
        }
        mCandidateDirectory = null;
        mRestoredIdentity = null;
        mCandidateId = 0;
        return true;
    }

    private boolean autoConnectEnabled() {
        return getSharedPreferences(PREFERENCES, MODE_PRIVATE).getBoolean(AUTO_CONNECT, false);
    }

    static long savedAutoConnectNetwork(android.content.Context context) {
        final var preferences = context.getSharedPreferences(PREFERENCES, MODE_PRIVATE);
        if (!preferences.getBoolean(AUTO_CONNECT, false)) return 0;
        return parseNetworkId(preferences.getString(EXTRA_NETWORK, ""));
    }

    static long parseNetworkId(String value) {
        return value.matches("[0-9a-fA-F]{16}") ? Long.parseUnsignedLong(value, 16) : 0;
    }

    private void disconnectAndDisableAutoConnect() {
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit().putBoolean(AUTO_CONNECT, false).apply();
        endSession(R.string.disconnected);
    }

    private void updateNetwork() {
        if (ZeroTierSystemClient.enabled()) {
            pollSystemNode();
            return;
        }
        if (!verifyCandidate()) return;
        if (!mNode.isOnline()) {
            if (mJoined == null && SystemClock.elapsedRealtime() >= mStartupDeadline) {
                endSession(R.string.connection_failed);
            } else {
                setStatus(R.string.connecting);
            }
            return;
        }
        if (!mRequested.equals(mJoined)) {
            if (SystemClock.elapsedRealtime() < mJoinRetryAt) return;
            if (mJoined != null) {
                final int result = mNode.leave(mJoined);
                if (result != 0) {
                    handleJoinFailure(result);
                    return;
                }
                mJoined = null;
            }
            final int result = mNode.join(mRequested);
            if (result != 0) {
                handleJoinFailure(result);
                return;
            }
            mJoined = mRequested;
            mLastConnectionError = 0;
        }
        final int networkStatus = ZeroTierNative.zts_net_get_status(mJoined);
        setStatus(switch (networkStatus) {
            case NETWORK_OK -> mNode.isNetworkTransportReady(mJoined)
                    ? R.string.connected : R.string.zerotier_address_pending;
            case NETWORK_ACCESS_DENIED -> R.string.zerotier_access_denied;
            case NETWORK_NOT_FOUND -> R.string.zerotier_network_not_found;
            case NETWORK_PORT_ERROR -> R.string.zerotier_port_error;
            case NETWORK_CLIENT_TOO_OLD -> R.string.zerotier_client_too_old;
            default -> R.string.waiting;
        });
    }

    private void handleJoinFailure(int result) {
        mLastConnectionError = result;
        Log.w("AuroraInterconnect", "libzt network operation failed: " + result);
        if (autoConnectEnabled() && SystemClock.elapsedRealtime() < mStartupDeadline) {
            mJoinRetryAt = SystemClock.elapsedRealtime() + 15_000;
            setStatus(R.string.zerotier_retrying);
        } else {
            endSession(R.string.connection_failed);
        }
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
        if (mSystemNode != null && mStatus == R.string.connected) {
            try {
                final InetAddress v4 = ZeroTierSystemClient.assignedAddress(false);
                return v4 == null ? ZeroTierSystemClient.assignedAddress(true) : v4;
            } catch (java.io.IOException failure) {
                return null;
            }
        }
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
        stopSystemNode();
        discardCandidate();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void discardCandidate() {
        final String candidate = mCandidateDirectory;
        mCandidateDirectory = null;
        mRestoredIdentity = null;
        mCandidateId = 0;
        if (candidate != null &&
                !candidate.equals(activeIdentityDirectory().getName())) {
            ZeroTierIdentityFiles.discard(this, candidate);
        }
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
        if (mCandidateDirectory != null) stopSystemNode();
        discardCandidate();
        super.onDestroy();
    }
}
