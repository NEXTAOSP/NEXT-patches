package org.plasmaos.privexec;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;

/** Receives the shell binder for the hidden manager process (optional). */
public class PrivexecProvider extends ContentProvider {
    private static IBinder sBinder;

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if ("sendBinder".equals(method) && extras != null) {
            extras.setClassLoader(getContext().getClassLoader());
            android.os.Parcelable p = extras.getParcelable("org.plasmaos.privexec.intent.extra.BINDER");
            if (p == null) {
                p = extras.getParcelable("moe.shizuku.privileged.api.intent.extra.BINDER");
            }
            return new Bundle();
        }
        if ("getBinder".equals(method)) {
            return new Bundle();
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
