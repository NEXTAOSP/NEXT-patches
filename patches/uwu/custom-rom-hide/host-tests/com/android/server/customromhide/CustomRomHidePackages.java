/*
 * Copyright (C) 2026 AuroraAOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.server.customromhide;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Parses and serializes the per-user Custom ROM Hide enable list.
 * The stored value is a colon-separated, deduplicated, stably sorted set of
 * normalized package names. This class has no Android framework dependency so
 * host-side tests can compile it with javac.
 */
public final class CustomRomHidePackages {
    public static final String SETTING_KEY = "aurora_custom_rom_hide_packages";
    public static final char SEPARATOR = ':';

    private static final Pattern PACKAGE_NAME =
            Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");

    public static final class ParseResult {
        public final boolean parseFailed;
        public final List<String> packages;

        ParseResult(boolean parseFailed, List<String> packages) {
            this.parseFailed = parseFailed;
            this.packages = packages;
        }
    }

    private CustomRomHidePackages() {}

    /**
     * Normalizes a package name. Returns null when the name is unusable
     * (blank, contains the list separator, or is not a package name).
     */
    public static String normalize(String packageName) {
        if (packageName == null) {
            return null;
        }
        String trimmed = packageName.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.indexOf(SEPARATOR) >= 0 || trimmed.indexOf('/') >= 0
                || trimmed.indexOf('\0') >= 0 || trimmed.indexOf(' ') >= 0) {
            return null;
        }
        if (!PACKAGE_NAME.matcher(trimmed).matches()) {
            return null;
        }
        return trimmed;
    }

    /**
     * Parses a stored setting value. A null or blank value is a valid empty
     * list (hide off). Any token that cannot be normalized causes parseFailed
     * so callers can fail closed instead of silently dropping unknown entries.
     */
    public static ParseResult parse(String raw) {
        if (raw == null || raw.isEmpty() || raw.trim().isEmpty()) {
            return new ParseResult(false, Collections.emptyList());
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        boolean failed = false;
        String[] parts = raw.split(String.valueOf(SEPARATOR), -1);
        for (String part : parts) {
            if (part == null || part.isEmpty()) {
                continue;
            }
            // Tokens that are only whitespace were not a stored package.
            if (part.trim().isEmpty()) {
                continue;
            }
            String normalized = normalize(part);
            if (normalized == null) {
                failed = true;
                continue;
            }
            unique.add(normalized);
        }
        if (failed) {
            return new ParseResult(true, Collections.emptyList());
        }
        List<String> sorted = new ArrayList<>(unique);
        Collections.sort(sorted);
        return new ParseResult(false, Collections.unmodifiableList(sorted));
    }

    public static String serialize(Collection<String> packages) {
        if (packages == null || packages.isEmpty()) {
            return null;
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String packageName : packages) {
            String normalized = normalize(packageName);
            if (normalized != null) {
                unique.add(normalized);
            }
        }
        if (unique.isEmpty()) {
            return null;
        }
        List<String> sorted = new ArrayList<>(unique);
        Collections.sort(sorted);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            if (i > 0) {
                builder.append(SEPARATOR);
            }
            builder.append(sorted.get(i));
        }
        return builder.toString();
    }
}
