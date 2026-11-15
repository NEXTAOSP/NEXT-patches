// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.Manifest;
import android.app.Activity;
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

public final class NetworkActivity extends Activity {
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private EditText mNetworkId;
    private TextView mStatus;
    private NetworkService.LocalBinder mNetworkService;
    private boolean mBound;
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
            mStatus.setText(mNetworkService == null ? getString(R.string.disconnected)
                    : mNetworkService.status());
            mHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        final int padding = (int) (24 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding, padding, padding);
        mNetworkId = new EditText(this);
        mNetworkId.setHint(R.string.network_id);
        mNetworkId.setSingleLine(true);
        mNetworkId.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mNetworkId.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        mNetworkId.setText(getSharedPreferences(NetworkService.PREFERENCES, MODE_PRIVATE)
                .getString(NetworkService.EXTRA_NETWORK, ""));
        content.addView(mNetworkId);
        addButton(content, R.string.join, this::join);
        addButton(content, R.string.disconnect, () -> {
            if (mNetworkService != null) mNetworkService.disconnect();
        });
        addButton(content, R.string.cloud_title,
                () -> startActivity(new Intent(this, CloudActivity.class)));
        addButton(content, R.string.local_archives,
                () -> startActivity(new Intent(this, ApplicationArchivesActivity.class)));
        addButton(content, R.string.transfer_title,
                () -> startActivity(new Intent(this, TransfersActivity.class)));
        addButton(content, R.string.proxy_title,
                () -> startActivity(new Intent(this, ProxyActivity.class)));
        mStatus = new TextView(this);
        content.addView(mStatus);
        setContentView(content);
        BackupScheduleService.restoreAsync(this, () -> {});
    }

    @Override
    protected void onStart() {
        super.onStart();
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

    private void join() {
        final String network = mNetworkId.getText().toString().trim();
        if (!network.matches("[0-9a-fA-F]{16}") || network.equals("0000000000000000")) {
            mNetworkId.setError(getString(R.string.invalid_network_id));
            return;
        }
        mNetworkId.setError(null);
        startForegroundService(new Intent(this, NetworkService.class)
                .putExtra(NetworkService.EXTRA_NETWORK, Long.parseUnsignedLong(network, 16)));
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private void addButton(LinearLayout layout, int title, Runnable action) {
        final Button button = new Button(this);
        button.setText(title);
        button.setOnClickListener(view -> action.run());
        layout.addView(button);
    }
}
