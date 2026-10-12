package org.auroraos.privexec.server;

import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Hidden AMS / IContentProvider helpers (same path official Shizuku uses). */
final class HiddenApis {
    private static final String TAG = "AuroraPrivexec";

    private HiddenApis() {}

    static Object getActivityManager() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "activity");
        Class<?> stub = Class.forName("android.app.IActivityManager$Stub");
        return stub.getMethod("asInterface", IBinder.class).invoke(null, b);
    }

    static Object getContentProviderExternal(String name, int userId) throws Exception {
        Object am = getActivityManager();
        Exception last = null;
        for (Method m : am.getClass().getMethods()) {
            if (!"getContentProviderExternal".equals(m.getName())) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            try {
                if (p.length == 4) {
                    return m.invoke(am, name, userId, null, name);
                }
                if (p.length == 3) {
                    return m.invoke(am, name, userId, null);
                }
            } catch (Exception e) {
                last = e;
            }
        }
        if (last != null) {
            throw last;
        }
        throw new NoSuchMethodException("getContentProviderExternal");
    }

    static void removeContentProviderExternal(String name) {
        try {
            Object am = getActivityManager();
            for (Method m : am.getClass().getMethods()) {
                if ("removeContentProviderExternal".equals(m.getName())
                        && m.getParameterTypes().length >= 1) {
                    Class<?>[] p = m.getParameterTypes();
                    if (p.length == 2) {
                        m.invoke(am, name, null);
                    } else if (p.length == 1) {
                        m.invoke(am, name);
                    }
                    return;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "removeContentProviderExternal", t);
        }
    }

    static Object providerFromHolder(Object holder) throws Exception {
        if (holder == null) {
            return null;
        }
        for (String field : new String[] {"provider", "mProvider"}) {
            try {
                Field f = holder.getClass().getField(field);
                return f.get(holder);
            } catch (NoSuchFieldException ignored) {
            }
        }
        for (Field f : holder.getClass().getFields()) {
            if (f.getType().getName().contains("IContentProvider")) {
                return f.get(holder);
            }
        }
        throw new IllegalStateException("no provider on " + holder.getClass());
    }

    static Bundle callProvider(Object provider, String authority, String method, Bundle extras)
            throws Exception {
        extras.setClassLoader(HiddenApis.class.getClassLoader());
        Exception last = null;
        for (Method m : provider.getClass().getMethods()) {
            if (!"call".equals(m.getName())) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            try {
                if (p.length == 5 && p[0].getName().equals("android.content.AttributionSource")) {
                    Object source = attributionSource(android.os.Process.myUid(), "com.android.shell");
                    return (Bundle) m.invoke(provider, source, authority, method, null, extras);
                }
                if (p.length == 5 && p[0] == String.class) {
                    return (Bundle) m.invoke(provider, "com.android.shell", authority, method, null, extras);
                }
                if (p.length == 6 && p[0] == String.class) {
                    return (Bundle) m.invoke(provider, "com.android.shell", null, authority, method, null, extras);
                }
                if (p.length == 4 && p[0] == String.class) {
                    return (Bundle) m.invoke(provider, authority, method, null, extras);
                }
                if (p.length == 3) {
                    return (Bundle) m.invoke(provider, method, null, extras);
                }
            } catch (Exception e) {
                last = e;
            }
        }
        if (last != null) {
            throw last;
        }
        throw new NoSuchMethodException("IContentProvider.call");
    }

    private static Object attributionSource(int uid, String pkg) throws Exception {
        Class<?> builderCl = Class.forName("android.content.AttributionSource$Builder");
        Constructor<?> ctor = builderCl.getConstructor(int.class);
        Object builder = ctor.newInstance(uid);
        builderCl.getMethod("setPackageName", String.class).invoke(builder, pkg);
        return builderCl.getMethod("build").invoke(builder);
    }

    static Bundle callAuthority(String authority, String method, Bundle extras) {
        Object holder = null;
        try {
            holder = getContentProviderExternal(authority, 0);
            Object provider = providerFromHolder(holder);
            if (provider == null) {
                Log.w(TAG, "provider null " + authority);
                return null;
            }
            return callProvider(provider, authority, method, extras);
        } catch (Throwable t) {
            Log.w(TAG, "call " + authority + " " + method, t);
            return null;
        } finally {
            removeContentProviderExternal(authority);
        }
    }
}
