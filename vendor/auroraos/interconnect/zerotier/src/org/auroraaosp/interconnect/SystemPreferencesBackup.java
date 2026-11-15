// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.ContentResolver;
import android.provider.Settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.json.JSONException;
import org.json.JSONObject;

/** Exports and restores explicit per-user display and Aurora/uwu preferences. */
final class SystemPreferencesBackup {
    static final String TYPE = "system-preferences";
    static final int MAX_BYTES = 4096;

    private SystemPreferencesBackup() {}

    // Only user experience preferences belong here; never export credentials or attestation data.
    private static final java.util.Map<String, Integer> SECURE_KEYS = java.util.Map.of(
            "uwu_qs_style", 1,
            "uwu_qs_brightness_slider_position", 1,
            "uwu_qs_show_brightness_slider", 2,
            "show_rotation_suggestions", 1,
            "clock_seconds", 1,
            "aurora_hide_network_activity", 1,
            "aurora_nfc_sounds_enabled", 1);

    record Values(String timeout, String fontScale, java.util.Map<String, String> secure) {
        Values {
            // Null means reset to the upstream default; Map.copyOf cannot preserve it.
            secure = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(secure));
        }
    }

    static byte[] exportPreferences(ContentResolver resolver) throws JSONException, IOException {
        final String timeout = Settings.System.getString(resolver, Settings.System.SCREEN_OFF_TIMEOUT);
        final String scale = Settings.System.getString(resolver, Settings.System.FONT_SCALE);
        final JSONObject secure = new JSONObject();
        for (String key : new java.util.TreeSet<>(SECURE_KEYS.keySet())) {
            final String value = Settings.Secure.getString(resolver, key);
            if (!validSecure(key, value)) throw new IOException("Invalid preference: " + key);
            secure.put(key, value == null ? JSONObject.NULL : value);
        }
        return new JSONObject().put("version", 2)
                .put("screen_timeout_ms", validTimeout(timeout) ? timeout : JSONObject.NULL)
                .put("font_scale", validScale(scale) ? scale : JSONObject.NULL)
                .put("secure", secure)
                .toString().getBytes(StandardCharsets.UTF_8);
    }

    static Values parse(byte[] data) throws IOException, JSONException {
        if (data.length > MAX_BYTES) throw new IOException("Preferences archive too large");
        final JSONObject json = new JSONObject(new String(data, StandardCharsets.UTF_8));
        final int version = json.getInt("version");
        if (version != 1 && version != 2) throw new IOException("Unknown preferences version");
        final String timeout = json.isNull("screen_timeout_ms") ? null
                : strictString(json, "screen_timeout_ms");
        final String scale = json.isNull("font_scale") ? null : strictString(json, "font_scale");
        final java.util.Map<String, String> secure = new java.util.TreeMap<>();
        if (version == 2) {
            final JSONObject object = json.getJSONObject("secure");
            final var keys = object.keys();
            while (keys.hasNext()) {
                final String key = keys.next();
                final Object raw = object.get(key);
                if (raw != JSONObject.NULL && !(raw instanceof String)) {
                    throw new IOException("Invalid preference type: " + key);
                }
                final String value = raw == JSONObject.NULL ? null : (String) raw;
                if (!SECURE_KEYS.containsKey(key) || !validSecure(key, value)) {
                    throw new IOException("Unsupported preference: " + key);
                }
                secure.put(key, value);
            }
        }
        if ((timeout != null && !validTimeout(timeout)) || (scale != null && !validScale(scale))
                || (timeout == null && scale == null && secure.isEmpty())) {
            throw new IOException("Invalid or empty preferences");
        }
        return new Values(timeout, scale, secure);
    }

    private record Change(boolean secure, String key, String value) {
        String read(ContentResolver resolver) {
            return secure ? Settings.Secure.getString(resolver, key)
                    : Settings.System.getString(resolver, key);
        }

        boolean write(ContentResolver resolver, String target) {
            return secure ? Settings.Secure.putString(resolver, key, target)
                    : Settings.System.putString(resolver, key, target);
        }
    }

    static void apply(ContentResolver resolver, Values values) throws IOException {
        final java.util.List<Change> changes = new java.util.ArrayList<>();
        if (values.timeout() != null) {
            changes.add(new Change(false, Settings.System.SCREEN_OFF_TIMEOUT, values.timeout()));
        }
        if (values.fontScale() != null) {
            changes.add(new Change(false, Settings.System.FONT_SCALE, values.fontScale()));
        }
        for (var entry : values.secure().entrySet()) {
            if (!SECURE_KEYS.containsKey(entry.getKey())
                    || !validSecure(entry.getKey(), entry.getValue())) {
                throw new IOException("Unsupported preference: " + entry.getKey());
            }
            changes.add(new Change(true, entry.getKey(), entry.getValue()));
        }
        // Capture every previous value before starting writes, including unset defaults.
        final java.util.List<String> previous = new java.util.ArrayList<>();
        for (Change change : changes) previous.add(change.read(resolver));
        int attempted = -1;
        try {
            for (int i = 0; i < changes.size(); i++) {
                attempted = i;
                if (!changes.get(i).write(resolver, changes.get(i).value())) {
                    throw new IOException("Could not restore preference: " + changes.get(i).key());
                }
            }
        } catch (IOException | RuntimeException error) {
            for (int i = attempted; i >= 0; i--) {
                try {
                    if (!changes.get(i).write(resolver, previous.get(i))) {
                        error.addSuppressed(new IOException(
                                "Could not roll back preference: " + changes.get(i).key()));
                    }
                } catch (RuntimeException rollback) {
                    error.addSuppressed(rollback);
                }
            }
            throw error;
        }
    }

    private static String strictString(JSONObject object, String key)
            throws IOException, JSONException {
        final Object raw = object.get(key);
        if (!(raw instanceof String)) throw new IOException("Invalid preference type: " + key);
        return (String) raw;
    }

    private static boolean validSecure(String key, String value) {
        if (value == null) return true;
        return value.matches("[0-2]") && Integer.parseInt(value) <= SECURE_KEYS.get(key);
    }

    private static boolean validTimeout(String value) {
        if (value == null || !value.matches("[0-9]{1,7}")) return false;
        final int timeout = Integer.parseInt(value);
        return timeout >= 5_000 && timeout <= 1_800_000;
    }

    private static boolean validScale(String value) {
        if (value == null || !value.matches("[0-9]{1,2}([.][0-9]{1,8})?")) return false;
        final float scale = Float.parseFloat(value);
        return scale >= 0.5f && scale <= 2.0f;
    }
}
