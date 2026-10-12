package org.auroraos.privexec.server;

import android.app.ActivityThread;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.os.UserHandle;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import moe.shizuku.api.BinderContainer;

/**
 * app_process entry: load the client UserService and hand its binder back to privexec.
 */
public final class UserServiceStarter {
    private static final String TAG = "AuroraPrivexec";
    private static final String EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER";
    private static final String USER_SERVICE_ARG_TOKEN = "shizuku:user-service-arg-token";
    private static final String AUTHORITY = "org.auroraos.privexec.shizuku";

    public static void main(String[] args) {
        if (Looper.getMainLooper() == null) {
            Looper.prepareMainLooper();
        }
        String token = null;
        String pkg = null;
        String cls = null;
        int uid = android.os.Process.myUid();
        for (String arg : args) {
            if (arg.startsWith("--token=")) {
                token = arg.substring(8);
            } else if (arg.startsWith("--package=")) {
                pkg = arg.substring(10);
            } else if (arg.startsWith("--class=")) {
                cls = arg.substring(8);
            } else if (arg.startsWith("--uid=")) {
                uid = Integer.parseInt(arg.substring(6));
            }
        }
        if (token == null || pkg == null || cls == null) {
            Log.e(TAG, "UserServiceStarter missing args");
            System.exit(1);
            return;
        }
        IBinder service;
        try {
            service = createService(pkg, cls, uid);
        } catch (Throwable t) {
            Log.e(TAG, "create UserService " + pkg + "/" + cls, t);
            System.exit(1);
            return;
        }
        Bundle extra = new Bundle();
        extra.putParcelable(EXTRA_BINDER, new BinderContainer(service));
        extra.putString(USER_SERVICE_ARG_TOKEN, token);
        Bundle reply = HiddenApis.callAuthority(AUTHORITY, "sendUserService", extra);
        if (reply == null) {
            Log.e(TAG, "sendUserService failed");
            System.exit(1);
            return;
        }
        Log.i(TAG, "UserService running " + pkg + "/" + cls);
        Looper.loop();
        System.exit(0);
    }

    private static IBinder createService(String pkg, String cls, int uid) throws Exception {
        ActivityThread thread = ActivityThread.systemMain();
        Context systemContext = thread.getSystemContext();
        int userId = uid / 100000;
        UserHandle userHandle = userHandleOf(userId);
        Method createAsUser = systemContext.getClass().getMethod(
                "createPackageContextAsUser", String.class, int.class, UserHandle.class);
        Context packageContext = (Context) createAsUser.invoke(
                systemContext,
                pkg,
                Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY,
                userHandle);
        Application application = makeApplication(thread, packageContext);
        ClassLoader cl = application.getClassLoader();
        Class<?> serviceClass = cl.loadClass(cls);
        IBinder service;
        try {
            Constructor<?> ctor = serviceClass.getConstructor(Context.class);
            service = (IBinder) ctor.newInstance(application);
        } catch (NoSuchMethodException e) {
            service = (IBinder) serviceClass.getDeclaredConstructor().newInstance();
        }
        return service;
    }

    private static UserHandle userHandleOf(int userId) throws Exception {
        try {
            Method of = UserHandle.class.getMethod("of", int.class);
            return (UserHandle) of.invoke(null, userId);
        } catch (NoSuchMethodException e) {
            Constructor<UserHandle> ctor = UserHandle.class.getDeclaredConstructor(int.class);
            ctor.setAccessible(true);
            return ctor.newInstance(userId);
        }
    }

    private static Application makeApplication(ActivityThread thread, Context packageContext)
            throws Exception {
        Field mPackageInfo = packageContext.getClass().getDeclaredField("mPackageInfo");
        mPackageInfo.setAccessible(true);
        Object loadedApk = mPackageInfo.get(packageContext);
        Method makeApplication = loadedApk.getClass().getDeclaredMethod(
                "makeApplication", boolean.class, Class.forName("android.app.Instrumentation"));
        Application application = (Application) makeApplication.invoke(loadedApk, true, null);
        Field mInitialApplication = thread.getClass().getDeclaredField("mInitialApplication");
        mInitialApplication.setAccessible(true);
        mInitialApplication.set(thread, application);
        return application;
    }
}
