// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.Manifest;
import android.app.AlertDialog;
import android.os.UserHandle;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Switch;

public final class NetworkActivity extends InterconnectActivity {
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private EditText mNetworkId;
    private TextView mStatus;
    private Switch mAutoConnect;
    private NetworkService.LocalBinder mNetworkService;
    private boolean mBound;
    private boolean mRetentionBusy;
    private static final java.util.concurrent.Executor RETENTION_WORKER =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final ServiceConnection mConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName component, IBinder service) {
            mNetworkService = (NetworkService.LocalBinder) service;
        }

        @Override
        public void onServiceDisconnected(ComponentName component) {
            mNetworkService = null;
        }
    };
    private final Runnable mRefresh = new Runnable() {
        @Override
        public void run() {
            final String status = mNetworkService == null ? getString(R.string.disconnected)
                    : mNetworkService.status();
            if (!status.contentEquals(mStatus.getText())) mStatus.setText(status);
            mHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final LinearLayout content = column();
        final LinearLayout connection = section(content, R.string.ui_connection);
        mStatus = new TextView(this);
        statusText(mStatus);
        connection.addView(mStatus);
        mNetworkId = new EditText(this);
        mNetworkId.setId(R.id.network_id_input);
        mNetworkId.setHint(R.string.network_id);
        mNetworkId.setSingleLine(true);
        mNetworkId.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mNetworkId.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        mNetworkId.setText(getSharedPreferences(NetworkService.PREFERENCES, MODE_PRIVATE)
                .getString(NetworkService.EXTRA_NETWORK, ""));
        connection.addView(mNetworkId);
        mAutoConnect = new Switch(this);
        mAutoConnect.setText(R.string.zerotier_auto_connect);
        connection.addView(mAutoConnect);
        refreshAutoConnect();
        mAutoConnect.setOnClickListener(view -> {
            if (mAutoConnect.isChecked()) {
                join();
                refreshAutoConnect();
            } else {
                getSharedPreferences(NetworkService.PREFERENCES, MODE_PRIVATE).edit()
                        .putBoolean(NetworkService.AUTO_CONNECT, false).apply();
            }
        });
        addButton(connection, R.string.join, this::join);
        addButton(connection, R.string.disconnect, () -> {
            if (mNetworkService != null) mNetworkService.disconnect();
            else {
                getSharedPreferences(NetworkService.PREFERENCES, MODE_PRIVATE).edit()
                        .putBoolean(NetworkService.AUTO_CONNECT, false).apply();
                startService(new Intent(this, NetworkService.class).setAction(NetworkService.DISCONNECT));
            }
            refreshAutoConnect();
        });
        if (UserHandle.myUserId() == UserHandle.USER_SYSTEM
                && ZeroTierRetentionClient.isAvailable()) {
            final LinearLayout retention = section(content, R.string.zerotier_retention);
            addButton(retention, R.string.zerotier_save_identity, () -> identityPassphrase(true));
            addButton(retention, R.string.zerotier_restore_identity, () -> identityPassphrase(false));
            addButton(retention, R.string.zerotier_delete_identity, this::confirmDeleteIdentity);
        }
        final LinearLayout tools = section(content, R.string.ui_services);
        addButton(tools, R.string.proxy_title,
                () -> startActivity(new Intent(this, ProxyActivity.class)));
        showPage(content);
    }

    @Override
    protected void onStart() {
        super.onStart();
        refreshAutoConnect();
        mBound = bindService(new Intent(this, NetworkService.class), mConnection, BIND_AUTO_CREATE);
        mHandler.post(mRefresh);
    }

    @Override
    protected void onStop() {
        mHandler.removeCallbacks(mRefresh);
        if (mBound) unbindService(mConnection);
        mBound = false;
        mNetworkService = null;
        super.onStop();
    }

    private void identityPassphrase(boolean save) {
        if (mRetentionBusy) return;
        final var service = mNetworkService;
        final String network = service == null ? null : service.joinedNetworkId();
        if (service == null || (save ? network == null : !service.canRestoreIdentity())) {
            retentionMessage(save ? R.string.zerotier_save_requires_connection
                    : R.string.zerotier_restore_requires_disconnect);
            return;
        }
        final EditText passphrase = new EditText(this);
        passphrase.setSingleLine(true);
        passphrase.setSaveEnabled(false);
        passphrase.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_PASSWORD);
        passphrase.setHint(R.string.zerotier_retention_passphrase);
        new AlertDialog.Builder(this)
                .setTitle(save ? R.string.zerotier_save_identity : R.string.zerotier_restore_identity)
                .setMessage(save ? R.string.zerotier_save_identity_message
                        : R.string.zerotier_restore_identity_message)
                .setView(passphrase)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    final char[] password = new char[passphrase.length()];
                    passphrase.getText().getChars(0, password.length, password, 0);
                    passphrase.getText().clear();
                    final java.io.File directory = service.identityDirectory();
                    retentionWork(() -> {
                        try {
                            final var client = new ZeroTierRetentionClient();
                            if (save) {
                                final var system = ZeroTierSystemClient.find();
                                final var identity = ZeroTierSystemClient.enabled()
                                        ? (system == null ? null
                                                : ZeroTierSystemClient.readIdentity(system, network, ""))
                                        : ZeroTierIdentityFiles.read(directory, network, "");
                                if (identity == null) throw new java.io.IOException("Identity unavailable");
                                client.write(RetainedInterconnectIdentity.seal(
                                        DeviceConfigSnapshot.snapshot(this, identity), password));
                                return () -> retentionMessage(R.string.zerotier_identity_saved);
                            }
                            final byte[] sealed = client.read();
                            if (sealed == null) {
                                return () -> retentionMessage(R.string.zerotier_identity_missing);
                            }
                            final Object unlocked = RetainedInterconnectIdentity.unlock(sealed, password);
                            final RetainedZeroTierIdentity.Identity identity;
                            if (unlocked instanceof RetainedInterconnectIdentity.Snapshot snapshot) {
                                identity = snapshot.zerotier();
                                DeviceConfigSnapshot.restore(this, snapshot);
                            } else {
                                identity = (RetainedZeroTierIdentity.Identity) unlocked;
                            }
                            final String candidate = ZeroTierIdentityFiles.stage(this, identity);
                            return () -> {
                                boolean handedOff = false;
                                try {
                                    if (isDestroyed() || isFinishing()) return;
                                    handedOff = mNetworkService == service
                                            && service.restoreIdentity(candidate, identity);
                                    if (handedOff) mNetworkId.setText(identity.networkId());
                                    else retentionMessage(R.string.zerotier_restore_requires_disconnect);
                                } finally {
                                    if (!handedOff) RETENTION_WORKER.execute(
                                            () -> ZeroTierIdentityFiles.discard(this, candidate));
                                }
                            };
                        } finally {
                            java.util.Arrays.fill(password, '\0');
                        }
                    });
                }).show();
    }

    private void confirmDeleteIdentity() {
        if (mRetentionBusy) return;
        new AlertDialog.Builder(this)
                .setTitle(R.string.zerotier_delete_identity)
                .setMessage(R.string.zerotier_delete_identity_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> retentionWork(() -> {
                    new ZeroTierRetentionClient().delete();
                    return () -> retentionMessage(R.string.zerotier_identity_deleted);
                })).show();
    }

    private interface RetentionWork {
        Runnable run() throws java.io.IOException, java.security.GeneralSecurityException;
    }

    private void retentionWork(RetentionWork work) {
        mRetentionBusy = true;
        RETENTION_WORKER.execute(() -> {
            Runnable result;
            try {
                result = work.run();
            } catch (java.io.IOException | java.security.GeneralSecurityException | RuntimeException failure) {
                result = () -> retentionMessage(R.string.zerotier_retention_failed);
            }
            final Runnable completed = result;
            runOnUiThread(() -> {
                mRetentionBusy = false;
                try {
                    completed.run();
                } catch (RuntimeException failure) {
                    retentionMessage(R.string.zerotier_retention_failed);
                }
            });
        });
    }

    private void retentionMessage(int message) {
        if (isDestroyed() || isFinishing()) return;
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
    }

    private void refreshAutoConnect() {
        mAutoConnect.setChecked(getSharedPreferences(NetworkService.PREFERENCES, MODE_PRIVATE)
                .getBoolean(NetworkService.AUTO_CONNECT, false));
    }

    private void join() {
        if (mRetentionBusy || (mNetworkService != null
                && mNetworkService.isRestoringIdentity())) return;
        final String network = mNetworkId.getText().toString().trim();
        final long networkId = NetworkService.parseNetworkId(network);
        if (networkId == 0) {
            mNetworkId.setError(getString(R.string.invalid_network_id));
            return;
        }
        mNetworkId.setError(null);
        getSharedPreferences(NetworkService.PREFERENCES, MODE_PRIVATE).edit()
                .putBoolean(NetworkService.AUTO_CONNECT, mAutoConnect.isChecked())
                .putString(NetworkService.EXTRA_NETWORK, network.toLowerCase(java.util.Locale.ROOT))
                .apply();
        startForegroundService(new Intent(this, NetworkService.class)
                .putExtra(NetworkService.EXTRA_NETWORK, networkId));
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private void addButton(LinearLayout layout, int title, Runnable action) {
        final Button button = new Button(this);
        styleButton(button);
        button.setText(title);
        button.setOnClickListener(view -> action.run());
        layout.addView(button);
    }
}
