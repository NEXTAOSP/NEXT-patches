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
import java.util.Set;

/**
 * Pure decision logic for Custom ROM Hide enablement. Failures and unproven
 * identities stay disabled. Shared UID members enable only when every relevant
 * member is explicitly selected.
 */
public final class CustomRomHideDecision {
    public enum Outcome {
        ENABLED,
        DISABLED_EMPTY_LIST,
        DISABLED_NOT_SELECTED,
        DISABLED_SHARED_UID_CONFLICT,
        DISABLED_ISOLATED_OR_SANDBOX,
        DISABLED_UNPROVEN_IDENTITY,
        DISABLED_SYSTEM_PROCESS,
        DISABLED_FAIL_CLOSED
    }

    public static final class Request {
        public final boolean configReadable;
        public final boolean parseFailed;
        public final boolean serviceReady;
        public final boolean isolated;
        public final boolean sdkSandbox;
        public final boolean webViewZygote;
        public final boolean startChildZygote;
        public final boolean systemOrShellOrInstaller;
        public final String packageName;
        public final int userId;
        public final int uid;
        public final List<String> packagesForUid;
        public final boolean packagesForUidResolved;
        public final Set<String> selectedPackagesForUser;

        public Request(boolean configReadable, boolean parseFailed, boolean serviceReady,
                boolean isolated, boolean sdkSandbox, boolean webViewZygote,
                boolean startChildZygote, boolean systemOrShellOrInstaller,
                String packageName, int userId, int uid, List<String> packagesForUid,
                boolean packagesForUidResolved, Set<String> selectedPackagesForUser) {
            this.configReadable = configReadable;
            this.parseFailed = parseFailed;
            this.serviceReady = serviceReady;
            this.isolated = isolated;
            this.sdkSandbox = sdkSandbox;
            this.webViewZygote = webViewZygote;
            this.startChildZygote = startChildZygote;
            this.systemOrShellOrInstaller = systemOrShellOrInstaller;
            this.packageName = packageName;
            this.userId = userId;
            this.uid = uid;
            this.packagesForUid = packagesForUid;
            this.packagesForUidResolved = packagesForUidResolved;
            this.selectedPackagesForUser = selectedPackagesForUser;
        }
    }

    public static final class SharedUidConflict {
        public final int userId;
        public final int uid;
        public final List<String> selectedMembers;
        public final List<String> unselectedMembers;

        public SharedUidConflict(int userId, int uid, List<String> selectedMembers,
                List<String> unselectedMembers) {
            this.userId = userId;
            this.uid = uid;
            this.selectedMembers = selectedMembers;
            this.unselectedMembers = unselectedMembers;
        }
    }

    private CustomRomHideDecision() {}

    public static Outcome evaluate(Request request) {
        if (request == null || !request.serviceReady || !request.configReadable
                || request.parseFailed) {
            return Outcome.DISABLED_FAIL_CLOSED;
        }
        if (request.startChildZygote || request.webViewZygote || request.isolated
                || request.sdkSandbox) {
            return Outcome.DISABLED_ISOLATED_OR_SANDBOX;
        }
        if (request.systemOrShellOrInstaller) {
            return Outcome.DISABLED_SYSTEM_PROCESS;
        }
        String packageName = CustomRomHidePackages.normalize(request.packageName);
        if (packageName == null) {
            return Outcome.DISABLED_UNPROVEN_IDENTITY;
        }
        if (!request.packagesForUidResolved || request.packagesForUid == null) {
            return Outcome.DISABLED_FAIL_CLOSED;
        }
        List<String> members = normalizeAll(request.packagesForUid);
        if (members.isEmpty() || !members.contains(packageName)) {
            return Outcome.DISABLED_UNPROVEN_IDENTITY;
        }
        Set<String> selected = request.selectedPackagesForUser == null
                ? Collections.emptySet() : request.selectedPackagesForUser;
        if (selected.isEmpty()) {
            return Outcome.DISABLED_EMPTY_LIST;
        }
        if (members.size() == 1) {
            return selected.contains(packageName)
                    ? Outcome.ENABLED : Outcome.DISABLED_NOT_SELECTED;
        }
        List<String> selectedMembers = new ArrayList<>();
        List<String> unselectedMembers = new ArrayList<>();
        for (String member : members) {
            if (selected.contains(member)) {
                selectedMembers.add(member);
            } else {
                unselectedMembers.add(member);
            }
        }
        if (selectedMembers.isEmpty()) {
            return Outcome.DISABLED_NOT_SELECTED;
        }
        if (!unselectedMembers.isEmpty()) {
            return Outcome.DISABLED_SHARED_UID_CONFLICT;
        }
        return Outcome.ENABLED;
    }

    /**
     * A shared UID is in conflict when at least one member is selected and at
     * least one installed member is not. Hide stays off for the whole UID.
     */
    public static List<SharedUidConflict> findSharedUidConflicts(int userId, int uid,
            Collection<String> packagesForUid, Set<String> selectedPackagesForUser) {
        List<String> members = normalizeAll(packagesForUid);
        if (members.size() <= 1) {
            return Collections.emptyList();
        }
        Set<String> selected = selectedPackagesForUser == null
                ? Collections.emptySet() : selectedPackagesForUser;
        List<String> selectedMembers = new ArrayList<>();
        List<String> unselectedMembers = new ArrayList<>();
        for (String member : members) {
            if (selected.contains(member)) {
                selectedMembers.add(member);
            } else {
                unselectedMembers.add(member);
            }
        }
        if (selectedMembers.isEmpty() || unselectedMembers.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.singletonList(
                new SharedUidConflict(userId, uid, selectedMembers, unselectedMembers));
    }

    private static List<String> normalizeAll(Collection<String> packages) {
        if (packages == null || packages.isEmpty()) {
            return Collections.emptyList();
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String packageName : packages) {
            String normalized = CustomRomHidePackages.normalize(packageName);
            if (normalized != null) {
                unique.add(normalized);
            }
        }
        List<String> sorted = new ArrayList<>(unique);
        Collections.sort(sorted);
        return sorted;
    }
}
