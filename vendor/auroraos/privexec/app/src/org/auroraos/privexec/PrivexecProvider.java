package org.auroraos.privexec;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;

import org.auroraos.privexec.server.PrivexecService;

import moe.shizuku.api.BinderContainer;

/** Receives UserService binders. getBinder is grant-gated. */
public class PrivexecProvider extends ContentProvider {
    private static final String EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER";
    private static final String USER_SERVICE_ARG_TOKEN = "shizuku:user-service-arg-token";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (extras != null) {
            extras.setClassLoader(BinderContainer.class.getClassLoader());
        }
        int uid = Binder.getCallingUid();
        if ("sendUserService".equals(method) && extras != null) {
            if (uid != 2000 && uid != 0) {
                return new Bundle();
            }
            BinderContainer c = extras.getParcelable(EXTRA_BINDER);
            String token = extras.getString(USER_SERVICE_ARG_TOKEN);
            IBinder user = c != null ? c.binder : null;
            if (PrivexecService.INSTANCE != null) {
                PrivexecService.INSTANCE.onUserServiceBinder(token, user);
                Bundle reply = new Bundle();
                reply.putParcelable(EXTRA_BINDER,
                        new BinderContainer(PrivexecService.INSTANCE.asBinder()));
                return reply;
            }
            return new Bundle();
        }
        if ("sendBinder".equals(method)) {
            return new Bundle();
        }
        if ("getBinder".equals(method)) {
            Bundle reply = new Bundle();
            if (PrivexecService.INSTANCE != null
                    && PrivexecService.isUidGranted(getContext(), uid)) {
                reply.putParcelable(EXTRA_BINDER,
                        new BinderContainer(PrivexecService.INSTANCE.asBinder()));
            }
            return reply;
        }
        return null;
    }

    @Override
    public Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String sel, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String sel, String[] args) {
        return 0;
    }
}
