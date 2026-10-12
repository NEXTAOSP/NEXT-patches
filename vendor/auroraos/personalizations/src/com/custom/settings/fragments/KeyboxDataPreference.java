package com.custom.settings.fragments;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.util.AttributeSet;
import android.util.Base64;
import android.util.Log;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Import / clear keybox XML into Settings.Secure {@code keybox_data}.
 * Also exposes community fetch helpers (YuriKey-style base64 payload).
 * Uses a string key (not Settings.Secure.KEYBOX_DATA) so Personalizations compiles
 * even when the BKA framework constant has not been applied.
 */
public class KeyboxDataPreference extends Preference {

    private static final String TAG = "KeyboxDataPref";

    /** Must match Settings.Secure.KEYBOX_DATA from BKA integrate. */
    public static final String KEYBOX_SECURE = "keybox_data";

    /** Public community keybox mirrors (base64 of AndroidAttestation XML). No keys shipped in tree. */
    private static final String[] COMMUNITY_URLS = new String[] {
            "https://raw.githubusercontent.com/Yurii0307/yurikey/main/key",
            "https://cdn.jsdelivr.net/gh/Yurii0307/yurikey@main/key",
    };

    private static final int MAX_DOWNLOAD_BYTES = 512 * 1024;

    private ActivityResultLauncher<Intent> mFilePickerLauncher;

    public KeyboxDataPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.pref_with_delete);
    }

    public void setFilePickerLauncher(ActivityResultLauncher<Intent> launcher) {
        this.mFilePickerLauncher = launcher;
    }

    public static boolean hasKeybox(Context context) {
        String xml = Settings.Secure.getString(context.getContentResolver(), KEYBOX_SECURE);
        return xml != null && !xml.trim().isEmpty();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);

        TextView title = (TextView) holder.findViewById(R.id.title);
        TextView summary = (TextView) holder.findViewById(R.id.summary);
        ImageButton deleteButton = (ImageButton) holder.findViewById(R.id.delete_button);

        title.setText(getTitle());
        summary.setText(getSummary());

        holder.itemView.setOnClickListener(v -> {
            if (mFilePickerLauncher != null) {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.setType("*/*");
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                mFilePickerLauncher.launch(intent);
            }
        });

        deleteButton.setOnClickListener(v -> {
            Settings.Secure.putString(getContext().getContentResolver(), KEYBOX_SECURE, null);
            Toast.makeText(getContext(), R.string.aurora_keybox_cleared, Toast.LENGTH_SHORT).show();
            killGms(getContext());
            callChangeListener(null);
        });
    }

    public void handleFileSelected(Uri uri) {
        if (uri == null) {
            Toast.makeText(getContext(), R.string.aurora_keybox_invalid_file, Toast.LENGTH_SHORT).show();
            return;
        }

        try (InputStream inputStream = getContext().getContentResolver().openInputStream(uri)) {
            if (inputStream == null) {
                Toast.makeText(getContext(), R.string.aurora_keybox_read_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            byte[] raw = readLimited(inputStream, MAX_DOWNLOAD_BYTES);
            String xml = decodeToXml(raw);
            if (xml == null || !validateXml(xml)) {
                Toast.makeText(getContext(), R.string.aurora_keybox_invalid_xml, Toast.LENGTH_SHORT).show();
                return;
            }
            applyXml(getContext(), xml);
            Toast.makeText(getContext(), R.string.aurora_keybox_loaded, Toast.LENGTH_SHORT).show();
            callChangeListener(xml);
        } catch (IOException e) {
            Log.e(TAG, "Failed to read keybox file", e);
            Toast.makeText(getContext(), R.string.aurora_keybox_read_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** Apply already-validated XML. Returns false if validation fails. */
    public static boolean applyXmlIfValid(Context context, String xml) {
        if (xml == null || !validateXml(xml)) {
            return false;
        }
        applyXml(context, xml);
        return true;
    }

    private static void applyXml(Context context, String xml) {
        Settings.Secure.putString(context.getContentResolver(), KEYBOX_SECURE, xml);
        killGms(context);
    }

    /**
     * Download community keybox (blocking). Tries mirrors until one validates.
     * @return decoded XML, or null on failure
     */
    public static String fetchCommunityKeyboxXml() throws IOException {
        IOException last = null;
        for (String url : COMMUNITY_URLS) {
            try {
                byte[] raw = httpGet(url, MAX_DOWNLOAD_BYTES);
                String xml = decodeToXml(raw);
                if (xml != null && validateXml(xml)) {
                    return xml;
                }
                Log.w(TAG, "Community payload failed validation from " + url);
            } catch (IOException e) {
                last = e;
                Log.w(TAG, "Community fetch failed: " + url, e);
            }
        }
        if (last != null) {
            throw last;
        }
        return null;
    }

    /** Decode raw community / file bytes into AndroidAttestation XML text. */
    static String decodeToXml(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return null;
        }
        String asText = new String(raw, StandardCharsets.UTF_8).trim();
        if (looksLikeKeyboxXml(asText)) {
            return asText;
        }
        // YuriKey / common: base64(XML)
        try {
            byte[] decoded = Base64.decode(asText.replaceAll("\\s+", ""), Base64.DEFAULT);
            String xml = new String(decoded, StandardCharsets.UTF_8).trim();
            if (looksLikeKeyboxXml(xml)) {
                return xml;
            }
        } catch (IllegalArgumentException ignored) {
        }
        // Tricky-Addon style: hex(base64(XML)) when present
        try {
            String hex = asText.replaceAll("\\s+", "");
            if (hex.matches("(?i)[0-9a-f]+") && (hex.length() % 2) == 0) {
                byte[] hexBytes = hexToBytes(hex);
                String inner = new String(hexBytes, StandardCharsets.UTF_8).trim();
                if (looksLikeKeyboxXml(inner)) {
                    return inner;
                }
                byte[] b64 = Base64.decode(inner.replaceAll("\\s+", ""), Base64.DEFAULT);
                String xml = new String(b64, StandardCharsets.UTF_8).trim();
                if (looksLikeKeyboxXml(xml)) {
                    return xml;
                }
            }
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }

    private static boolean looksLikeKeyboxXml(String s) {
        return s != null
                && (s.contains("<AndroidAttestation") || s.contains("<NumberOfKeyboxes"));
    }

    private static byte[] httpGet(String urlStr, int maxBytes) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "AuroraAOSP-KeyboxFetch/1.0");
        try {
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code + " for " + urlStr);
            }
            try (InputStream in = conn.getInputStream()) {
                return readLimited(in, maxBytes);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static byte[] readLimited(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) {
                throw new IOException("Download exceeds " + maxBytes + " bytes");
            }
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private static byte[] hexToBytes(String hex) {
        int len = hex.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            out[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                    + Character.digit(hex.charAt(i + 1), 16));
        }
        return out;
    }

    static void killGms(Context context) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) {
                return;
            }
            am.forceStopPackage("com.android.vending");
            am.forceStopPackage("com.google.android.gms.unstable");
            am.forceStopPackage("com.google.android.gms");
            am.forceStopPackage("com.google.android.rkpdapp");
        } catch (Throwable t) {
            Log.w(TAG, "killGms failed", t);
        }
    }

    static boolean validateXml(String xml) {
        boolean hasEcdsaKey = false, hasRsaKey = false;
        boolean hasEcdsaPrivKey = false, hasRsaPrivKey = false;
        int ecdsaCertCount = 0, rsaCertCount = 0;
        int numberOfKeyboxes = -1;

        try {
            XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
            parser.setInput(new StringReader(xml));

            String currentAlg = null;

            for (int eventType = parser.next(); eventType != XmlPullParser.END_DOCUMENT; eventType = parser.next()) {
                if (eventType == XmlPullParser.START_TAG) {
                    String name = parser.getName();
                    switch (name) {
                        case "NumberOfKeyboxes":
                            parser.next();
                            if (parser.getEventType() == XmlPullParser.TEXT) {
                                try {
                                    numberOfKeyboxes = Integer.parseInt(parser.getText().trim());
                                } catch (NumberFormatException e) {
                                    numberOfKeyboxes = -1;
                                }
                            }
                            break;

                        case "Key":
                            currentAlg = parser.getAttributeValue(null, "algorithm");
                            if ("ecdsa".equalsIgnoreCase(currentAlg)) {
                                hasEcdsaKey = true;
                            } else if ("rsa".equalsIgnoreCase(currentAlg)) {
                                hasRsaKey = true;
                            } else {
                                currentAlg = null;
                            }
                            break;

                        case "PrivateKey": {
                            String format = parser.getAttributeValue(null, "format");
                            if (!"pem".equalsIgnoreCase(format)) {
                                Log.w(TAG, "Invalid or missing format for PrivateKey");
                                return false;
                            }
                            if ("ecdsa".equalsIgnoreCase(currentAlg)) {
                                hasEcdsaPrivKey = true;
                            } else if ("rsa".equalsIgnoreCase(currentAlg)) {
                                hasRsaPrivKey = true;
                            }
                            break;
                        }

                        case "Certificate": {
                            String format = parser.getAttributeValue(null, "format");
                            if (!"pem".equalsIgnoreCase(format)) {
                                Log.w(TAG, "Invalid or missing format for Certificate");
                                return false;
                            }
                            if ("ecdsa".equalsIgnoreCase(currentAlg)) {
                                ecdsaCertCount++;
                            } else if ("rsa".equalsIgnoreCase(currentAlg)) {
                                rsaCertCount++;
                            }
                            break;
                        }
                    }
                } else if (eventType == XmlPullParser.END_TAG && "Key".equals(parser.getName())) {
                    currentAlg = null;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "XML validation failed", e);
            return false;
        }

        return numberOfKeyboxes == 1
                && hasEcdsaKey && hasEcdsaPrivKey && ecdsaCertCount >= 1
                && hasRsaKey && hasRsaPrivKey && rsaCertCount >= 1;
    }
}
