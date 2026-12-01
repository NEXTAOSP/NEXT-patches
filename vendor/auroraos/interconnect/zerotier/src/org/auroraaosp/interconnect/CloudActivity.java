// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.graphics.ImageDecoder;
import android.os.Bundle;
import android.os.IBinder;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.ReaderException;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URL;
import java.security.GeneralSecurityException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.Executors;

public final class CloudActivity extends InterconnectActivity {
    private static final int CERTIFICATE = 1;
    private static final int UPLOAD = 2;
    private static final int SAVE = 3;
    private static final int PAIR = 4;
    private static final int PAIR_QR = 5;
    private static final int CAPTURE_QR = 6;
    private static final int UPLOAD_MEDIA = 7;
    private static final int UPLOAD_WALLPAPER = 8;
    private static final int DISCOVER_VAULT = 9;
    private static final int DIRECTORY_WRITE = 10;
    private static final int SCAN_QR = 11;
    private static final int CAPTURE_PERMISSION = 12;
    private static final String CAPTURE_STATE = "pairingCapture";
    private static final int TEXT = InputType.TYPE_CLASS_TEXT;
    private static final int SECRET = TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    private final java.util.concurrent.ExecutorService mWorker = Executors.newSingleThreadExecutor();
    private final ArrayList<Button> mButtons = new ArrayList<>();
    private EditText mEndpoint;
    private EditText mToken;
    private EditText mRecoveryKey;
    private EditText mFingerprint;
    private Switch mUseZeroTier;
    private TextView mStatus;
    private VaultPairingStore mPairings;
    private VaultPairingStore mDirectories;
    private VaultPairingStore mDirectoryWrites;
    private Uri mCertificate;
    private X509Certificate mPairedCertificate;
    private CloudHttpsTransport.DirectoryRoute mDirectoryRoute;
    private File mStagedRestore;
    private boolean mBusy;
    private File mCameraCapture;
    private File mPendingCameraResult;
    private NetworkService.LocalBinder mNetworkService;
    private boolean mNetworkBound;
    private final Runnable mDirectoryChanged = () -> {
        if (mNetworkService == null) return;
        mDirectoryRoute = mNetworkService.routeFor(mPairedCertificate);
        if (mDirectoryRoute != null && !mBusy && mUseZeroTier.isChecked()) {
            mStatus.setText(getString(R.string.cloud_vault_found,
                    mDirectoryRoute.address(), mDirectoryRoute.port()));
        } else if (!mBusy && mUseZeroTier.isChecked()) {
            mStatus.setText(mNetworkService.directoryStatus());
        }
    };
    private final ServiceConnection mNetworkConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName component, IBinder binder) {
            mNetworkService = (NetworkService.LocalBinder) binder;
            mNetworkService.observeDirectory(mDirectoryChanged);
        }

        @Override
        public void onServiceDisconnected(ComponentName component) {
            mNetworkService = null;
            mDirectoryRoute = null;
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            final String name = state.getString(CAPTURE_STATE);
            if (name != null && name.matches("pair-[0-9]+[.]jpg")) {
                mCameraCapture = new File(captureDirectory(), name);
            }
        }
        final LinearLayout content = column();
        setTitle(R.string.cloud_title);
        final LinearLayout connection = section(content, R.string.ui_connection);
        mEndpoint = field(connection, R.string.cloud_endpoint, TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        mToken = field(connection, R.string.cloud_token, SECRET);
        mRecoveryKey = field(connection, R.string.cloud_key, SECRET);
        mFingerprint = field(connection, R.string.cloud_fingerprint, TEXT);
        mUseZeroTier = new Switch(this);
        mUseZeroTier.setText(R.string.cloud_use_zerotier);
        mUseZeroTier.setChecked(true);
        connection.addView(mUseZeroTier);
        mStatus = new TextView(this);
        statusText(mStatus);
        mStatus.setTextIsSelectable(true);
        connection.addView(mStatus);
        final LinearLayout pair = section(content, R.string.ui_pair);
        button(pair, R.string.cloud_pair, () -> openDocument(PAIR));
        button(pair, R.string.cloud_scan_qr, () ->
                startActivityForResult(new Intent(this, PairingScannerActivity.class), SCAN_QR));
        button(pair, R.string.cloud_capture_qr, this::captureQr);
        button(pair, R.string.cloud_pair_qr, () -> openDocument(PAIR_QR));
        button(pair, R.string.cloud_certificate, () -> openDocument(CERTIFICATE));
        final LinearLayout devices = section(content, R.string.ui_devices);
        button(devices, R.string.cloud_pair_directory, () -> openDocument(DISCOVER_VAULT));
        button(devices, R.string.cloud_find_vault, () -> discoverVault(true));
        button(devices, R.string.cloud_forget_directory, this::confirmForgetDirectory);
        button(devices, R.string.cloud_pair_directory_write, () -> openDocument(DIRECTORY_WRITE));
        button(devices, R.string.cloud_register_device, this::registerThisDevice);
        button(devices, R.string.cloud_browse_devices, this::browseDevices);
        button(devices, R.string.cloud_forget_directory_write, this::confirmForgetDirectoryWrite);
        final LinearLayout backup = section(content, R.string.ui_backup);
        button(backup, R.string.cloud_upload, () -> {
            if (mCertificate == null && mPairedCertificate == null) {
                mStatus.setText(R.string.cloud_missing_certificate);
                return;
            }
            openDocument(UPLOAD);
        });
        button(backup, R.string.cloud_backup_media, () -> openDocument(UPLOAD_MEDIA));
        button(backup, R.string.cloud_backup_current_wallpaper, this::backupCurrentWallpaper);
        button(backup, R.string.cloud_backup_wallpaper, () -> openDocument(UPLOAD_WALLPAPER));
        button(backup, R.string.cloud_backup_settings, this::backupSettings);
        button(backup, R.string.cloud_backup_apps, this::chooseApplicationBackups);
        final LinearLayout restore = section(content, R.string.ui_restore);
        button(restore, R.string.cloud_browse, this::browse);
        final TextView restoreHint = new TextView(this);
        restoreHint.setText(R.string.cloud_restore_resume_hint);
        statusText(restoreHint);
        restore.addView(restoreHint);
        button(restore, R.string.cloud_clear_downloads, this::confirmClearDownloads);
        button(restore, R.string.transfer_title, this::openTransfers);
        button(pair, R.string.cloud_forget_pairing, this::confirmForgetPairing);
        showPage(content);
        mPairings = new VaultPairingStore(this);
        mDirectories = new VaultPairingStore(this, VaultPairingStore.Kind.DIRECTORY);
        mDirectoryWrites = new VaultPairingStore(this, VaultPairingStore.Kind.DIRECTORY_WRITE);
        runJob(() -> {
            final byte[] saved = mPairings.read();
            if (saved == null) return () -> mStatus.setText("");
            final CloudPairing pairing = CloudPairing.parse(saved, "vault");
            return () -> applyPairing(pairing);
        });
    }

    private EditText field(LinearLayout parent, int hint, int type) {
        final EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(type | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHint(hint);
        field.setSaveEnabled(false);
        parent.addView(field);
        return field;
    }

    private void button(LinearLayout parent, int label, Runnable action) {
        final Button button = new Button(this);
        styleButton(button);
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        mButtons.add(button);
        parent.addView(button);
    }

    private void openDocument(int request) {
        final Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(request == PAIR_QR || request == UPLOAD_WALLPAPER ? "image/*" : "*/*");
        if (request == UPLOAD || request == UPLOAD_MEDIA) {
            picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        if (request == UPLOAD_MEDIA) {
            picker.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        }
        startActivityForResult(picker, request);
    }

    private File captureDirectory() {
        return new File(getCacheDir(), "pairing-captures");
    }

    private Uri captureUri(File file) {
        return FileProvider.getUriForFile(this,
                getPackageName() + ".vault.capture", file);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] result) {
        super.onRequestPermissionsResult(request, permissions, result);
        if (request != CAPTURE_PERMISSION) return;
        if (result.length > 0 && result[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            captureQr();
        } else {
            mStatus.setText(R.string.cloud_camera_failed);
        }
    }

    private void captureQr() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, CAPTURE_PERMISSION);
            return;
        }
        final File directory = captureDirectory();
        try {
            if (!directory.isDirectory() && !directory.mkdir()) {
                throw new IOException("Cannot create camera cache directory");
            }
            mCameraCapture = File.createTempFile("pair-", ".jpg", directory);
            final Uri uri = captureUri(mCameraCapture);
            final Intent capture = new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    .putExtra(MediaStore.EXTRA_OUTPUT, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            capture.setClipData(ClipData.newRawUri("Pairing capture", uri));
            startActivityForResult(capture, CAPTURE_QR);
        } catch (IOException | ActivityNotFoundException | SecurityException error) {
            if (mCameraCapture != null) mCameraCapture.delete();
            mCameraCapture = null;
            mStatus.setText(R.string.cloud_camera_failed);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (mCameraCapture != null) state.putString(CAPTURE_STATE, mCameraCapture.getName());
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SCAN_QR) {
            if (result == RESULT_OK && data != null) {
                final byte[] json = data.getByteArrayExtra(PairingScannerActivity.PAYLOAD);
                if (json != null) runJob(() -> pairingConfirmation(json));
            }
            return;
        }
        if (request == CAPTURE_QR) {
            final File photo = mCameraCapture;
            mCameraCapture = null;
            if (photo != null) {
                revokeUriPermission(captureUri(photo), Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                if (result != RESULT_OK) {
                    photo.delete();
                } else if (mBusy) {
                    mPendingCameraResult = photo;
                } else {
                    importPairing(captureUri(photo), true, photo);
                }
            }
            return;
        }
        if (request == UPLOAD || request == UPLOAD_MEDIA || request == UPLOAD_WALLPAPER) {
            if (result == RESULT_OK && data != null) backupSelection(data, request);
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) {
            if (request == SAVE) discardRestore();
            return;
        }
        final Uri uri = data.getData();
        switch (request) {
            case CERTIFICATE -> {
                mPairedCertificate = null;
                mDirectoryRoute = null;
                mCertificate = uri;
                mStatus.setText(R.string.cloud_certificate_selected);
            }
            case PAIR, PAIR_QR -> importPairing(uri, request == PAIR_QR, null);
            case DISCOVER_VAULT -> importDirectory(uri);
            case DIRECTORY_WRITE -> importDirectoryWrite(uri);
            case SAVE -> saveRestore(uri);
        }
    }

    private void backupSelection(Intent selection, int request) {
        final var selected = new LinkedHashSet<Uri>();
        addDocument(selected, selection.getData());
        final ClipData clip = selection.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                addDocument(selected, clip.getItemAt(i).getUri());
            }
        }
        if (selected.isEmpty()) {
            mStatus.setText(R.string.cloud_failed);
            return;
        }
        withTransferProfile(() -> {
            final List<Uri> files = List.copyOf(selected);
            runJob(() -> {
                final var queue = new TransferQueue(this);
                final var failedNames = new ArrayList<String>();
                int succeeded = 0;
                int failed = 0;
                for (Uri uri : files) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new java.io.InterruptedIOException("Backup cancelled");
                    }
                    String name = getString(R.string.cloud_unknown_document);
                    try {
                        name = documentName(uri);
                        final String type = switch (request) {
                            case UPLOAD_MEDIA -> MediaBackup.snapshotType(getContentResolver().getType(uri));
                            case UPLOAD_WALLPAPER -> WallpaperBackup.TYPE;
                            default -> "file";
                        };
                        queue.enqueueCurrent(this, uri, name, type);
                        succeeded++;
                    } catch (java.io.InterruptedIOException error) {
                        if (Thread.currentThread().isInterrupted()) throw error;
                        failed++;
                        if (failedNames.size() < 5) failedNames.add(name);
                    } catch (IOException | JSONException | GeneralSecurityException | RuntimeException error) {
                        failed++;
                        if (failedNames.size() < 5) failedNames.add(name);
                    }
                }
                TransferJobService.schedule(this);
                BackupScheduleService.reconcile(this);
                final String summary = getString(R.string.cloud_batch_queued, succeeded, failed);
                final String details = failedNames.isEmpty() ? summary
                        : summary + "\n" + String.join("\n", failedNames);
                return () -> mStatus.setText(details);
            });
        });
    }

    private static void addDocument(LinkedHashSet<Uri> selection, Uri uri) {
        if (uri != null && "content".equals(uri.getScheme())) selection.add(uri);
    }

    private void importPairing(Uri uri, boolean qrImage, File cleanup) {
        runJob(() -> {
            final byte[] json;
            try {
                json = qrImage ? decodePairingQr(uri) : readPairingFile(uri);
            } finally {
                if (cleanup != null) cleanup.delete();
            }
            return pairingConfirmation(json);
        });
    }

    private Runnable pairingConfirmation(byte[] json)
            throws IOException, JSONException, GeneralSecurityException {
        final CloudPairing pairing = CloudPairing.parse(json, "vault");
        return () -> {
            if (isDestroyed() || isFinishing()) return;
            new AlertDialog.Builder(this).setTitle(R.string.cloud_pair)
                    .setMessage(getString(R.string.cloud_confirm_pair,
                            pairing.endpoint().toString(), pairing.fingerprint()))
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                        mPairings.save(json);
                        return () -> applyPairing(pairing);
                    }))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        };
    }

    private byte[] readPairingFile(Uri uri) throws IOException {
        try (var stream = getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new IOException("Cannot open pairing file");
            final byte[] bytes = new byte[VaultPairingStore.MAX_JSON + 1];
            final int length = CloudSnapshot.readBlock(stream, bytes, bytes.length);
            if (length == bytes.length) throw new IOException("Pairing file too large");
            return Arrays.copyOf(bytes, length);
        }
    }

    private byte[] decodePairingQr(Uri uri) throws IOException {
        final var bitmap = ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, source) -> {
                    final int longestEdge = Math.max(info.getSize().getWidth(),
                            info.getSize().getHeight());
                    if (longestEdge > 2048) {
                        decoder.setTargetSampleSize(1 + (longestEdge - 1) / 2048);
                    }
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
        try {
            final int width = bitmap.getWidth();
            final int height = bitmap.getHeight();
            if ((long) width * height > 4_194_304) throw new IOException("QR image too large");
            final int[] pixels = new int[width * height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
            final var source = new RGBLuminanceSource(width, height, pixels);
            return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source)))
                    .getText().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        } catch (ReaderException error) {
            throw new IOException("Invalid pairing QR code", error);
        } finally {
            bitmap.recycle();
        }
    }

    private void applyPairing(CloudPairing pairing) {
        if (isDestroyed() || isFinishing()) return;
        mCertificate = null;
        mDirectoryRoute = null;
        mPairedCertificate = pairing.certificate();
        mEndpoint.setText(pairing.endpoint().toString());
        mToken.setText(pairing.token());
        mFingerprint.setText(pairing.fingerprint());
        mStatus.setText(R.string.cloud_certificate_selected);
        discoverVault(false);
    }

    @Override
    protected void onStart() {
        super.onStart();
        mNetworkBound = bindService(new Intent(this, NetworkService.class),
                mNetworkConnection, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        if (mNetworkService != null) {
            mNetworkService.stopObservingDirectory(mDirectoryChanged);
        }
        if (mNetworkBound) unbindService(mNetworkConnection);
        mNetworkBound = false;
        mNetworkService = null;
        super.onStop();
    }

    private void confirmClearDownloads() {
        new AlertDialog.Builder(this).setTitle(R.string.cloud_clear_downloads)
                .setMessage(R.string.cloud_clear_downloads_confirm)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                    CloudSnapshot.clearRestoreCache(getCacheDir());
                    return () -> mStatus.setText(R.string.cloud_downloads_cleared);
                })).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void confirmForgetPairing() {
        new AlertDialog.Builder(this).setTitle(R.string.cloud_forget_pairing)
                .setMessage(R.string.cloud_confirm_forget_pairing)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                    CloudSnapshot.clearRestoreCache(getCacheDir());
                    TransferJobService.forget(this);
                    mPairings.forget();
                    return () -> {
                        mCertificate = null;
                        mPairedCertificate = null;
                        mDirectoryRoute = null;
                        mEndpoint.setText("");
                        mToken.setText("");
                        mFingerprint.setText("");
                        mRecoveryKey.setText("");
                        mStatus.setText(R.string.cloud_pairing_forgotten);
                        if (mNetworkService != null) mNetworkService.refreshDirectory();
                    };
                }))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void importDirectory(Uri document) {
        runJob(() -> {
            final byte[] json = readPairingFile(document);
            final CloudPairing directory = CloudPairing.parse(json, "directory");
            return () -> {
                if (isDestroyed() || isFinishing()) return;
                new AlertDialog.Builder(this).setTitle(R.string.cloud_pair_directory)
                        .setMessage(getString(R.string.cloud_confirm_pair,
                                directory.endpoint().toString(), directory.fingerprint()))
                        .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                            mDirectories.save(json);
                            return () -> {
                                mDirectoryRoute = null;
                                mStatus.setText(R.string.cloud_directory_saved);
                                if (mPairedCertificate != null) discoverVault(false);
                            };
                        }))
                        .setNegativeButton(android.R.string.cancel, null).show();
            };
        });
    }

    private void confirmForgetDirectory() {
        new AlertDialog.Builder(this).setTitle(R.string.cloud_forget_directory)
                .setMessage(R.string.cloud_confirm_forget_directory)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                    mDirectories.forget();
                    return () -> {
                        mDirectoryRoute = null;
                        mStatus.setText(R.string.cloud_directory_forgotten);
                        if (mNetworkService != null) mNetworkService.refreshDirectory();
                    };
                }))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void discoverVault(boolean selectIfMissing) {
        final X509Certificate vaultCertificate = mPairedCertificate;
        if (vaultCertificate == null) {
            mStatus.setText(R.string.cloud_missing_certificate);
            return;
        }
        final CharSequence previousStatus = mStatus.getText();
        mDirectoryRoute = null;
        runJob(() -> {
            final byte[] saved = mDirectories.read();
            if (saved == null) return () -> {
                mStatus.setText(previousStatus);
                if (selectIfMissing && !isDestroyed() && !isFinishing()) {
                    openDocument(DISCOVER_VAULT);
                }
            };
            final CloudPairing directory = CloudPairing.parse(saved, "directory");
            return () -> queryDirectory(directory, vaultCertificate);
        });
    }

    private void queryDirectory(CloudPairing directory, X509Certificate vaultCertificate) {
        if (isDestroyed() || isFinishing() || mPairedCertificate != vaultCertificate) return;
        if (mNetworkService != null) {
            mUseZeroTier.setChecked(true);
            mNetworkService.refreshDirectory();
            return;
        }
        runJob(() -> {
            final var transport = new CloudHttpsTransport(directory.endpoint(), directory.token(),
                    directory.certificate(), true);
            final var route = transport.findBackupDevice(
                    CloudCrypto.digest(vaultCertificate.getEncoded()));
            return () -> {
                if (isDestroyed() || isFinishing() || mPairedCertificate != vaultCertificate) return;
                if (route == null) {
                    mStatus.setText(R.string.cloud_vault_not_found);
                    return;
                }
                mDirectoryRoute = route;
                mUseZeroTier.setChecked(true);
                mStatus.setText(getString(R.string.cloud_vault_found, route.address(), route.port()));
            };
        });
    }

    private void browse() {
        final VaultAccess access = access();
        if (access == null) return;
        runJob(() -> {
            final JSONArray entries = transport(access).listSnapshots();
            final String[] ids = new String[entries.length()];
            final String[] labels = new String[entries.length()];
            final var formatter = java.text.DateFormat.getDateTimeInstance();
            for (int i = 0; i < entries.length(); i++) {
                final JSONObject entry = entries.getJSONObject(i);
                final String id = entry.getString("id");
                if (!id.matches("[a-f0-9]{64}")) throw new IOException("Invalid snapshot ID");
                final long created = entry.getLong("created_ms");
                if (created < 0) throw new IOException("Invalid snapshot timestamp");
                ids[i] = id;
                labels[i] = getString(R.string.cloud_snapshot_entry,
                        formatter.format(new java.util.Date(created)), id.substring(0, 12));
            }
            return () -> {
                if (isDestroyed() || isFinishing()) return;
                if (ids.length == 0) {
                    mStatus.setText(R.string.cloud_no_snapshots);
                    return;
                }
                new AlertDialog.Builder(this).setTitle(R.string.cloud_browse)
                        .setItems(labels, (dialog, index) -> preview(access, ids[index], labels[index]))
                        .setNeutralButton(R.string.cloud_batch_restore,
                                (dialog, which) -> chooseBatchRestore(access, ids, labels))
                        .setNegativeButton(android.R.string.cancel, null).show();
            };
        });
    }

    private boolean applicationBackupAvailable() {
        if (checkSelfPermission("android.permission.APP_DATA_BACKUP")
                != android.content.pm.PackageManager.PERMISSION_GRANTED
                || checkSelfPermission("android.permission.APP_DATA_RESTORE")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            mStatus.setText(R.string.cloud_app_permission);
            return false;
        }
        return true;
    }

    private void chooseApplicationBackups() {
        if (!applicationBackupAvailable()) return;
        final VaultAccess access = access();
        if (access == null) return;
        runJob(() -> {
            final var manager = getSystemService(
                    android.app.appbackup.AppDataBackupRestoreManager.class);
            if (manager == null) throw new IOException("Application backup service unavailable");
            final var applications = new ArrayList<>(manager.getInstalledApps());
            applications.removeIf(app -> getPackageName().equals(app.getPackageName()));
            applications.sort(java.util.Comparator.comparing(
                    android.app.appbackup.AppBackupInfo::getLabel,
                    String.CASE_INSENSITIVE_ORDER));
            return () -> {
                if (isDestroyed() || isFinishing()) return;
                if (applications.isEmpty()) {
                    mStatus.setText(R.string.cloud_app_none);
                    return;
                }
                final String[] labels = applications.stream()
                        .map(app -> app.getLabel() + "\n" + app.getPackageName()).toArray(String[]::new);
                final boolean[] checked = new boolean[labels.length];
                new AlertDialog.Builder(this).setTitle(R.string.cloud_backup_apps)
                        .setMultiChoiceItems(labels, checked, (dialog, index, selected) -> checked[index] = selected)
                        .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                            final var packages = new ArrayList<String>();
                            for (int i = 0; i < checked.length; i++) {
                                if (checked[i]) packages.add(applications.get(i).getPackageName());
                            }
                            if (packages.isEmpty() || packages.size() > 128) {
                                mStatus.setText(R.string.cloud_app_select_limit);
                                return;
                            }
                            applicationBackupPassphrase(access, List.copyOf(packages));
                        })
                        .setNegativeButton(android.R.string.cancel, null).show();
            };
        });
    }

    private void applicationBackupPassphrase(VaultAccess access, List<String> packages) {
        final EditText password = new EditText(this);
        password.setInputType(SECRET);
        password.setHint(R.string.cloud_app_passphrase_hint);
        new AlertDialog.Builder(this).setTitle(R.string.cloud_backup_apps)
                .setMessage(R.string.cloud_app_backup_explanation).setView(password)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    final String passphrase = password.getText().toString();
                    password.setText("");
                    withTransferProfile(() -> runJob(() -> {
                        final var queue = new TransferQueue(this);
                        int completed = 0;
                        int failed = 0;
                        for (String pkg : packages) {
                            try {
                                queue.enqueueGenerated(this, BackupSource.APP_PREFIX + pkg, pkg + ".vbak");
                                completed++;
                            } catch (IOException error) {
                                failed++;
                            }
                        }
                        TransferJobService.schedule(this);
                        final int queued = completed;
                        final int errors = failed;
                        return () -> mStatus.setText(getString(R.string.cloud_batch_queued, queued, errors));
                    }));
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void inspectApplicationArchive(CloudSnapshot client, String id, String name, long bytes) {
        if (isDestroyed() || isFinishing() || !applicationBackupAvailable()) return;
        final EditText password = new EditText(this);
        password.setInputType(SECRET);
        password.setHint(R.string.cloud_app_passphrase_hint);
        new AlertDialog.Builder(this).setTitle(R.string.cloud_app_inspect)
                .setMessage(getString(R.string.cloud_preview, name, bytes)
                        + "\n" + getString(R.string.cloud_app_import_explanation))
                .setView(password)
                .setPositiveButton(R.string.cloud_app_inspect, (dialog, which) -> {
                    final String passphrase = password.getText().toString();
                    password.setText("");
                    runJob(() -> {
                        final File archive = client.restoreToFile(id, getCacheDir());
                        try {
                            final var manager = getSystemService(
                                    android.app.appbackup.AppDataBackupRestoreManager.class);
                            if (manager == null) throw new IOException("Application backup service unavailable");
                            final String archiveId;
                            try (var descriptor = android.os.ParcelFileDescriptor.open(archive,
                                    android.os.ParcelFileDescriptor.MODE_READ_ONLY)) {
                                archiveId = manager.importBackup(descriptor, passphrase);
                            }
                            final var record = manager.getBackupRecord(archiveId, AppDataArchiveBridge.DIRECTORY);
                            if (record == null) throw new IOException("Imported archive unavailable");
                            return () -> confirmApplicationRestore(record, passphrase);
                        } finally {
                            archive.delete();
                        }
                    });
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void confirmApplicationRestore(android.app.appbackup.BackupRecord record, String passphrase) {
        if (isDestroyed() || isFinishing()) return;
        new AlertDialog.Builder(this).setTitle(R.string.cloud_app_restore)
                .setMessage(getString(R.string.cloud_app_restore_preview, record.getLabel(),
                        record.getPackageName(), record.getVersionName(), record.getVersionCode())
                        + "\n" + getString(R.string.cloud_app_restore_warning)
                        + (record.getState() == android.app.appbackup.BackupRecord.STATE_OK ? ""
                                : "\n" + getString(R.string.cloud_app_partial_archive)))
                .setPositiveButton(R.string.cloud_restore, (dialog, which) -> runJob(() -> {
                    final var result = new AppDataArchiveBridge(this).restore(record.getId(), passphrase);
                    final int message = result.isSuccess() ? R.string.cloud_app_restored
                            : result.getStatus() == android.app.appbackup.BackupResult.STATUS_PARTIAL
                                    ? R.string.cloud_app_restore_partial : R.string.cloud_app_restore_failed;
                    return () -> mStatus.setText(message);
                }))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void backupCurrentWallpaper() {
        if (checkSelfPermission("android.permission.READ_WALLPAPER_INTERNAL")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            mStatus.setText(R.string.cloud_wallpaper_read_permission);
            return;
        }
        final VaultAccess access = access();
        if (access == null) return;
        new AlertDialog.Builder(this).setTitle(R.string.cloud_backup_current_wallpaper)
                .setItems(new String[] {getString(R.string.cloud_wallpaper_source_home),
                        getString(R.string.cloud_wallpaper_source_lock)}, (dialog, index) -> withTransferProfile(() -> runJob(() -> {
                    new TransferQueue(this).enqueueGenerated(this,
                            index == 0 ? BackupSource.HOME : BackupSource.LOCK,
                            index == 0 ? getString(R.string.backup_plan_home)
                                    : getString(R.string.backup_plan_lock));
                    TransferJobService.schedule(this);
                    return () -> mStatus.setText(R.string.transfer_queued);
                })))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void backupSettings() {
        final VaultAccess access = access();
        if (access == null) return;
        withTransferProfile(() -> runJob(() -> {
            new TransferQueue(this).enqueueGenerated(this, BackupSource.SETTINGS,
                    getString(R.string.cloud_backup_settings));
            TransferJobService.schedule(this);
            return () -> mStatus.setText(R.string.transfer_queued);
        }));
    }

    private Runnable previewSettings(CloudSnapshot client, String id, long length, String label)
            throws IOException, JSONException, GeneralSecurityException {
        if (length <= 0 || length > SystemPreferencesBackup.MAX_BYTES) {
            throw new IOException("Invalid settings snapshot size");
        }
        final var bytes = new java.io.ByteArrayOutputStream((int) length);
        client.restore(id, bytes);
        final var values = SystemPreferencesBackup.parse(bytes.toByteArray());
        return () -> {
            if (isDestroyed() || isFinishing()) return;
            new AlertDialog.Builder(this).setTitle(R.string.cloud_backup_settings)
                    .setMessage(label + "\n" + getString(R.string.cloud_settings_preview,
                            values.timeout() == null ? "—" : values.timeout(),
                            values.fontScale() == null ? "—" : values.fontScale())
                            + secureSettingsPreview(values))
                    .setPositiveButton(R.string.cloud_restore, (dialog, which) -> restoreSettings(id, label, values))
                    .setNegativeButton(android.R.string.cancel, null).show();
        };
    }

    private String secureSettingsPreview(SystemPreferencesBackup.Values values) {
        final StringBuilder preview = new StringBuilder();
        for (var entry : values.secure().entrySet()) {
            final int label = switch (entry.getKey()) {
                case "uwu_qs_style" -> R.string.cloud_pref_qs_style;
                case "uwu_qs_brightness_slider_position" -> R.string.cloud_pref_brightness_position;
                case "uwu_qs_show_brightness_slider" -> R.string.cloud_pref_brightness_visibility;
                case "show_rotation_suggestions" -> R.string.cloud_pref_rotation;
                case "clock_seconds" -> R.string.cloud_pref_clock;
                case "aurora_hide_network_activity" -> R.string.cloud_pref_network;
                case "aurora_nfc_sounds_enabled" -> R.string.cloud_pref_nfc;
                default -> throw new IllegalArgumentException("Unknown preference");
            };
            final String value = entry.getValue();
            final int description;
            if (value == null) {
                description = R.string.cloud_settings_default;
            } else if (entry.getKey().equals("uwu_qs_style")) {
                description = value.equals("0") ? R.string.cloud_pref_qs_default
                        : R.string.cloud_pref_qs_circular;
            } else if (entry.getKey().equals("uwu_qs_brightness_slider_position")) {
                description = value.equals("0") ? R.string.cloud_pref_above : R.string.cloud_pref_below;
            } else if (entry.getKey().equals("uwu_qs_show_brightness_slider")) {
                description = switch (value) {
                    case "0" -> R.string.cloud_pref_hidden;
                    case "1" -> R.string.cloud_pref_qs_only;
                    default -> R.string.cloud_pref_qs_both;
                };
            } else {
                description = value.equals("0") ? R.string.cloud_pref_off : R.string.cloud_pref_on;
            }
            preview.append("\n").append(getString(label)).append(": ")
                    .append(getString(description));
        }
        return preview.toString();
    }

    private void restoreSettings(String id, String label, SystemPreferencesBackup.Values values) {
        if (!values.secure().isEmpty() && checkSelfPermission(
                "android.permission.WRITE_SECURE_SETTINGS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            mStatus.setText(R.string.cloud_settings_secure_permission);
            return;
        }
        if ((values.timeout() != null || values.fontScale() != null)
                && !Settings.System.canWrite(this)) {
            mStatus.setText(R.string.cloud_settings_permission);
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // The permission explanation remains visible in the backup screen.
            }
            return;
        }
        enqueueRestore(id, label, SystemPreferencesBackup.TYPE, "");
    }

    private void preview(VaultAccess access, String id, String label) {
        runJob(() -> {
            final var client = snapshot(access);
            final var metadata = client.preview(id);
            if (SystemPreferencesBackup.TYPE.equals(metadata.optString("type"))) {
                return previewSettings(client, id, metadata.getLong("length"), label);
            }
            final String name = metadata.getString("name");
            final long bytes = metadata.getLong("length");
            final String type = metadata.optString("type", "file");
            if (AppDataArchiveBridge.TYPE.equals(type)) {
                if (bytes <= 0 || bytes > AppDataArchiveBridge.MAX_BYTES) {
                    throw new IOException("Invalid application archive size");
                }
                return () -> enqueueRestore(id, name, type, "");
            }
            if (WallpaperBackup.TYPE.equals(type)) {
                if (bytes <= 0 || bytes > WallpaperBackup.MAX_BYTES) {
                    throw new IOException("Invalid wallpaper snapshot size");
                }
                return () -> chooseWallpaperTarget(client, id, label, name, bytes);
            }
            return () -> {
                if (isDestroyed() || isFinishing()) return;
                new AlertDialog.Builder(this).setTitle(R.string.cloud_restore)
                    .setMessage(label + "\n" + getString(R.string.cloud_preview, name, bytes))
                    .setPositiveButton(R.string.cloud_restore,
                            (dialog, which) -> enqueueRestore(id, name, type, ""))
                    .setNegativeButton(android.R.string.cancel, null).show();
            };
        });
    }

    private void chooseWallpaperTarget(CloudSnapshot client, String id, String label, String name,
            long bytes) {
        if (isDestroyed() || isFinishing()) return;
        final int[] targets = {WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK,
                WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK};
        final String[] options = {getString(R.string.cloud_wallpaper_home),
                getString(R.string.cloud_wallpaper_lock), getString(R.string.cloud_wallpaper_both)};
        new AlertDialog.Builder(this)
                .setTitle(label + "\n" + getString(R.string.cloud_preview, name, bytes))
                .setItems(options, (dialog, target) -> enqueueRestore(id, name,
                        WallpaperBackup.TYPE, new String[]{"home", "lock", "both"}[target]))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void stageRestore(VaultAccess access, String id, String name) {
        runJob(() -> {
            final File temporary = snapshot(access).restoreToFile(id, getCacheDir());
            return () -> {
                if (isDestroyed()) {
                    temporary.delete();
                    return;
                }
                discardRestore();
                mStagedRestore = temporary;
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                        .putExtra(Intent.EXTRA_TITLE, name), SAVE);
            };
        });
    }

    private void saveRestore(Uri target) {
        final File staged = mStagedRestore;
        mStagedRestore = null;
        if (staged == null) return;
        runJob(() -> {
            try (var input = new FileInputStream(staged);
                    var output = getContentResolver().openOutputStream(target, "wt")) {
                if (output == null) throw new IOException("Cannot open restore destination");
                final byte[] buffer = new byte[64 * 1024];
                int size;
                while ((size = CloudSnapshot.readBlock(input, buffer, buffer.length)) > 0) {
                    output.write(buffer, 0, size);
                }
            } finally {
                staged.delete();
            }
            return () -> mStatus.setText(R.string.cloud_saved);
        });
    }

    private String documentName(Uri uri) {
        try (var cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getString(0);
            }
        }
        return "backup";
    }

    private VaultAccess access() {
        if (mCertificate == null && mPairedCertificate == null) {
            mStatus.setText(R.string.cloud_missing_certificate);
            return null;
        }
        try {
            return new VaultAccess(new URL(mEndpoint.getText().toString().trim()),
                    mToken.getText().toString().trim(), mRecoveryKey.getText().toString().trim(),
                    mFingerprint.getText().toString().trim(), mCertificate,
                    mPairedCertificate, mUseZeroTier.isChecked(), mDirectoryRoute);
        } catch (IOException e) {
            mStatus.setText(R.string.cloud_failed);
            return null;
        }
    }

    private record VaultAccess(URL endpoint, String token, String key, String fingerprint, Uri uri,
            X509Certificate certificate, boolean useZeroTier,
            CloudHttpsTransport.DirectoryRoute directoryRoute) {}

    private X509Certificate pairedCertificate(VaultAccess access)
            throws IOException, GeneralSecurityException {
        X509Certificate certificate = access.certificate();
        if (certificate == null) try (var stream = getContentResolver().openInputStream(access.uri())) {
            if (stream == null) throw new IOException("Cannot open paired certificate");
            final byte[] bytes = new byte[65_537];
            final int length = CloudSnapshot.readBlock(stream, bytes, bytes.length);
            if (length > 65_536) throw new IOException("Certificate too large");
            certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(bytes, 0, length));
        }
        certificate.checkValidity();
        if (!CloudCrypto.digest(certificate.getEncoded()).equalsIgnoreCase(access.fingerprint())) {
            throw new GeneralSecurityException("Certificate fingerprint mismatch");
        }
        return certificate;
    }

    private CloudHttpsTransport transport(VaultAccess access)
            throws IOException, GeneralSecurityException {
        return new CloudHttpsTransport(access.endpoint(), access.token(), pairedCertificate(access),
                access.useZeroTier(), access.directoryRoute());
    }

    private void withTransferProfile(Runnable next) {
        final VaultAccess access = access();
        if (access == null) return;
        try {
            TransferProfile.read(this);
            next.run();
        } catch (IOException | JSONException | GeneralSecurityException missing) {
            new AlertDialog.Builder(this).setTitle(R.string.transfer_title)
                    .setMessage(R.string.transfer_save_profile)
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                        final TransferProfile profile = TransferProfile.create(access.endpoint(),
                                access.token(), access.key(), pairedCertificate(access),
                                access.useZeroTier());
                        new TransferQueue(this).saveProfile(profile, this);
                        return next::run;
                    })).setNegativeButton(android.R.string.cancel, null).show();
        }
    }

    private void enqueueRestore(String id, String name, String type, String dest) {
        withTransferProfile(() -> runJob(() -> {
            if (!new TransferQueue(this).enqueueRestore(this, id, name, type, dest)) {
                throw new IOException("Transfer queue full");
            }
            TransferJobService.schedule(this);
            return () -> mStatus.setText(R.string.cloud_restore_queued);
        }));
    }

    private void chooseBatchRestore(VaultAccess access, String[] ids, String[] labels) {
        if (isDestroyed() || isFinishing()) return;
        final boolean[] checked = new boolean[ids.length];
        new AlertDialog.Builder(this).setTitle(R.string.cloud_batch_restore)
                .setMultiChoiceItems(labels, checked, (d, i, selected) -> checked[i] = selected)
                .setPositiveButton(R.string.cloud_restore, (dialog, which) -> withTransferProfile(() -> runJob(() -> {
                    final CloudSnapshot client = snapshot(access);
                    final var queue = new TransferQueue(this);
                    int succeeded = 0;
                    int failed = 0;
                    for (int i = 0; i < ids.length; i++) {
                        if (!checked[i]) continue;
                        try {
                            final var metadata = client.preview(ids[i]);
                            final String type = metadata.optString("type", "file");
                            final String name = metadata.optString("name", labels[i]);
                            if (WallpaperBackup.TYPE.equals(type)) {
                                failed++;
                                continue;
                            }
                            if (!queue.enqueueRestore(this, ids[i], name, type, "")) failed++;
                            else succeeded++;
                        } catch (Exception error) {
                            failed++;
                        }
                    }
                    TransferJobService.schedule(this);
                    final int queued = succeeded;
                    final int errors = failed;
                    return () -> mStatus.setText(getString(R.string.cloud_batch_queued, queued, errors));
                })))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void importDirectoryWrite(Uri document) {
        runJob(() -> {
            final byte[] json = readPairingFile(document);
            final CloudPairing directory = CloudPairing.parse(json, "directory-write");
            return () -> {
                if (isDestroyed() || isFinishing()) return;
                new AlertDialog.Builder(this).setTitle(R.string.cloud_pair_directory_write)
                        .setMessage(getString(R.string.cloud_confirm_pair,
                                directory.endpoint().toString(), directory.fingerprint()))
                        .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                            mDirectoryWrites.save(json);
                            return () -> mStatus.setText(R.string.cloud_directory_write_saved);
                        }))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            };
        });
    }

    private void confirmForgetDirectoryWrite() {
        new AlertDialog.Builder(this).setTitle(R.string.cloud_forget_directory_write)
                .setMessage(R.string.cloud_confirm_forget_directory_write)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                    mDirectoryWrites.forget();
                    return () -> mStatus.setText(R.string.cloud_directory_write_forgotten);
                })).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void registerThisDevice() {
        final android.widget.EditText name = new android.widget.EditText(this);
        name.setText(DeviceDirectory.savedName(this));
        name.setHint(R.string.cloud_register_name);
        new AlertDialog.Builder(this).setTitle(R.string.cloud_register_device)
                .setView(name)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                    final java.net.InetAddress address = mNetworkService == null
                            ? null : mNetworkService.assignedAddress();
                    if (address == null) {
                        return () -> mStatus.setText(R.string.cloud_no_zt_address);
                    }
                    DeviceDirectory.register(this, address, name.getText().toString());
                    return () -> mStatus.setText(R.string.cloud_device_registered);
                })).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void browseDevices() {
        runJob(() -> {
            final var devices = DeviceDirectory.list(this);
            final String self = DeviceDirectory.identity(this);
            final String[] rows = new String[devices.size()];
            for (int i = 0; i < devices.size(); i++) {
                final var device = devices.get(i);
                rows[i] = getString(R.string.cloud_device_row, device.name(), device.address(),
                        device.port(), String.join(",", device.capabilities()));
                if (self.equals(device.fingerprint())) {
                    rows[i] = rows[i] + " *";
                }
            }
            return () -> {
                if (isDestroyed() || isFinishing()) return;
                if (rows.length == 0) {
                    mStatus.setText(R.string.cloud_no_devices);
                    return;
                }
                new AlertDialog.Builder(this).setTitle(R.string.cloud_browse_devices)
                        .setItems(rows, null)
                        .setNegativeButton(android.R.string.cancel, null).show();
            };
        });
    }

    private void openTransfers() {
        final VaultAccess access = access();
        if (access == null) return;
        new AlertDialog.Builder(this).setTitle(R.string.transfer_title)
                .setMessage(R.string.transfer_save_profile)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> runJob(() -> {
                    final TransferProfile profile = TransferProfile.create(access.endpoint(), access.token(),
                            access.key(), pairedCertificate(access), access.useZeroTier());
                    new TransferQueue(this).saveProfile(profile, this);
                    return () -> {
                        if (!isDestroyed() && !isFinishing()) {
                            startActivity(new Intent(this, TransfersActivity.class));
                        }
                    };
                })).setNegativeButton(android.R.string.cancel, null).show();
    }

    private CloudSnapshot snapshot(VaultAccess access)
            throws IOException, GeneralSecurityException {
        if (!access.key().matches("[a-fA-F0-9]{64}")) {
            throw new GeneralSecurityException("Invalid recovery key");
        }
        final byte[] key = new byte[32];
        try {
            for (int i = 0; i < key.length; i++) {
                key[i] = (byte) Integer.parseInt(access.key().substring(i * 2, i * 2 + 2), 16);
            }
            return new CloudSnapshot(transport(access), new CloudCrypto(key));
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private interface Job {
        Runnable execute() throws IOException, JSONException, GeneralSecurityException;
    }

    private void runJob(Job job) {
        if (mBusy) return;
        setBusy(true);
        mWorker.execute(() -> {
            Runnable result;
            try {
                result = job.execute();
            } catch (IOException | JSONException | GeneralSecurityException | RuntimeException | LinkageError e) {
                result = () -> mStatus.setText(R.string.cloud_failed);
            }
            final Runnable completed = result;
            runOnUiThread(() -> {
                setBusy(false);
                completed.run();
                if (!isDestroyed() && mPendingCameraResult != null) {
                    final File photo = mPendingCameraResult;
                    mPendingCameraResult = null;
                    importPairing(captureUri(photo), true, photo);
                }
            });
        });
    }

    private void setBusy(boolean busy) {
        mBusy = busy;
        for (Button button : mButtons) button.setEnabled(!busy);
        if (busy) mStatus.setText(R.string.cloud_working);
    }

    private void discardRestore() {
        if (mStagedRestore != null) mStagedRestore.delete();
        mStagedRestore = null;
    }

    @Override
    protected void onDestroy() {
        discardRestore();
        if (mPendingCameraResult != null) mPendingCameraResult.delete();
        mWorker.shutdownNow();
        super.onDestroy();
    }
}
