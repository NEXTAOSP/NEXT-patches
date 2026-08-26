package org.plasmaos.privexec.server;

import android.app.ActivityThread;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SELinux;
import android.os.SystemProperties;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import moe.shizuku.api.BinderContainer;
import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuApplication;
import moe.shizuku.server.IShizukuService;
import moe.shizuku.server.IShizukuServiceConnection;

/**
 * Shell-uid Shizuku-protocol server. Process name: plasma_privexec.
 */
public class PrivexecService extends IShizukuService.Stub {
    private static final String TAG = "PlasmaPrivexec";
    public static final int SERVER_VERSION = 13;
    public static final int FLAG_ALLOWED = 1 << 1;
    private static final int TRANSACTION_TRANSACT_REMOTE = 1;
    private static final String DESCRIPTOR = "moe.shizuku.server.IShizukuService";
    private static final String EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER";
    private static final String EXTRA_BINDER_PLASMA = "org.plasmaos.privexec.intent.extra.BINDER";
    private static final String ALLOW_FILE = "/system_ext/etc/plasma_privexec_allow.txt";

    private static final String BIND_APPLICATION_SERVER_VERSION = "shizuku:attach-reply-version";
    private static final String BIND_APPLICATION_SERVER_PATCH_VERSION =
            "shizuku:attach-reply-patch-version";
    private static final String BIND_APPLICATION_SERVER_UID = "shizuku:attach-reply-uid";
    private static final String BIND_APPLICATION_SERVER_SECONTEXT = "shizuku:attach-reply-secontext";
    private static final String BIND_APPLICATION_PERMISSION_GRANTED =
            "shizuku:attach-reply-permission-granted";
    private static final String BIND_APPLICATION_SHOULD_SHOW_REQUEST_PERMISSION_RATIONALE =
            "shizuku:attach-reply-should-show-request-permission-rationale";
    private static final String ATTACH_APPLICATION_PACKAGE_NAME = "shizuku:attach-package-name";
    private static final String REQUEST_PERMISSION_REPLY_ALLOWED =
            "shizuku:request-permission-reply-allowed";

    private final Set<String> mAllowPackages = new HashSet<>();
    private final Set<Integer> mAllowUids = new HashSet<>();
    private IShizukuApplication mLastApp;
    private Context mContext;
    private Handler mBg;

    public PrivexecService() {
        mAllowPackages.addAll(Arrays.asList(
                "com.rosan.installer.x.revived",
                "com.rosan.installer.x",
                "com.rosan.installer"));
        File f = new File(ALLOW_FILE);
        if (f.isFile()) {
            try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                String line;
                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) {
                        mAllowPackages.add(line);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "read allow list", e);
            }
        }
    }

    private boolean isAllowedCaller() {
        int uid = Binder.getCallingUid();
        if (mAllowUids.contains(uid)) {
            return true;
        }
        // First attachApplication records uid.
        return uid == 2000 || uid == 0;
    }

    private boolean isPregranted(String pkg) {
        return pkg != null && mAllowPackages.contains(pkg);
    }

    @Override
    public boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (code == TRANSACTION_TRANSACT_REMOTE) {
            data.enforceInterface(DESCRIPTOR);
            IBinder target = data.readStrongBinder();
            int targetCode = data.readInt();
            int targetFlags = data.readInt();
            if (!isAllowedCaller()) {
                return false;
            }
            Parcel newData = Parcel.obtain();
            try {
                newData.appendFrom(data, data.dataPosition(), data.dataAvail());
                long id = Binder.clearCallingIdentity();
                try {
                    target.transact(targetCode, newData, reply, targetFlags);
                } finally {
                    Binder.restoreCallingIdentity(id);
                }
            } finally {
                newData.recycle();
            }
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }

    @Override
    public int getVersion() {
        return SERVER_VERSION;
    }

    @Override
    public int getUid() {
        return android.os.Process.myUid();
    }

    @Override
    public int checkPermission(String permission) {
        return 0; // PERMISSION_GRANTED as shell
    }

    @Override
    public IRemoteProcess newProcess(String[] cmd, String[] env, String dir) {
        try {
            return new RemoteProcess(cmd, env, dir);
        } catch (Exception e) {
            Log.e(TAG, "newProcess", e);
            return null;
        }
    }

    @Override
    public String getSELinuxContext() {
        return SELinux.getContext();
    }

    @Override
    public String getSystemProperty(String name, String defaultValue) {
        return SystemProperties.get(name, defaultValue);
    }

    @Override
    public void setSystemProperty(String name, String value) {
        SystemProperties.set(name, value);
    }

    @Override
    public int addUserService(IShizukuServiceConnection conn, Bundle args) {
        return 1;
    }

    @Override
    public int removeUserService(IShizukuServiceConnection conn, Bundle args) {
        return 1;
    }

    @Override
    public void requestPermission(int requestCode) {
        if (mLastApp != null) {
            Bundle data = new Bundle();
            data.putBoolean(REQUEST_PERMISSION_REPLY_ALLOWED, true);
            try {
                mLastApp.dispatchRequestPermissionResult(requestCode, data);
            } catch (RemoteException ignored) {
            }
        }
    }

    @Override
    public boolean checkSelfPermission() {
        return mAllowUids.contains(Binder.getCallingUid()) || isAllowedCaller();
    }

    @Override
    public boolean shouldShowRequestPermissionRationale() {
        return false;
    }

    @Override
    public void attachApplication(IShizukuApplication application, Bundle args) {
        String pkg = args != null ? args.getString(ATTACH_APPLICATION_PACKAGE_NAME) : null;
        mLastApp = application;
        boolean granted = isPregranted(pkg);
        if (granted) {
            mAllowUids.add(Binder.getCallingUid());
        }
        Bundle reply = new Bundle();
        reply.putInt(BIND_APPLICATION_SERVER_VERSION, SERVER_VERSION);
        reply.putInt(BIND_APPLICATION_SERVER_PATCH_VERSION, 6);
        reply.putInt(BIND_APPLICATION_SERVER_UID, android.os.Process.myUid());
        reply.putString(BIND_APPLICATION_SERVER_SECONTEXT, SELinux.getContext());
        reply.putBoolean(BIND_APPLICATION_PERMISSION_GRANTED, granted);
        reply.putBoolean(BIND_APPLICATION_SHOULD_SHOW_REQUEST_PERMISSION_RATIONALE, false);
        try {
            application.bindApplication(reply);
        } catch (RemoteException e) {
            Log.w(TAG, "bindApplication", e);
        }
        Log.i(TAG, "attachApplication pkg=" + pkg + " granted=" + granted);
    }

    @Override
    public void exit() {
        System.exit(0);
    }

    @Override
    public void attachUserService(IBinder binder, Bundle options) {
    }

    @Override
    public void dispatchPackageChanged(Intent intent) {
    }

    @Override
    public boolean isHidden(int uid) {
        return false;
    }

    @Override
    public void dispatchPermissionConfirmationResult(int requestUid, int requestPid,
            int requestCode, Bundle data) {
    }

    @Override
    public int getFlagsForUid(int uid, int mask) {
        if (mAllowUids.contains(uid)) {
            return FLAG_ALLOWED & mask;
        }
        return 0;
    }

    @Override
    public void updateFlagsForUid(int uid, int mask, int value) {
        if ((value & FLAG_ALLOWED) != 0) {
            mAllowUids.add(uid);
        } else if ((mask & FLAG_ALLOWED) != 0) {
            mAllowUids.remove(uid);
        }
    }

    private void scheduleSendBinderRetries() {
        if (mBg == null || mContext == null) {
            return;
        }
        mBg.removeCallbacksAndMessages(null);
        for (int i = 0; i < 12; i++) {
            final int attempt = i;
            mBg.postDelayed(() -> {
                if ("1".equals(SystemProperties.get("persist.sys.privexec.pause", "0"))) {
                    return;
                }
                for (String pkg : new ArrayList<>(mAllowPackages)) {
                    sendBinderToPackage(mContext, pkg);
                }
                Log.d(TAG, "sendBinder retry " + attempt);
            }, attempt * 15_000L);
        }
    }

    private void sendBinderToPackage(Context ctx, String pkg) {
        String[] authorities = new String[] {
                pkg + ".shizuku",
                pkg + ".privexec",
        };
        Bundle extras = new Bundle();
        BinderContainer c = new BinderContainer(asBinder());
        extras.putParcelable(EXTRA_BINDER, c);
        extras.putParcelable(EXTRA_BINDER_PLASMA, c);
        for (String auth : authorities) {
            try {
                Bundle result = ctx.getContentResolver().call(
                        Uri.parse("content://" + auth), "sendBinder", null, extras);
                Log.i(TAG, "sendBinder " + auth + " result=" + (result != null));
            } catch (Exception e) {
                Log.d(TAG, "sendBinder skip " + auth + ": " + e.getMessage());
            }
        }
    }

    public static void main(String[] args) {
        if (Looper.getMainLooper() == null) {
            Looper.prepareMainLooper();
        }
        try {
            ActivityThread.systemMain();
        } catch (Throwable t) {
            Log.w(TAG, "systemMain", t);
        }
        Context ctx;
        try {
            ctx = ActivityThread.currentActivityThread().getSystemContext();
        } catch (Throwable t) {
            Log.e(TAG, "no system context", t);
            System.exit(1);
            return;
        }
        PrivexecService service = new PrivexecService();
        service.mContext = ctx;
        HandlerThread ht = new HandlerThread("plasma-privexec-send");
        ht.start();
        service.mBg = new Handler(ht.getLooper());
        service.scheduleSendBinderRetries();
        try {
            IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
            filter.addDataScheme("package");
            ctx.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    service.scheduleSendBinderRetries();
                }
            }, filter);
        } catch (Throwable t) {
            Log.w(TAG, "package receiver", t);
        }
        Log.i(TAG, "plasma_privexec running uid=" + android.os.Process.myUid());
        Looper.loop();
    }
}
