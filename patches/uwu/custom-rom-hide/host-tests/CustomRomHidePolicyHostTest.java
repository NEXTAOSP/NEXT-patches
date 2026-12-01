/*
 * Copyright (C) 2026 AuroraAOSP
 *
 * Host-side tests for Custom ROM Hide list parsing and enablement decisions.
 * Compile against the framework-free policy classes; do not require an Android build.
 */
import com.android.server.customromhide.CustomRomHideDecision;
import com.android.server.customromhide.CustomRomHideDecision.Outcome;
import com.android.server.customromhide.CustomRomHideDecision.Request;
import com.android.server.customromhide.CustomRomHideDecision.SharedUidConflict;
import com.android.server.customromhide.CustomRomHidePackages;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class CustomRomHidePolicyHostTest {
    private static int failures = 0;

    public static void main(String[] args) {
        testParseEmptyAndNull();
        testParseDedupAndSort();
        testParseRejectsSeparatorTokens();
        testSerializeStable();
        testEmptyListIsOff();
        testSelectADoesNotAffectB();
        testUserIsolation();
        testSharedUidConflictOff();
        testSharedUidAllSelectedEnables();
        testFailClosed();
        testIsolatedAndSandboxOff();
        testUnprovenIdentityOff();
        if (failures > 0) {
            System.err.println("FAILED: " + failures + " assertion(s)");
            System.exit(1);
        }
        System.out.println("PASS: list parsing, user isolation, shared-UID conflict=off,"
                + " fail-closed, select A does not affect B");
    }

    private static void testParseEmptyAndNull() {
        CustomRomHidePackages.ParseResult empty = CustomRomHidePackages.parse(null);
        assertFalse("null parse failed", empty.parseFailed);
        assertTrue("null not empty", empty.packages.isEmpty());
        empty = CustomRomHidePackages.parse("");
        assertFalse("empty parse failed", empty.parseFailed);
        assertTrue("empty not empty list", empty.packages.isEmpty());
        empty = CustomRomHidePackages.parse("   ");
        assertFalse("blank parse failed", empty.parseFailed);
        assertTrue("blank not empty list", empty.packages.isEmpty());
    }

    private static void testParseDedupAndSort() {
        CustomRomHidePackages.ParseResult parsed =
                CustomRomHidePackages.parse("com.b.app:com.a.app:com.a.app:");
        assertFalse("dedup parse failed", parsed.parseFailed);
        assertEquals("dedup size", 2, parsed.packages.size());
        assertEquals("sort 0", "com.a.app", parsed.packages.get(0));
        assertEquals("sort 1", "com.b.app", parsed.packages.get(1));
    }

    private static void testParseRejectsSeparatorTokens() {
        CustomRomHidePackages.ParseResult parsed =
                CustomRomHidePackages.parse("com.ok.app:not a package:com.other.app");
        assertTrue("bad token should fail closed", parsed.parseFailed);
        assertTrue("failed parse must not expose a partial list", parsed.packages.isEmpty());
        assertEquals("normalize space", null, CustomRomHidePackages.normalize("com bad"));
        assertEquals("normalize colon", null, CustomRomHidePackages.normalize("com:bad"));
        assertEquals("normalize short", null, CustomRomHidePackages.normalize("com"));
    }

    private static void testSerializeStable() {
        String first = CustomRomHidePackages.serialize(
                Arrays.asList("com.z.app", "com.a.app", "com.z.app", " "));
        String second = CustomRomHidePackages.serialize(
                Arrays.asList("com.a.app", "com.z.app"));
        assertEquals("serialize stable", first, second);
        assertEquals("serialize value", "com.a.app:com.z.app", first);
        assertEquals("serialize empty", null,
                CustomRomHidePackages.serialize(Collections.emptyList()));
    }

    private static void testEmptyListIsOff() {
        Outcome out = evaluate(req()
                .selected()
                .packagesForUid("com.bank.app")
                .packageName("com.bank.app")
                .build());
        assertEquals("empty list", Outcome.DISABLED_EMPTY_LIST, out);
    }

    private static void testSelectADoesNotAffectB() {
        Outcome forA = evaluate(req()
                .selected("com.bank.a")
                .packagesForUid("com.bank.a")
                .packageName("com.bank.a")
                .build());
        Outcome forB = evaluate(req()
                .selected("com.bank.a")
                .packagesForUid("com.game.b")
                .packageName("com.game.b")
                .build());
        assertEquals("A enabled", Outcome.ENABLED, forA);
        assertEquals("B not selected", Outcome.DISABLED_NOT_SELECTED, forB);
    }

    private static void testUserIsolation() {
        Outcome mainUser = evaluate(req()
                .userId(0)
                .uid(10000)
                .selected("com.bank.app")
                .packagesForUid("com.bank.app")
                .packageName("com.bank.app")
                .build());
        Outcome workProfile = evaluate(req()
                .userId(10)
                .uid(10 * 100000 + 10000)
                .selected() // work profile list is empty
                .packagesForUid("com.bank.app")
                .packageName("com.bank.app")
                .build());
        assertEquals("main user enabled", Outcome.ENABLED, mainUser);
        assertEquals("work profile isolated", Outcome.DISABLED_EMPTY_LIST, workProfile);
    }

    private static void testSharedUidConflictOff() {
        Outcome conflict = evaluate(req()
                .selected("com.share.one")
                .packagesForUid("com.share.one", "com.share.two")
                .packageName("com.share.one")
                .build());
        assertEquals("partial shared uid", Outcome.DISABLED_SHARED_UID_CONFLICT, conflict);
        List<SharedUidConflict> conflicts = CustomRomHideDecision.findSharedUidConflicts(
                0, 10001, Arrays.asList("com.share.one", "com.share.two"),
                set("com.share.one"));
        assertEquals("conflict count", 1, conflicts.size());
        assertEquals("unselected member", "com.share.two",
                conflicts.get(0).unselectedMembers.get(0));
    }

    private static void testSharedUidAllSelectedEnables() {
        Outcome enabled = evaluate(req()
                .selected("com.share.two", "com.share.one")
                .packagesForUid("com.share.one", "com.share.two")
                .packageName("com.share.two")
                .build());
        assertEquals("all members selected", Outcome.ENABLED, enabled);
    }

    private static void testFailClosed() {
        assertEquals("unreadable", Outcome.DISABLED_FAIL_CLOSED,
                evaluate(req().configReadable(false).selected("com.bank.app")
                        .packagesForUid("com.bank.app").packageName("com.bank.app").build()));
        assertEquals("parse failed", Outcome.DISABLED_FAIL_CLOSED,
                evaluate(req().parseFailed(true).selected("com.bank.app")
                        .packagesForUid("com.bank.app").packageName("com.bank.app").build()));
        assertEquals("service not ready", Outcome.DISABLED_FAIL_CLOSED,
                evaluate(req().serviceReady(false).selected("com.bank.app")
                        .packagesForUid("com.bank.app").packageName("com.bank.app").build()));
        assertEquals("uid resolve failed", Outcome.DISABLED_FAIL_CLOSED,
                evaluate(req().selected("com.bank.app").packageName("com.bank.app")
                        .packagesForUidResolved(false).build()));
    }

    private static void testIsolatedAndSandboxOff() {
        assertEquals("isolated", Outcome.DISABLED_ISOLATED_OR_SANDBOX,
                evaluate(req().isolated(true).selected("com.bank.app")
                        .packagesForUid("com.bank.app").packageName("com.bank.app").build()));
        assertEquals("sandbox", Outcome.DISABLED_ISOLATED_OR_SANDBOX,
                evaluate(req().sdkSandbox(true).selected("com.bank.app")
                        .packagesForUid("com.bank.app").packageName("com.bank.app").build()));
        assertEquals("webview", Outcome.DISABLED_ISOLATED_OR_SANDBOX,
                evaluate(req().webViewZygote(true).selected("com.bank.app")
                        .packagesForUid("com.bank.app").packageName("com.bank.app").build()));
        assertEquals("child zygote", Outcome.DISABLED_ISOLATED_OR_SANDBOX,
                evaluate(req().startChildZygote(true).selected("com.bank.app")
                        .packagesForUid("com.bank.app").packageName("com.bank.app").build()));
        assertEquals("shell", Outcome.DISABLED_SYSTEM_PROCESS,
                evaluate(req().systemOrShellOrInstaller(true).selected("com.android.shell")
                        .packagesForUid("com.android.shell").packageName("com.android.shell")
                        .build()));
    }

    private static void testUnprovenIdentityOff() {
        assertEquals("missing package", Outcome.DISABLED_UNPROVEN_IDENTITY,
                evaluate(req().selected("com.bank.app").packagesForUid("com.bank.app")
                        .packageName(null).build()));
        assertEquals("package not in uid", Outcome.DISABLED_UNPROVEN_IDENTITY,
                evaluate(req().selected("com.bank.app").packagesForUid("com.other.app")
                        .packageName("com.bank.app").build()));
    }

    private static Outcome evaluate(Request request) {
        return CustomRomHideDecision.evaluate(request);
    }

    private static Set<String> set(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    private static void assertTrue(String label, boolean value) {
        if (!value) {
            fail(label + ": expected true");
        }
    }

    private static void assertFalse(String label, boolean value) {
        if (value) {
            fail(label + ": expected false");
        }
    }

    private static void assertEquals(String label, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            fail(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertEquals(String label, int expected, int actual) {
        if (expected != actual) {
            fail(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void fail(String message) {
        failures++;
        System.err.println("ASSERT: " + message);
    }

    private static Builder req() {
        return new Builder();
    }

    private static final class Builder {
        private boolean configReadable = true;
        private boolean parseFailed = false;
        private boolean serviceReady = true;
        private boolean isolated = false;
        private boolean sdkSandbox = false;
        private boolean webViewZygote = false;
        private boolean startChildZygote = false;
        private boolean systemOrShellOrInstaller = false;
        private String packageName = "com.bank.app";
        private int userId = 0;
        private int uid = 10000;
        private List<String> packagesForUid = Collections.singletonList("com.bank.app");
        private boolean packagesForUidResolved = true;
        private Set<String> selected = Collections.emptySet();

        Builder configReadable(boolean value) { configReadable = value; return this; }
        Builder parseFailed(boolean value) { parseFailed = value; return this; }
        Builder serviceReady(boolean value) { serviceReady = value; return this; }
        Builder isolated(boolean value) { isolated = value; return this; }
        Builder sdkSandbox(boolean value) { sdkSandbox = value; return this; }
        Builder webViewZygote(boolean value) { webViewZygote = value; return this; }
        Builder startChildZygote(boolean value) { startChildZygote = value; return this; }
        Builder systemOrShellOrInstaller(boolean value) {
            systemOrShellOrInstaller = value;
            return this;
        }
        Builder packageName(String value) { packageName = value; return this; }
        Builder userId(int value) { userId = value; return this; }
        Builder uid(int value) { uid = value; return this; }
        Builder packagesForUid(String... values) {
            packagesForUid = Arrays.asList(values);
            packagesForUidResolved = true;
            return this;
        }
        Builder packagesForUidResolved(boolean value) {
            packagesForUidResolved = value;
            if (!value) {
                packagesForUid = null;
            }
            return this;
        }
        Builder selected(String... values) {
            selected = set(values);
            return this;
        }
        Request build() {
            return new Request(configReadable, parseFailed, serviceReady, isolated, sdkSandbox,
                    webViewZygote, startChildZygote, systemOrShellOrInstaller, packageName,
                    userId, uid, packagesForUid, packagesForUidResolved, selected);
        }
    }
}
