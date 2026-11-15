// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.UserHandle;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Package identities are persisted; Linux UIDs are resolved again for each activation. */
final class ProxyPolicy {
    static final int MAX_BYTES = 256 * 1024;
    private static final int MAX_RULES = 4096;
    private static final Set<String> ACTIONS = Set.of("direct", "proxy", "block");
    final String mode;
    final Map<String, String> packages;

    private ProxyPolicy(String mode, Map<String, String> packages) {
        this.mode = mode;
        this.packages = Collections.unmodifiableMap(new TreeMap<>(packages));
    }

    static ProxyPolicy parse(byte[] raw) throws IOException {
        if (raw == null || raw.length == 0 || raw.length > MAX_BYTES) throw new IOException("Invalid policy size");
        try {
            final String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(raw)).toString();
            final org.json.JSONTokener parser = new org.json.JSONTokener(text);
            final Object value = parser.nextValue();
            if (!(value instanceof JSONObject) || parser.nextClean() != 0) {
                throw new IOException("Expected one proxy policy object");
            }
            final JSONObject root = (JSONObject) value;
            requireKeys(root, Set.of("version", "mode", "packages"));
            if (!(root.get("version") instanceof Integer) || root.getInt("version") != 1) {
                throw new IOException("Unsupported proxy policy version");
            }
            final String mode = strictString(root, "mode");
            if (!mode.equals("default-direct") && !mode.equals("default-proxy")) {
                throw new IOException("Invalid default proxy action");
            }
            final JSONArray rules = root.getJSONArray("packages");
            if (rules.length() > MAX_RULES) throw new IOException("Too many proxy rules");
            final Map<String, String> packages = new TreeMap<>();
            for (int i = 0; i < rules.length(); i++) {
                final JSONObject rule = rules.getJSONObject(i);
                requireKeys(rule, Set.of("package", "action"));
                final String name = strictString(rule, "package");
                final String action = strictString(rule, "action");
                if (!name.matches("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+")
                        || name.length() > 255 || !ACTIONS.contains(action)
                        || packages.putIfAbsent(name, action) != null) {
                    throw new IOException("Invalid or duplicate application proxy rule");
                }
            }
            return new ProxyPolicy(mode, packages);
        } catch (JSONException invalid) {
            throw new IOException("Invalid application proxy policy", invalid);
        }
    }

    static ProxyPolicy create(String mode, Map<String, String> packages) throws IOException {
        try {
            return parse(new ProxyPolicy(mode, packages).encode());
        } catch (JSONException invalid) {
            throw new IOException("Invalid application proxy policy", invalid);
        }
    }

    ProxyPolicy withMode(String mode) throws IOException {
        return create(mode, packages);
    }

    byte[] encode() throws JSONException {
        final JSONArray rules = new JSONArray();
        for (var entry : packages.entrySet()) {
            rules.put(new JSONObject().put("package", entry.getKey()).put("action", entry.getValue()));
        }
        return new JSONObject().put("version", 1).put("mode", mode)
                .put("packages", rules).toString().getBytes(StandardCharsets.UTF_8);
    }

    /** The network owner supplies dedicated core and interconnect UIDs as exemptions. */
    Resolved resolve(Context userContext, Set<Integer> exemptUIDs) throws IOException {
        final PackageManager manager = userContext.getPackageManager();
        final int userId = userContext.getUserId();
        final Set<Integer> exempt = new HashSet<>(exemptUIDs);
        exempt.add(userContext.getApplicationInfo().uid);
        final TreeMap<Integer, String> explicit = new TreeMap<>();
        final Map<Integer, List<String>> aliases = new HashMap<>();
        for (var rule : packages.entrySet()) {
            final ApplicationInfo app;
            try {
                app = manager.getApplicationInfo(rule.getKey(), 0);
            } catch (PackageManager.NameNotFoundException removed) {
                // Fail the activation; do not keep using a stale UID after uninstall/reinstall.
                throw new IOException("A selected proxy application is no longer installed");
            }
            if (!app.enabled || !isApplicationUID(app.uid, userId)) {
                throw new IOException("A selected application cannot use per-app proxy routing");
            }
            if (exempt.contains(app.uid) && !rule.getValue().equals("direct")) {
                throw new IOException("The proxy core and interconnect must remain direct");
            }
            final String previous = explicit.putIfAbsent(app.uid, rule.getValue());
            if (previous != null && !previous.equals(rule.getValue())) {
                throw new IOException("Applications sharing a UID require the same proxy action");
            }
            // Also show unselected aliases. UID routing affects all packages in a shared UID.
            if (!aliases.containsKey(app.uid)) {
                final String[] names = manager.getPackagesForUid(app.uid);
                if (names == null || names.length == 0) throw new IOException("Application UID disappeared");
                final var sorted = new ArrayList<>(List.of(names));
                Collections.sort(sorted);
                aliases.put(app.uid, List.copyOf(sorted));
            }
        }
        final Set<Integer> installed = new java.util.TreeSet<>();
        for (ApplicationInfo app : manager.getInstalledApplications(0)) {
            if (app.enabled && isApplicationUID(app.uid, userId) && !exempt.contains(app.uid)) {
                installed.add(app.uid);
            }
        }
        if (installed.size() > MAX_RULES) throw new IOException("Too many installed application UIDs");
        return new Resolved(mode, explicit, installed, aliases);
    }

    private static boolean isApplicationUID(int uid, int userId) {
        final int appId = UserHandle.getAppId(uid);
        return UserHandle.getUserId(uid) == userId && appId >= 10000 && appId <= 19999;
    }

    private static String strictString(JSONObject object, String name) throws JSONException, IOException {
        final Object value = object.get(name);
        if (!(value instanceof String)) throw new IOException("Expected proxy policy string");
        return (String) value;
    }

    private static void requireKeys(JSONObject object, Set<String> expected) throws IOException {
        final Set<String> keys = new HashSet<>();
        object.keys().forEachRemaining(keys::add);
        if (!keys.equals(expected)) throw new IOException("Unexpected proxy policy fields");
    }

    static final class Resolved {
        final String mode;
        final Map<Integer, String> actions;
        final Set<Integer> installedUIDs;
        final Map<Integer, List<String>> sharedPackages;

        Resolved(String mode, Map<Integer, String> actions, Set<Integer> installed,
                Map<Integer, List<String>> aliases) {
            this.mode = mode;
            this.actions = Collections.unmodifiableMap(new TreeMap<>(actions));
            installedUIDs = Collections.unmodifiableSet(new java.util.TreeSet<>(installed));
            sharedPackages = Map.copyOf(aliases);
        }

        byte[] uidPolicy() throws JSONException {
            final JSONArray rules = new JSONArray();
            for (var entry : actions.entrySet()) {
                rules.put(new JSONObject().put("uid", entry.getKey()).put("action", entry.getValue()));
            }
            return new JSONObject().put("version", 1).put("mode", mode)
                    .put("rules", rules).toString().getBytes(StandardCharsets.UTF_8);
        }
    }
}
