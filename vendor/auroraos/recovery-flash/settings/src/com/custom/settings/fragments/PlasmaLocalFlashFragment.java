package com.custom.settings.fragments;

import android.app.ProgressDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.RecoverySystem;
import android.os.SELinux;
import android.os.StatFs;
import android.os.SystemProperties;
import android.os.UserManager;
import android.provider.OpenableColumns;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.DecimalFormat;
import java.util.Enumeration;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Pick a zip while CE keys are available, uncrypt it, reboot recovery. */
@SearchIndexable
public class PlasmaLocalFlashFragment extends SettingsPreferenceFragment
        implements Preference.OnPreferenceClickListener {

    private static final String TAG = "PlasmaLocalFlash";
    private static final String KEY_PICK = "aurora_local_flash_pick";
    private static final String PROP_RECOVERY_UPDATE = "persist.sys.recovery_update";
    private static final File STAGED_ZIP = new File("/data/ota_package/aurora_pending.zip");
    private static final int REQUEST_PICK = 7201;
    private static final long MIN_FREE_PAD = 64L * 1024L * 1024L;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    @Nullable private ProgressDialog mProgress;
    private boolean mRunning;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.aurora_local_flash, rootKey);
        Preference pick = findPreference(KEY_PICK);
        if (pick != null) {
            pick.setOnPreferenceClickListener(this);
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    @Override
    public boolean onPreferenceClick(Preference preference) {
        if (!KEY_PICK.equals(preference.getKey())) {
            return false;
        }
        if (mRunning) {
            Toast.makeText(getContext(), R.string.aurora_local_flash_error_busy, Toast.LENGTH_SHORT)
                    .show();
            return true;
        }
        UserManager um = getContext().getSystemService(UserManager.class);
        if (um != null && um.hasUserRestriction(UserManager.DISALLOW_FACTORY_RESET)) {
            Toast.makeText(getContext(), R.string.aurora_local_flash_disabled_by_admin,
                    Toast.LENGTH_LONG).show();
            return true;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/zip",
                "application/x-zip-compressed",
                "application/octet-stream",
        });
        startActivityForResult(intent, REQUEST_PICK);
        return true;
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PICK || data == null || data.getData() == null) {
            return;
        }
        if (getActivity() == null || resultCode != android.app.Activity.RESULT_OK) {
            return;
        }
        Uri uri = data.getData();
        try {
            getContext().getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
        }
        String name = queryDisplayName(uri);
        final long size = Math.max(0, querySize(uri));
        String sizeLabel = formatSize(size);
        new AlertDialog.Builder(getContext())
                .setTitle(R.string.aurora_local_flash_confirm_title)
                .setMessage(getString(R.string.aurora_local_flash_confirm_message, name, sizeLabel))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.aurora_local_flash_confirm,
                        (d, w) -> startFlash(uri, size))
                .show();
    }

    private void startFlash(Uri uri, long expectedSize) {
        if (mRunning) {
            return;
        }
        mRunning = true;
        showProgress(getString(R.string.aurora_local_flash_progress_copy, 0));
        mExecutor.execute(() -> runFlash(uri, expectedSize));
    }

    private void runFlash(Uri uri, long expectedSize) {
        Context app = getContext();
        if (app == null) {
            mRunning = false;
            return;
        }
        app = app.getApplicationContext();
        PowerManager pm = app.getSystemService(PowerManager.class);
        PowerManager.WakeLock wl = pm != null
                ? pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG + ":flash")
                : null;
        if (wl != null) {
            wl.acquire(30 * 60 * 1000L);
        }
        try {
            File dir = STAGED_ZIP.getParentFile();
            if (dir != null && !dir.exists() && !dir.mkdirs()) {
                fail(R.string.aurora_local_flash_error_open);
                return;
            }
            long size = expectedSize > 0 ? expectedSize : 1;
            try (ParcelFileDescriptor pfd =
                         app.getContentResolver().openFileDescriptor(uri, "r")) {
                if (pfd != null && pfd.getStatSize() > 0) {
                    size = pfd.getStatSize();
                }
            } catch (Exception ignored) {
            }
            if (!hasSpace(size)) {
                fail(R.string.aurora_local_flash_error_space);
                return;
            }
            copyToStaged(app, uri, size);
            if (!isFlashZip(STAGED_ZIP)) {
                //noinspection ResultOfMethodCallIgnored
                STAGED_ZIP.delete();
                fail(R.string.aurora_local_flash_error_zip);
                return;
            }
            try {
                SELinux.restorecon(STAGED_ZIP.getAbsolutePath());
            } catch (Throwable t) {
                Log.w(TAG, "restorecon", t);
            }
            if (!STAGED_ZIP.setReadable(true, false)) {
                Log.w(TAG, "chmod readable failed");
            }
            SystemProperties.set(PROP_RECOVERY_UPDATE, "true");
            final Context res = app;
            try {
                RecoverySystem.processPackage(app, STAGED_ZIP, progress ->
                        uiProgress(res.getString(R.string.aurora_local_flash_progress_uncrypt, progress)));
            } catch (IOException e) {
                Log.e(TAG, "uncrypt", e);
                fail(R.string.aurora_local_flash_error_uncrypt);
                return;
            }
            uiProgress(app.getString(R.string.aurora_local_flash_progress_reboot));
            try {
                RecoverySystem.installPackage(app, STAGED_ZIP, true);
                Log.i(TAG, "installPackage returned; waiting for reboot");
            } catch (IOException e) {
                Log.e(TAG, "installPackage", e);
                fail(R.string.aurora_local_flash_error_install);
            }
        } catch (IOException e) {
            Log.e(TAG, "copy", e);
            fail(R.string.aurora_local_flash_error_open);
        } catch (Exception e) {
            Log.e(TAG, "flash", e);
            fail(R.string.aurora_local_flash_error_open);
        } finally {
            if (wl != null && wl.isHeld()) {
                wl.release();
            }
        }
    }

    private void copyToStaged(Context app, Uri uri, long size) throws IOException {
        ContentResolver cr = app.getContentResolver();
        if (STAGED_ZIP.exists() && !STAGED_ZIP.delete()) {
            throw new IOException("cannot replace staged zip");
        }
        byte[] buf = new byte[256 * 1024];
        long copied = 0;
        int lastPct = -1;
        try (InputStream in = cr.openInputStream(uri);
             FileOutputStream out = new FileOutputStream(STAGED_ZIP)) {
            if (in == null) {
                throw new IOException("openInputStream");
            }
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                copied += n;
                int pct = size > 0 ? (int) Math.min(99, (copied * 100) / size) : 0;
                if (pct != lastPct) {
                    lastPct = pct;
                    uiProgress(app.getString(R.string.aurora_local_flash_progress_copy, pct));
                }
            }
            out.getFD().sync();
        }
    }

    private static boolean isFlashZip(File file) {
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry binary = zip.getEntry("META-INF/com/google/android/update-binary");
            ZipEntry script = zip.getEntry("META-INF/com/google/android/updater-script");
            ZipEntry payload = zip.getEntry("payload.bin");
            if (binary != null || script != null || payload != null) {
                return true;
            }
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                String name = en.nextElement().getName();
                if ("payload.bin".equals(name) || name.endsWith("/update-binary")) {
                    return true;
                }
            }
            return false;
        } catch (IOException e) {
            Log.e(TAG, "zip check", e);
            return false;
        }
    }

    private static boolean hasSpace(long size) {
        try {
            StatFs st = new StatFs("/data");
            return st.getAvailableBytes() > size + MIN_FREE_PAD;
        } catch (Exception e) {
            return true;
        }
    }

    private String queryDisplayName(Uri uri) {
        String fallback = uri.getLastPathSegment();
        if (fallback == null) {
            fallback = "package.zip";
        }
        try (Cursor c = getContext().getContentResolver().query(
                uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) {
                    return n;
                }
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private long querySize(Uri uri) {
        try (Cursor c = getContext().getContentResolver().query(
                uri, new String[] {OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) {
                return c.getLong(0);
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private static String formatSize(long size) {
        if (size <= 0) {
            return "?";
        }
        double mb = size / (1024.0 * 1024.0);
        if (mb >= 1024) {
            return String.format(Locale.US, "%.1f GB", mb / 1024.0);
        }
        return new DecimalFormat("#,##0.0").format(mb) + " MB";
    }

    private void showProgress(String msg) {
        if (getActivity() == null) {
            return;
        }
        getActivity().runOnUiThread(() -> {
            if (mProgress == null) {
                mProgress = new ProgressDialog(getContext());
                mProgress.setCancelable(false);
                mProgress.setTitle(R.string.aurora_local_flash_title);
            }
            mProgress.setMessage(msg);
            if (!mProgress.isShowing()) {
                mProgress.show();
            }
        });
    }

    private void uiProgress(String msg) {
        showProgress(msg);
    }

    private void fail(int resId) {
        mRunning = false;
        if (getActivity() == null) {
            return;
        }
        getActivity().runOnUiThread(() -> {
            if (mProgress != null && mProgress.isShowing()) {
                mProgress.dismiss();
            }
            mProgress = null;
            Toast.makeText(getContext(), resId, Toast.LENGTH_LONG).show();
        });
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mExecutor.shutdownNow();
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.aurora_local_flash);
}
