package org.aliveclean;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Full PrismEngine (.prism) runtime client for pure Android SDK View hosts.
 *
 * Consumes content://org.prismengine.studio.theme/active.prism (with fallback to
 * /data/system/prism/active.prism and MD3 Expressive baseline), enforces SafeBootGuard,
 * resolves per-app overrides (apps/org.aliveclean/*), loads bundled .ttf/.otf fonts,
 * executes PrismTextPipeline rules, and live-recreates host activities on theme change.
 */
final class PrismThemeClient {
    static final Uri ACTIVE_URI = Uri.parse("content://org.prismengine.studio.theme/active.prism");
    static final String ACTION_THEME_CHANGED = "org.prismengine.action.THEME_CHANGED";
    private static final String SYSTEM_ACTIVE_DIR = "/data/system/prism";
    private static final String SAFE_MODE_FLAG = "safe_mode.flag";
    private static final int MAX_PACK_BYTES = 32 * 1024 * 1024;
    private static final int MAX_FAILURES = 2;

    static final String PALETTE_DYNAMIC = "Dynamic";
    static final String PALETTE_SEED = "Seed";
    static final String PALETTE_OLED = "Oled";
    static final String PALETTE_EXACT = "Exact";

    static final String SHELL_BOTTOM_BAR = "bottom_bar";
    static final String SHELL_FLOATING_CAPSULE = "floating_capsule";
    static final String SHELL_PANORAMA_PIVOT = "panorama_pivot";

    static final String COLLECTION_GROUPED_CARDS = "grouped_cards";
    static final String COLLECTION_VERTICAL_LIST = "vertical_list";
    static final String COLLECTION_TILE_GRID = "tile_grid";

    static final String CONTROL_EXPRESSIVE = "expressive";
    static final String CONTROL_ANGULAR_FLAT = "angular_flat";

    static final String OVERLAY_EXPRESSIVE = "expressive";
    static final String OVERLAY_FULL_BLEED_BAND = "full_bleed_band";

    private static volatile ResolvedPack cachedPack;
    private static volatile String cachedFingerprint = "";

    static final class ColorRoles {
        Integer primary, onPrimary;
        Integer background, onBackground;
        Integer surface, onSurface;
        Integer surfaceVariant, onSurfaceVariant;
    }

    static final class TextRule {
        final Pattern regex;
        final String replacement;
        final String scope;

        TextRule(Pattern regex, String replacement, String scope) {
            this.regex = regex;
            this.replacement = replacement;
            this.scope = scope;
        }
    }

    static final class ResolvedPack {
        final boolean external;
        final String fingerprint;
        final String id;
        final String name;

        // Appearance (tokens.json)
        final int seed;
        final String palette;
        final ColorRoles roles;
        final ColorRoles darkRoles;
        final float corner;
        final float gap;
        final float outerPadding;
        final float pivotTitleSize;
        final int headingWeight;
        final float tileTrackHeight;
        final float tilePressedCorner;
        final String label;
        final boolean showSectionHeading;
        final String defaultCase;
        final Map<String, String> scopeCases;
        final ArrayList<TextRule> textRules;
        final Typeface bodyFont;
        final Typeface displayFont;

        // Layout (archetype.json)
        final String shell;
        final String collection;
        final String controls;
        final String overlays;
        final int trackCount;

        // Motion (motion.json)
        final int durationMs;

        ResolvedPack(
                boolean external, String fingerprint, String id, String name,
                int seed, String palette, ColorRoles roles, ColorRoles darkRoles,
                float corner, float gap, float outerPadding, float pivotTitleSize,
                int headingWeight, float tileTrackHeight, float tilePressedCorner,
                String label, boolean showSectionHeading,
                String defaultCase, Map<String, String> scopeCases, ArrayList<TextRule> textRules,
                Typeface bodyFont, Typeface displayFont,
                String shell, String collection, String controls, String overlays, int trackCount,
                int durationMs) {
            this.external = external;
            this.fingerprint = fingerprint;
            this.id = id;
            this.name = name;
            this.seed = seed;
            this.palette = palette;
            this.roles = roles;
            this.darkRoles = darkRoles;
            this.corner = corner;
            this.gap = gap;
            this.outerPadding = outerPadding;
            this.pivotTitleSize = pivotTitleSize;
            this.headingWeight = headingWeight;
            this.tileTrackHeight = tileTrackHeight;
            this.tilePressedCorner = tilePressedCorner;
            this.label = label;
            this.showSectionHeading = showSectionHeading;
            this.defaultCase = defaultCase;
            this.scopeCases = scopeCases;
            this.textRules = textRules;
            this.bodyFont = bodyFont;
            this.displayFont = displayFont;
            this.shell = shell;
            this.collection = collection;
            this.controls = controls;
            this.overlays = overlays;
            this.trackCount = trackCount;
            this.durationMs = durationMs;
        }

        static ResolvedPack baseline() {
            return new ResolvedPack(
                    false, "baseline-md3e", "md3-expressive", "MD3 Expressive",
                    0xff4059a9, PALETTE_DYNAMIC, new ColorRoles(), new ColorRoles(),
                    20f, 8f, 16f, 36f,
                    700, 68f, 20f,
                    "", true,
                    "None", new HashMap<>(), new ArrayList<>(),
                    null, null,
                    SHELL_BOTTOM_BAR, COLLECTION_GROUPED_CARDS, CONTROL_EXPRESSIVE, OVERLAY_EXPRESSIVE, 4,
                    220);
        }

        String transformText(String input, String scope) {
            if (input == null || input.isEmpty()) return input;
            String out = input;
            for (TextRule rule : textRules) {
                if ("All".equalsIgnoreCase(rule.scope) || scope.equalsIgnoreCase(rule.scope)) {
                    out = rule.regex.matcher(out).replaceAll(rule.replacement);
                }
            }
            String mode = scopeCases.containsKey(scope) ? scopeCases.get(scope) : defaultCase;
            if ("Upper".equalsIgnoreCase(mode)) return out.toUpperCase(Locale.getDefault());
            if ("Lower".equalsIgnoreCase(mode)) return out.toLowerCase(Locale.getDefault());
            return out;
        }
    }

    /** Load active Prism theme pack synchronously (cached by SHA-256 fingerprint). */
    static ResolvedPack load(Context context) {
        Context app = context.getApplicationContext();
        File safeFlag = new File(SYSTEM_ACTIVE_DIR, SAFE_MODE_FLAG);
        if (safeFlag.exists()) return ResolvedPack.baseline();

        File guardFile = guardFile(app);
        if (readFailures(guardFile) >= MAX_FAILURES) {
            android.util.Log.w("OpenAlivePrism", "SafeBootGuard tripped; using MD3E baseline");
            return ResolvedPack.baseline();
        }

        byte[] bytes = readActivePackBytes(app);
        if (bytes == null || bytes.length == 0) {
            clearFailures(guardFile);
            cachedPack = ResolvedPack.baseline();
            cachedFingerprint = "baseline-md3e";
            return cachedPack;
        }

        String fp = sha256(bytes);
        ResolvedPack existing = cachedPack;
        if (existing != null && fp.equals(cachedFingerprint)) {
            return existing;
        }

        writeFailures(guardFile, readFailures(guardFile) + 1);
        try {
            ResolvedPack parsed = parsePack(app, bytes, fp);
            cachedPack = parsed;
            cachedFingerprint = fp;
            return parsed;
        } catch (Exception error) {
            android.util.Log.w("OpenAlivePrism", "Failed to parse active .prism pack; falling back to MD3E", error);
            return ResolvedPack.baseline();
        }
    }

    /** Mark current host frame stable to reset SafeBootGuard failure count. */
    static void markFirstFrameStable(Context context, View root) {
        if (root == null) {
            clearFailures(guardFile(context.getApplicationContext()));
            return;
        }
        root.post(() -> clearFailures(guardFile(context.getApplicationContext())));
    }

    /** Observe cross-process Prism theme publications and live-recreate the activity. */
    static final class Watcher implements AutoCloseable {
        private final Activity activity;
        private final Context app;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final String initialFingerprint;
        private final ContentObserver observer;
        private final BroadcastReceiver receiver;
        private boolean closed;

        Watcher(Activity activity, String initialFingerprint) {
            this.activity = activity;
            this.app = activity.getApplicationContext();
            this.initialFingerprint = initialFingerprint;
            this.observer = new ContentObserver(main) {
                @Override public void onChange(boolean selfChange) {
                    checkForUpdate(false);
                }
            };
            this.receiver = new BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent intent) {
                    if (intent != null && ACTION_THEME_CHANGED.equals(intent.getAction())) {
                        clearFailures(guardFile(app));
                        checkForUpdate(true);
                    }
                }
            };
            try {
                app.getContentResolver().registerContentObserver(ACTIVE_URI, false, observer);
            } catch (Exception ignored) {
            }
            try {
                IntentFilter filter = new IntentFilter(ACTION_THEME_CHANGED);
                if (Build.VERSION.SDK_INT >= 33) {
                    app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
                } else {
                    app.registerReceiver(receiver, filter);
                }
            } catch (Exception ignored) {
            }
        }

        private void checkForUpdate(boolean forceReset) {
            if (closed || activity.isFinishing() || activity.isDestroyed()) return;
            new Thread(() -> {
                if (forceReset) cachedFingerprint = "";
                ResolvedPack latest = load(app);
                if (!latest.fingerprint.equals(initialFingerprint)) {
                    main.post(() -> {
                        if (!closed && !activity.isFinishing() && !activity.isDestroyed()) {
                            activity.recreate();
                        }
                    });
                }
            }, "OpenAlivePrismWatch").start();
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            try { app.getContentResolver().unregisterContentObserver(observer); } catch (Exception ignored) {}
            try { app.unregisterReceiver(receiver); } catch (Exception ignored) {}
        }
    }

    private static byte[] readActivePackBytes(Context context) {
        try (InputStream in = context.getContentResolver().openInputStream(ACTIVE_URI)) {
            if (in != null) return readBounded(in);
        } catch (Exception ignored) {
        }
        File sysFile = new File(SYSTEM_ACTIVE_DIR, "active.prism");
        if (sysFile.isFile() && sysFile.canRead() && sysFile.length() <= MAX_PACK_BYTES) {
            try (InputStream in = new FileInputStream(sysFile)) {
                return readBounded(in);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static byte[] readBounded(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int total = 0;
        for (int n; (n = in.read(buf)) != -1;) {
            total += n;
            if (total > MAX_PACK_BYTES) throw new IOException("Prism pack exceeds 32 MiB limit");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static ResolvedPack parsePack(Context context, byte[] zipBytes, String fp) throws Exception {
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(zipBytes))) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null;) {
                if (e.isDirectory()) continue;
                String name = e.getName();
                if (name.contains("..") || name.startsWith("/")) continue;
                entries.put(name, readBounded(zis));
            }
        }

        JSONObject manifest = jsonEntry(entries, "manifest.json");
        if (manifest == null) throw new IOException("Missing manifest.json");
        String id = manifest.optString("id", "custom");
        String name = manifest.optString("name", id);

        String pkg = context.getPackageName();
        JSONObject tokens = jsonEntry(entries, "apps/" + pkg + "/tokens.json");
        if (tokens == null) tokens = jsonEntry(entries, "tokens.json");
        if (tokens == null) tokens = new JSONObject();

        JSONObject archetype = jsonEntry(entries, "apps/" + pkg + "/archetype.json");
        if (archetype == null) archetype = jsonEntry(entries, "archetype.json");
        if (archetype == null) archetype = new JSONObject();

        JSONObject motion = jsonEntry(entries, "apps/" + pkg + "/motion.json");
        if (motion == null) motion = jsonEntry(entries, "motion.json");

        int seed = parseColor(tokens.optString("seed", "#4059A9"), 0xff4059a9);
        String palette = tokens.optString("palette", PALETTE_DYNAMIC);
        ColorRoles roles = parseRoles(tokens.optJSONObject("roles"));
        ColorRoles darkRoles = parseRoles(tokens.optJSONObject("darkRoles"));

        float corner = clamp((float) tokens.optDouble("corner", 20.0), 0f, 48f);
        float gap = clamp((float) tokens.optDouble("gap", 8.0), 0f, 32f);
        float outerPadding = clamp((float) tokens.optDouble("outerPadding", 16.0), 0f, 48f);
        float pivotTitleSize = clamp((float) tokens.optDouble("pivotTitleSize", 44.0), 32f, 72f);
        int headingWeight = Math.max(100, Math.min(900, tokens.optInt("headingWeight", 600)));
        float tileTrackHeight = clamp((float) tokens.optDouble("tileTrackHeight", 64.0), 48f, 100f);
        float tilePressedCorner = clamp((float) tokens.optDouble("tilePressedCorner", corner), 0f, 48f);
        String label = tokens.optString("label", "");
        boolean showSectionHeading = tokens.optBoolean("showSectionHeading", true);

        String defaultCase = "None";
        Map<String, String> scopeCases = new HashMap<>();
        ArrayList<TextRule> textRules = new ArrayList<>();
        JSONObject textObj = tokens.optJSONObject("text");
        if (textObj != null) {
            defaultCase = textObj.optString("defaultCase", "None");
            JSONObject sc = textObj.optJSONObject("scopeCases");
            if (sc != null) {
                for (Iterator<String> it = sc.keys(); it.hasNext();) {
                    String k = it.next();
                    scopeCases.put(k, sc.optString(k, "None"));
                }
            }
            JSONArray rulesArr = textObj.optJSONArray("rules");
            if (rulesArr != null) {
                for (int i = 0; i < Math.min(rulesArr.length(), 16); i++) {
                    JSONObject r = rulesArr.optJSONObject(i);
                    if (r == null) continue;
                    String pat = r.optString("pattern", "");
                    if (pat.isEmpty()) continue;
                    try {
                        int flags = r.optBoolean("ignoreCase", false) ? Pattern.CASE_INSENSITIVE : 0;
                        textRules.add(new TextRule(
                                Pattern.compile(pat, flags),
                                r.optString("replacement", ""),
                                r.optString("scope", "All")));
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        Typeface bodyFont = resolveFont(context, entries, tokens.optString("font", ""));
        Typeface displayFont = resolveFont(context, entries, tokens.optString("displayFont", ""));

        String shell = archetype.optString("shell", SHELL_BOTTOM_BAR);
        String collection = archetype.optString("collection", COLLECTION_GROUPED_CARDS);
        String controls = archetype.optString("controls", CONTROL_EXPRESSIVE);
        String overlays = archetype.optString("overlays", OVERLAY_EXPRESSIVE);
        int trackCount = Math.max(4, Math.min(12, archetype.optInt("trackCount", 4)));

        int durationMs = 220;
        if (motion != null) {
            JSONObject params = motion.optJSONObject("parameters");
            if (params != null && params.has("durationMs")) {
                durationMs = Math.max(60, Math.min(800, params.optInt("durationMs", 220)));
            }
        }

        return new ResolvedPack(
                true, fp, id, name,
                seed, palette, roles, darkRoles,
                corner, gap, outerPadding, pivotTitleSize,
                headingWeight, tileTrackHeight, tilePressedCorner,
                label, showSectionHeading,
                defaultCase, scopeCases, textRules,
                bodyFont, displayFont,
                shell, collection, controls, overlays, trackCount,
                durationMs);
    }

    private static Typeface resolveFont(Context context, Map<String, byte[]> entries, String spec) {
        if (spec == null) return null;
        String s = spec.trim();
        if (s.isEmpty() || "default".equalsIgnoreCase(s)) return null;
        if ("sans".equalsIgnoreCase(s) || "sans-serif".equalsIgnoreCase(s)) return Typeface.SANS_SERIF;
        if ("serif".equalsIgnoreCase(s)) return Typeface.SERIF;
        if ("mono".equalsIgnoreCase(s) || "monospace".equalsIgnoreCase(s)) return Typeface.MONOSPACE;
        if ("cursive".equalsIgnoreCase(s)) return Typeface.create("cursive", Typeface.NORMAL);
        if (s.startsWith("resources/") && entries.containsKey(s)) {
            try {
                File dir = new File(context.getCacheDir(), "prism-fonts");
                if (!dir.isDirectory()) dir.mkdirs();
                String fileName = s.substring(s.lastIndexOf('/') + 1);
                File target = new File(dir, fileName);
                if (!target.isFile()) {
                    try (FileOutputStream fos = new FileOutputStream(target)) {
                        fos.write(entries.get(s));
                    }
                }
                return Typeface.createFromFile(target);
            } catch (Exception e) {
                android.util.Log.w("OpenAlivePrism", "Failed to load bundled font " + s, e);
            }
        }
        return null;
    }

    private static JSONObject jsonEntry(Map<String, byte[]> entries, String path) {
        byte[] data = entries.get(path);
        if (data == null) return null;
        try {
            return new JSONObject(new String(data, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    private static ColorRoles parseRoles(JSONObject obj) {
        ColorRoles r = new ColorRoles();
        if (obj == null) return r;
        r.primary = optColor(obj, "primary");
        r.onPrimary = optColor(obj, "onPrimary");
        r.background = optColor(obj, "background");
        r.onBackground = optColor(obj, "onBackground");
        r.surface = optColor(obj, "surface");
        r.onSurface = optColor(obj, "onSurface");
        r.surfaceVariant = optColor(obj, "surfaceVariant");
        r.onSurfaceVariant = optColor(obj, "onSurfaceVariant");
        return r;
    }

    private static Integer optColor(JSONObject obj, String key) {
        if (!obj.has(key) || obj.isNull(key)) return null;
        String val = obj.optString(key, "");
        if (!val.matches("#[0-9a-fA-F]{6}")) return null;
        return Color.parseColor(val);
    }

    private static int parseColor(String value, int fallback) {
        if (value != null && value.matches("#[0-9a-fA-F]{6}")) {
            return Color.parseColor(value);
        }
        return fallback;
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static File guardFile(Context app) {
        return new File(new File(app.getNoBackupFilesDir(), "prism-guard"), "boot_failures.txt");
    }

    private static int readFailures(File file) {
        if (!file.isFile()) return 0;
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] b = readBounded(in);
            return Math.max(0, Integer.parseInt(new String(b, StandardCharsets.UTF_8).trim()));
        } catch (Exception e) {
            return 0;
        }
    }

    private static void writeFailures(File file, int count) {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.isDirectory()) parent.mkdirs();
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(String.valueOf(count).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    private static void clearFailures(File file) {
        try {
            if (file.exists()) file.delete();
        } catch (Exception ignored) {
        }
    }

    private static String sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(data.length);
        }
    }
}
