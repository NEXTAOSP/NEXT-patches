package org.auroraos.privexec.server;

import android.app.ActivityThread;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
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
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import moe.shizuku.api.BinderContainer;
import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuApplication;
import moe.shizuku.server.IShizukuService;
import moe.shizuku.server.IShizukuServiceConnection;

/**
 * Shizuku-protocol server. Process name: aurora_privexec.
 *
 * Grants are SukiSU-style: only packages listed in Settings.Secure
 * {@link #SECURE_GRANTED} receive the binder. Ungranted apps never get
 * sendBinder, so Shizuku.pingBinder() stays false.
 *
 * Uid is 0 or 2000 depending on persist.sys.privexec.root_ok; SELinux is
 * always u:r:shell:s0. Package identity is "android". Do NOT call
 * Settings.Secure.getString() here — SettingsProvider throws
 * SecurityException and kills the oneshot. Read grants via
 * {@code settings get} (shell identity) instead.
 */
public class PrivexecService extends IShizukuService.Stub {
    private static final String TAG = "AuroraPrivexec";
    public static final int SERVER_VERSION = 13;
    public static final int FLAG_ALLOWED = 1 << 1;
    private static final int TRANSACTION_TRANSACT_REMOTE = 1;
    private static final String DESCRIPTOR = "moe.shizuku.server.IShizukuService";
    private static final String EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER";

    public static final String SECURE_GRANTED = "aurora_privexec_granted";
    /** Default-granted InstallerX. Seeded when the setting is unset; user can revoke. */
    public static final String DEFAULT_INSTALLERX_PKG = "com.rosan.installer.x.revived";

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
    private static final String USER_SERVICE_ARG_COMPONENT = "shizuku:user-service-arg-component";
    private static final String USER_SERVICE_ARG_PROCESS_NAME =
            "shizuku:user-service-arg-process-name";
    private static final String USER_SERVICE_ARG_NO_CREATE = "shizuku:user-service-arg-no-create";
    private static final String USER_SERVICE_ARG_VERSION_CODE =
            "shizuku:user-service-arg-version-code";
    private static final String USER_SERVICE_ARG_TOKEN = "shizuku:user-service-arg-token";

    public static volatile PrivexecService INSTANCE;

    private final Set<String> mGrantedPackages = new HashSet<>();
    private final Set<Integer> mAllowUids = new HashSet<>();
    private final ConcurrentHashMap<String, IShizukuServiceConnection> mUserConns =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, IBinder> mUserServices = new ConcurrentHashMap<>();
    private IShizukuApplication mLastApp;
    private Context mContext;
    private Handler mBg;
    private String mLastGrantedRaw = "";
    private int mSendAttempts;

    public static Set<String> loadGrantedPackages(Context ctx) {
        return parseGrantedRaw(readGrantedRaw());
    }

    /** Shell CLI — Settings.Secure.getString from uid 2000 + package android crashes. */
    static String readGrantedRaw() {
        Process p = null;
        try {
            p = new ProcessBuilder(
                    "/system/bin/settings", "get", "--user", "0", "secure", SECURE_GRANTED)
                    .redirectErrorStream(true)
                    .start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (sb.length() > 0) {
                        sb.append('\n');
                    }
                    sb.append(line);
                }
            }
            p.waitFor();
            String raw = sb.toString().trim();
            if (raw.isEmpty() || "null".equals(raw)) {
                return "";
            }
            return raw;
        } catch (Exception e) {
            Log.w(TAG, "read granted via settings", e);
            return "";
        } finally {
            if (p != null) {
                p.destroy();
            }
        }
    }

    static Set<String> parseGrantedRaw(String raw) {
        HashSet<String> out = new HashSet<>();
        // Unset / "null" from `settings get` → default-grant InstallerX.
        // Explicit "[]" means the user revoked every package, including InstallerX.
        if (raw == null || raw.isEmpty() || "null".equals(raw)) {
            out.add(DEFAULT_INSTALLERX_PKG);
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                Object v = arr.opt(i);
                if (v instanceof String) {
                    String pkg = ((String) v).trim();
                    if (!pkg.isEmpty()) {
                        out.add(pkg);
                    }
                } else if (v instanceof org.json.JSONObject) {
                    String pkg = ((org.json.JSONObject) v).optString("pkg", "").trim();
                    if (!pkg.isEmpty()) {
                        out.add(pkg);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "parse granted list", e);
        }
        return out;
    }

    public static boolean isUidGranted(Context ctx, int uid) {
        if (uid == 2000 || uid == 0) {
            return true;
        }
        PrivexecService inst = INSTANCE;
        if (inst != null) {
            return inst.isAllowlistedUid(uid);
        }
        if (ctx == null) {
            return false;
        }
        Set<String> granted = loadGrantedPackages(ctx);
        if (granted.isEmpty()) {
            return false;
        }
        String[] pkgs;
        try {
            pkgs = ctx.getPackageManager().getPackagesForUid(uid);
        } catch (Exception e) {
            return false;
        }
        if (pkgs == null) {
            return false;
        }
        for (String p : pkgs) {
            if (granted.contains(p)) {
                return true;
            }
        }
        return false;
    }

    private boolean isShellOrRoot(int uid) {
        return uid == 2000 || uid == 0;
    }

    private boolean isGrantedPackage(String pkg) {
        return pkg != null && mGrantedPackages.contains(pkg);
    }

    private boolean isAllowlistedUid(int uid) {
        if (mAllowUids.contains(uid)) {
            return true;
        }
        if (mContext == null) {
            return false;
        }
        String[] pkgs = mContext.getPackageManager().getPackagesForUid(uid);
        if (pkgs == null) {
            return false;
        }
        for (String p : pkgs) {
            if (isGrantedPackage(p)) {
                mAllowUids.add(uid);
                return true;
            }
        }
        return false;
    }

    private boolean isAllowedCaller() {
        int uid = Binder.getCallingUid();
        return isShellOrRoot(uid) || isAllowlistedUid(uid);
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
        if (!isAllowedCaller()) {
            return 0;
        }
        return SERVER_VERSION;
    }

    @Override
    public int getUid() {
        if (!isAllowedCaller()) {
            return -1;
        }
        return android.os.Process.myUid();
    }

    @Override
    public int checkPermission(String permission) {
        if (!isAllowedCaller()) {
            return PackageManager.PERMISSION_DENIED;
        }
        return PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public IRemoteProcess newProcess(String[] cmd, String[] env, String dir) {
        if (!isAllowedCaller()) {
            return null;
        }
        try {
            return new RemoteProcess(cmd, env, dir);
        } catch (Exception e) {
            Log.e(TAG, "newProcess", e);
            return null;
        }
    }

    @Override
    public String getSELinuxContext() {
        if (!isAllowedCaller()) {
            return "";
        }
        return SELinux.getContext();
    }

    @Override
    public String getSystemProperty(String name, String defaultValue) {
        if (!isAllowedCaller()) {
            return defaultValue;
        }
        return SystemProperties.get(name, defaultValue);
    }

    @Override
    public void setSystemProperty(String name, String value) {
        if (!isAllowedCaller()) {
            return;
        }
        SystemProperties.set(name, value);
    }

    @Override
    public int addUserService(IShizukuServiceConnection conn, Bundle args) {
        if (!isAllowedCaller()) {
            return 1;
        }
        if (args == null || conn == null) {
            return 1;
        }
        args.setClassLoader(getClass().getClassLoader());
        ComponentName cn = args.getParcelable(USER_SERVICE_ARG_COMPONENT);
        if (cn == null) {
            Log.w(TAG, "addUserService missing component");
            return 1;
        }
        int versionCode = args.getInt(USER_SERVICE_ARG_VERSION_CODE, 1);
        boolean noCreate = args.getBoolean(USER_SERVICE_ARG_NO_CREATE, false);
        String processSuffix = args.getString(USER_SERVICE_ARG_PROCESS_NAME);
        if (processSuffix == null || processSuffix.isEmpty()) {
            processSuffix = "user_service";
        }
        String key = cn.getPackageName() + ":" + cn.getClassName();
        IBinder existing = mUserServices.get(key);
        if (existing != null && existing.pingBinder()) {
            mUserConns.put(key, conn);
            try {
                conn.connected(existing);
            } catch (RemoteException ignored) {
            }
            return Math.max(versionCode, 1);
        }
        if (noCreate) {
            return -1;
        }
        String token = UUID.randomUUID().toString();
        mUserConns.put(token, conn);
        mUserConns.put(key, conn);
        int callingUid = Binder.getCallingUid();
        String apk;
        try {
            apk = mContext.getPackageManager()
                    .getApplicationInfo("org.auroraos.privexec", 0).sourceDir;
        } catch (Exception e) {
            apk = "/system/app/AuroraPrivexec/AuroraPrivexec.apk";
        }
        String cmd = "(CLASSPATH='" + apk + "' /system/bin/app_process /system/bin "
                + "--nice-name='" + cn.getPackageName() + ":" + processSuffix + "' "
                + "org.auroraos.privexec.server.UserServiceStarter "
                + "--token='" + token + "' --package='" + cn.getPackageName() + "' "
                + "--class='" + cn.getClassName() + "' --uid=" + callingUid + ")&";
        try {
            new ProcessBuilder("/system/bin/sh", "-c", cmd).start();
            Log.i(TAG, "spawn UserService " + cn);
        } catch (Exception e) {
            Log.e(TAG, "spawn UserService", e);
            return 1;
        }
        return Math.max(versionCode, 1);
    }

    @Override
    public int removeUserService(IShizukuServiceConnection conn, Bundle args) {
        return 1;
    }

    public void onUserServiceBinder(String token, IBinder binder) {
        if (binder == null) {
            return;
        }
        IShizukuServiceConnection conn = token != null ? mUserConns.get(token) : null;
        if (conn == null) {
            for (IShizukuServiceConnection c : mUserConns.values()) {
                conn = c;
                break;
            }
        }
        if (conn != null) {
            try {
                conn.connected(binder);
            } catch (RemoteException e) {
                Log.w(TAG, "user service connected", e);
            }
        }
        mUserServices.put(token != null ? token : "last", binder);
        Log.i(TAG, "UserService binder token=" + token);
    }

    @Override
    public void requestPermission(int requestCode) {
        int uid = Binder.getCallingUid();
        boolean allowed = isAllowlistedUid(uid) || isShellOrRoot(uid);
        if (mLastApp != null) {
            Bundle data = new Bundle();
            data.putBoolean(REQUEST_PERMISSION_REPLY_ALLOWED, allowed);
            try {
                mLastApp.dispatchRequestPermissionResult(requestCode, data);
            } catch (RemoteException ignored) {
            }
        }
    }

    @Override
    public boolean checkSelfPermission() {
        return isAllowedCaller();
    }

    @Override
    public boolean shouldShowRequestPermissionRationale() {
        return false;
    }

    @Override
    public void attachApplication(IShizukuApplication application, Bundle args) {
        String pkg = args != null ? args.getString(ATTACH_APPLICATION_PACKAGE_NAME) : null;
        mLastApp = application;
        int uid = Binder.getCallingUid();
        boolean granted = isGrantedPackage(pkg) || isAllowlistedUid(uid);
        if (granted) {
            mAllowUids.add(uid);
        }
        Bundle reply = new Bundle();
        reply.putInt(BIND_APPLICATION_SERVER_VERSION, SERVER_VERSION);
        reply.putInt(BIND_APPLICATION_SERVER_PATCH_VERSION, 5);
        reply.putInt(BIND_APPLICATION_SERVER_UID, android.os.Process.myUid());
        reply.putString(BIND_APPLICATION_SERVER_SECONTEXT, SELinux.getContext());
        reply.putBoolean(BIND_APPLICATION_PERMISSION_GRANTED, granted);
        reply.putBoolean(BIND_APPLICATION_SHOULD_SHOW_REQUEST_PERMISSION_RATIONALE, false);
        try {
            application.bindApplication(reply);
        } catch (RemoteException e) {
            Log.w(TAG, "bindApplication", e);
        }
        Log.i(TAG, "attachApplication pkg=" + pkg + " uid=" + uid + " granted=" + granted);
    }

    @Override
    public void exit() {
        System.exit(0);
    }

    @Override
    public void attachUserService(IBinder binder, Bundle options) {
        String token = options != null ? options.getString(USER_SERVICE_ARG_TOKEN) : null;
        onUserServiceBinder(token, binder);
    }

    @Override
    public void dispatchPackageChanged(Intent intent) {
    }

    @Override
    public boolean isHidden(int uid) {
        return !isAllowlistedUid(uid) && !isShellOrRoot(uid);
    }

    @Override
    public void dispatchPermissionConfirmationResult(int requestUid, int requestPid,
            int requestCode, Bundle data) {
    }

    @Override
    public int getFlagsForUid(int uid, int mask) {
        if (isAllowlistedUid(uid) || isShellOrRoot(uid)) {
            return FLAG_ALLOWED & mask;
        }
        return 0;
    }

    @Override
    public void updateFlagsForUid(int uid, int mask, int value) {
        // Grants are manager-only; ignore in-app flag writes.
    }

    private void reloadGrantsLocked() {
        mGrantedPackages.clear();
        mAllowUids.clear();
        try {
            mGrantedPackages.addAll(parseGrantedRaw(readGrantedRaw()));
        } catch (Throwable t) {
            Log.w(TAG, "reload grants", t);
            return;
        }
        if (mContext == null) {
            return;
        }
        PackageManager pm = mContext.getPackageManager();
        for (String pkg : mGrantedPackages) {
            try {
                int uid = pm.getPackageUid(pkg, 0);
                mAllowUids.add(uid);
            } catch (Exception ignored) {
            }
        }
        Log.i(TAG, "granted packages=" + mGrantedPackages);
    }

    private void scheduleSendBinderRetries() {
        if (mBg == null) {
            return;
        }
        mSendAttempts = 0;
        mLastGrantedRaw = "";
        mBg.removeCallbacksAndMessages(null);
        mBg.post(mGrantTick);
    }

    private final Runnable mGrantTick = new Runnable() {
        @Override
        public void run() {
            if (mBg == null) {
                return;
            }
            try {
                if (!"1".equals(SystemProperties.get("persist.sys.privexec.pause", "0"))) {
                    String raw = readGrantedRaw();
                    boolean changed = !raw.equals(mLastGrantedRaw);
                    reloadGrantsLocked();
                    if (changed || mSendAttempts < 120) {
                        if (changed) {
                            mSendAttempts = 0;
                        }
                        mLastGrantedRaw = raw;
                        mSendAttempts++;
                        for (String pkg : new ArrayList<>(mGrantedPackages)) {
                            sendBinderToPackage(pkg);
                        }
                        Log.i(TAG, "sendBinder tick attempt=" + mSendAttempts
                                + " pkgs=" + mGrantedPackages.size());
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "grant tick", t);
            }
            mBg.postDelayed(this, 5_000L);
        }
    };

    private void sendBinderToPackage(String pkg) {
        String[] authorities = new String[] {
                pkg + ".shizuku",
                pkg + ".privexec",
        };
        Bundle extras = new Bundle();
        extras.putParcelable(EXTRA_BINDER, new BinderContainer(asBinder()));
        extras.putParcelable("org.auroraos.privexec.intent.extra.BINDER",
                new BinderContainer(asBinder()));
        for (String auth : authorities) {
            Bundle result = HiddenApis.callAuthority(auth, "sendBinder", extras);
            Log.i(TAG, "sendBinder " + auth + " result=" + (result != null));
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
        INSTANCE = service;
        service.mContext = ctx;
        HandlerThread ht = new HandlerThread("plasma-privexec-send");
        ht.start();
        service.mBg = new Handler(ht.getLooper());
        try {
            ctx.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(SECURE_GRANTED),
                    false,
                    new ContentObserver(service.mBg) {
                        @Override
                        public void onChange(boolean selfChange) {
                            service.scheduleSendBinderRetries();
                        }
                    },
                    UserHandle.USER_ALL);
        } catch (Throwable t) {
            Log.w(TAG, "grant observer", t);
        }
        try {
            service.scheduleSendBinderRetries();
        } catch (Throwable t) {
            Log.e(TAG, "grant schedule", t);
        }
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
        Log.i(TAG, "aurora_privexec running uid=" + android.os.Process.myUid());
        Looper.loop();
    }
}
