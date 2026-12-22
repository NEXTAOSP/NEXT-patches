#!/usr/bin/env python3
"""
NEXTAOSP AxSandbox System Integration & Wiring Engine
=====================================================
Wires AxionOS Sandbox (multi-user + NetworkPolicy enforcement + Prism UI app)
cleanly and idempotently into a NEXTAOSP (VoltageOS 17 / Android 17) source tree
without colliding with VoltageOS HideAppListCache, VoltageAppSpoofCache,
EnvHidePolicyService, or HideDeveloperStatusUtils.

Usage:
  ./scripts/apply-nextaosp-axsandbox.py --root /path/to/nextaosp --dry-run
  ./scripts/apply-nextaosp-axsandbox.py --root /path/to/nextaosp --apply
  ./scripts/apply-nextaosp-axsandbox.py --root /path/to/nextaosp --verify
"""

from __future__ import annotations

import argparse
import re
import shutil
import sys
from pathlib import Path
from typing import Callable, List, Tuple


STAGED_FILES = [
    "core/java/com/android/internal/app/HiddenNotificationInfo.aidl",
    "core/java/com/android/internal/app/HiddenNotificationInfo.java",
    "core/java/com/android/internal/app/IAppLockStateListener.aidl",
    "core/java/com/android/internal/app/IAppSessionListener.aidl",
    "core/java/com/android/internal/app/IHiddenNotificationListener.aidl",
    "packages/SystemUI/src/com/axion/applocker/AxAppLockerHelper.kt",
]


class PatchRunner:
    def __init__(self, root: Path, files_dir: Path, apply: bool) -> None:
        self.root = root
        self.files_dir = files_dir
        self.apply = apply
        self.warnings: List[str] = []
        self.applied_count = 0
        self.skipped_count = 0

    def log(self, tag: str, msg: str) -> None:
        print(f"[{tag}] {msg}")

    def warn(self, msg: str) -> None:
        self.warnings.append(msg)
        self.log("WARN", msg)

    def copy_staged_file(self, rel_fwb_path: str) -> None:
        src = self.files_dir / rel_fwb_path
        dst = self.root / "frameworks/base" / rel_fwb_path
        if not src.is_file():
            self.warn(f"Missing staged template: {src}")
            return
        if dst.is_file() and dst.read_bytes() == src.read_bytes():
            self.log("OK", f"Staged file up-to-date: frameworks/base/{rel_fwb_path}")
            self.skipped_count += 1
            return
        if self.apply:
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src, dst)
            self.log("COPY", f"frameworks/base/{rel_fwb_path}")
        else:
            self.log("PLAN-COPY", f"frameworks/base/{rel_fwb_path}")
        self.applied_count += 1

    def edit_file(
        self,
        rel_path: str,
        marker: str,
        transform: Callable[[str], Tuple[str, bool, str]],
        optional: bool = False,
    ) -> None:
        path = self.root / rel_path
        if not path.is_file():
            if optional:
                self.log("SKIP", f"Optional file not present: {rel_path}")
            else:
                self.warn(f"File not found: {rel_path}")
            return
        original = path.read_text(encoding="utf-8")
        if marker in original:
            self.log("OK", f"Already wired: {rel_path}")
            self.skipped_count += 1
            return
        updated, ok, detail = transform(original)
        if not ok:
            self.warn(f"{rel_path}: {detail}")
            return
        if updated == original:
            self.log("OK", f"No change needed: {rel_path}")
            self.skipped_count += 1
            return
        if self.apply:
            path.write_text(updated, encoding="utf-8")
            self.log("WIRE", f"{rel_path} ({detail})")
        else:
            self.log("PLAN-WIRE", f"{rel_path} ({detail})")
        self.applied_count += 1


def add_import(text: str, imp_line: str) -> str:
    if imp_line in text:
        return text
    matches = list(re.finditer(r"^import\s+[^;]+;\s*$", text, re.MULTILINE))
    if matches:
        pos = matches[-1].end()
        return text[:pos] + "\n" + imp_line + text[pos:]
    pkg = re.search(r"^package\s+[^;]+;\s*$", text, re.MULTILINE)
    if pkg:
        pos = pkg.end()
        return text[:pos] + "\n\n" + imp_line + text[pos:]
    return imp_line + "\n" + text


def add_kt_import(text: str, imp_line: str) -> str:
    if imp_line in text:
        return text
    matches = list(re.finditer(r"^import\s+[^\n]+$", text, re.MULTILINE))
    if matches:
        pos = matches[-1].end()
        return text[:pos] + "\n" + imp_line + text[pos:]
    return text


def insert_after(text: str, anchor: str, payload: str) -> Tuple[str, bool]:
    idx = text.find(anchor)
    if idx == -1:
        return text, False
    pos = idx + len(anchor)
    return text[:pos] + payload + text[pos:], True


def insert_before(text: str, anchor: str, payload: str) -> Tuple[str, bool]:
    idx = text.find(anchor)
    if idx == -1:
        return text, False
    return text[:idx] + payload + text[idx:], True


def replace_once(text: str, old: str, new: str) -> Tuple[str, bool]:
    if old not in text:
        return text, False
    return text.replace(old, new, 1), True


# ---------------------------------------------------------------------------
# 1. Manifest & Vendor
# ---------------------------------------------------------------------------

def wire_manifest(text: str) -> Tuple[str, bool, str]:
    changed = False
    if 'packages_apps_AxSandbox' not in text:
        t, ok = insert_after(
            text,
            '<project path="packages/apps/FeatherBrowser" name="packages_apps_FeatherBrowser" remote="vos" revision="17" />',
            '\n  <project path="packages/apps/AxSandbox" name="packages_apps_AxSandbox" remote="vos" revision="17" />',
        )
        if not ok:
            t, ok = insert_before(
                text,
                '<project path="packages/apps/EmergencyInfo"',
                '<project path="packages/apps/AxSandbox" name="packages_apps_AxSandbox" remote="vos" revision="17" />\n  ',
            )
        if not ok:
            return text, False, "Could not locate packages/apps anchor in voltage.xml"
        text = t
        changed = True
    if 'vendor_axion_sandbox' not in text:
        t, ok = insert_after(
            text,
            '<project path="vendor/auroraos/prism-studio" name="platform_vendor_auroraos_prism-studio" remote="vos" revision="aurora-17.0" />',
            '\n  <project path="vendor/axion/sandbox" name="vendor_axion_sandbox" remote="vos" revision="17" />',
        )
        if not ok:
            t, ok = insert_after(
                text,
                '<project path="vendor/apn" name="vendor_apn" remote="vos" revision="17" />',
                '\n  <project path="vendor/axion/sandbox" name="vendor_axion_sandbox" remote="vos" revision="17" />',
            )
        if not ok:
            return text, False, "Could not locate vendor anchor in voltage.xml"
        text = t
        changed = True
    return text, changed, "added vendor_axion_sandbox & packages_apps_AxSandbox"


def wire_vendor_packages(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_after(text, "    FeatherBrowser \\", "\n    AxSandbox \\")
    if not ok:
        t, ok = insert_after(text, "PRODUCT_PACKAGES += \\", "\n    AxSandbox \\")
    if not ok:
        return text, False, "Could not locate PRODUCT_PACKAGES anchor in config/packages.mk"
    return t, True, "added AxSandbox to PRODUCT_PACKAGES"


# ---------------------------------------------------------------------------
# 2. Frameworks/Base Build & Core APIs
# ---------------------------------------------------------------------------

def wire_core_android_bp(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_after(
        text,
        '        ":framework-nfc-non-updatable-sources",',
        '\n        ":ax_sandbox_common_sources",',
    )
    if not ok:
        m = re.search(r'(filegroup\s*\{\s*name:\s*"framework-core-sources"[\s\S]*?srcs:\s*\[\s*\n)', text)
        if not m:
            return text, False, "Could not locate framework-core-sources in core/java/Android.bp"
        t = text[: m.end()] + '        ":ax_sandbox_common_sources",\n' + text[m.end() :]
    return t, True, "added :ax_sandbox_common_sources"


def wire_services_core_bp(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_after(
        text,
        '        ":services.core-sources",',
        '\n        ":ax_sandbox_server_sources",',
    )
    if not ok:
        return text, False, "Could not locate :services.core-sources in services/core/Android.bp"
    return t, True, "added :ax_sandbox_server_sources"


def wire_context_java(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_after(
        text,
        '    public static final String APP_OPS_SERVICE = "appops";',
        '\n\n    /**\n     * @hide\n     */\n    public static final String AX_SANDBOX_SERVICE = "ax_sandbox";',
    )
    if not ok:
        return text, False, "Could not locate APP_OPS_SERVICE in Context.java"
    return t, True, "added Context.AX_SANDBOX_SERVICE"


def wire_system_service_registry(text: str) -> Tuple[str, bool, str]:
    block = """
        registerService(Context.AX_SANDBOX_SERVICE, AxSandboxManager.class,
                new CachedServiceFetcher<AxSandboxManager>() {
            @Override
            public AxSandboxManager createService(ContextImpl ctx) {
                return new AxSandboxManager(ctx.getOuterContext());
            }});
"""
    t, ok = insert_before(
        text,
        "        registerService(Context.CAMERA_SERVICE, CameraManager.class,",
        block + "\n",
    )
    if not ok:
        return text, False, "Could not locate CAMERA_SERVICE registration in SystemServiceRegistry.java"
    return t, True, "registered AxSandboxManager service fetcher"


def wire_task_info(text: str) -> Tuple[str, bool, str]:
    t, ok1 = insert_after(
        text,
        "    public boolean isAppBubble;",
        "\n\n    /**\n     * @hide\n     */\n    public boolean isTopAppLocked;",
    )
    t, ok2 = insert_after(
        t,
        "        isAppBubble = source.readBoolean();",
        "\n        isTopAppLocked = source.readBoolean();",
    )
    t, ok3 = insert_after(
        t,
        "        dest.writeBoolean(isAppBubble);",
        "\n        dest.writeBoolean(isTopAppLocked);",
    )
    t, ok4 = insert_after(
        t,
        '                + " isAppBubble=" + isAppBubble',
        '\n                + " isTopAppLocked=" + isTopAppLocked',
    )
    if not (ok1 and ok2 and ok3 and ok4):
        return text, False, f"TaskInfo anchors missing ({ok1},{ok2},{ok3},{ok4})"
    return t, True, "added TaskInfo.isTopAppLocked parcelable field"


def wire_iactivity_manager_aidl(text: str) -> Tuple[str, bool, str]:
    for imp in [
        "import com.android.internal.app.HiddenNotificationInfo;",
        "import com.android.internal.app.IAppLockStateListener;",
        "import com.android.internal.app.IAppSessionListener;",
        "import com.android.internal.app.IHiddenNotificationListener;",
    ]:
        text = add_import(text, imp)

    methods = """
    boolean isSandboxAppLocked(String packageName, int userId);
    int getSandboxAppLockState(String packageName, int userId);
    boolean isSandboxPackageHidden(String packageName, int userId);
    boolean isSandboxPackageHiddenFromLauncher(String packageName, int userId);
    void addSandboxLockedApp(String packageName, int userId);
    void removeSandboxLockedApp(String packageName, int userId);
    void setSandboxPackageHidden(String packageName, boolean hidden, int userId);
    void setSandboxPackageHiddenFromLauncher(String packageName, boolean hidden, int userId);
    List<String> getSandboxLockedPackages(int userId);
    List<String> getSandboxHiddenPackages(int userId);
    List<String> getSandboxHiddenFromLauncherPackages(int userId);
    List<String> getSandboxLockablePackages(int userId);
    boolean isSandboxPackageLockable(String packageName, int userId);
    void unlockSandboxApp(String packageName, int userId);
    void promptSandboxUnlock(String packageName, int userId);
    void registerSandboxAppLockStateListener(in IAppLockStateListener listener);
    void unregisterSandboxAppLockStateListener(in IAppLockStateListener listener);
    void registerSandboxAppSessionListener(in IAppSessionListener listener);
    void unregisterSandboxAppSessionListener(in IAppSessionListener listener);
    void registerSandboxHiddenNotificationListener(in IHiddenNotificationListener listener);
    void unregisterSandboxHiddenNotificationListener(in IHiddenNotificationListener listener);
    List<HiddenNotificationInfo> getSandboxHiddenNotifications();
    void onSandboxHiddenNotificationPosted(in HiddenNotificationInfo info);
    void onSandboxHiddenNotificationRemoved(String key);
    boolean isSandboxPackageSandboxed(String packageName, int userId);
    void addSandboxPackage(String packageName, int userId);
    void removeSandboxPackage(String packageName, int userId);
    List<String> getSandboxPackages(int userId);
    void setSandboxRestrictedGids(String packageName, in int[] gids, int userId);
    int[] getSandboxRestrictedGids(String packageName, int userId);
    boolean isSandboxDataIsolationEnabled(String packageName, int userId);
    void setSandboxDataIsolationEnabled(String packageName, boolean enabled, int userId);
    boolean isSandboxSpoofSettingEnabled(String packageName, String settingKey, int userId);
    void setSandboxSpoofSettingEnabled(String packageName, String settingKey, boolean enabled, int userId);
    List<String> getSandboxEnabledSpoofSettings(String packageName, int userId);
    String getSandboxSpoofedSetting(String callingPackage, String settingName, int userId);
"""
    t, ok = insert_before(text, "    String getSpoofPifConfig();", methods + "\n")
    if not ok:
        idx = text.rfind("}")
        if idx == -1:
            return text, False, "Could not locate insertion point in IActivityManager.aidl"
        t = text[:idx] + methods + "\n" + text[idx:]
    return t, True, "added 36 multi-user AxSandbox AIDL methods"


# ---------------------------------------------------------------------------
# 3. SettingsProvider & Validators
# ---------------------------------------------------------------------------

def wire_settings_provider(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import android.app.AxSandboxManager;")

    call_hook = """
        if (method != null && method.startsWith("GET_")) {
            String axSpoofed = axSandboxGetSpoofedValue(name);
            if (axSpoofed != null) {
                return Bundle.forPair(Settings.NameValueTable.VALUE, axSpoofed);
            }
        }
"""
    t, ok1 = insert_before(text, "        switch (method) {", call_hook + "\n")
    if not ok1:
        return text, False, "Could not locate switch (method) in SettingsProvider.call"

    helper = """
    private String axSandboxGetSpoofedValue(String name) {
        String callingPackage = getCallingPackage();
        if (callingPackage == null) return null;

        if (callingPackage.startsWith("com.android.")
                || callingPackage.startsWith("com.google.android.")) {
            return null;
        }

        try {
            AxSandboxManager sandboxManager =
                    getContext().getSystemService(AxSandboxManager.class);
            if (sandboxManager != null) {
                return sandboxManager.getSpoofedSetting(
                        callingPackage, name, UserHandle.getCallingUserId());
            }
        } catch (Exception ignored) {
        }
        return null;
    }
"""
    t, ok2 = insert_before(t, "    @Override\n    public String getType(Uri uri) {", helper + "\n")
    if not ok2:
        return text, False, "Could not locate getType(Uri) in SettingsProvider"

    query_hook = """
        if (args.name != null) {
            String axSpoofed = axSandboxGetSpoofedValue(args.name);
            if (axSpoofed != null) {
                synchronized (mLock) {
                    SettingsState state = mSettingsRegistry.getSettingsLocked(
                            SettingsState.SETTINGS_TYPE_GLOBAL, UserHandle.USER_SYSTEM,
                            Context.DEVICE_ID_DEFAULT);
                    SettingsState.Setting s = state.new Setting(args.name, axSpoofed, true, null, null);
                    return packageSettingForQuery(s, normalizedProjection, null);
                }
            }
        }
"""
    t, ok3 = insert_before(t, "        switch (args.table) {", query_hook + "\n")
    if not ok3:
        return text, False, "Could not locate switch (args.table) in SettingsProvider.query"
    return t, True, "wired AxSandbox settings spoofing in call() and query()"


def wire_secure_validators(text: str) -> Tuple[str, bool, str]:
    block = """
        VALIDATORS.put("sandbox_config", ANY_STRING_VALIDATOR);
        VALIDATORS.put("sandbox_security_type", ANY_STRING_VALIDATOR);
        VALIDATORS.put("sandbox_credential_hash", ANY_STRING_VALIDATOR);
        VALIDATORS.put("sandbox_private_section_behavior", ANY_STRING_VALIDATOR);
        VALIDATORS.put("sandbox_lock_timeout", NON_NEGATIVE_INTEGER_VALIDATOR);
        VALIDATORS.put("sandbox_locked_app_timeout", NON_NEGATIVE_INTEGER_VALIDATOR);
        VALIDATORS.put("sandbox_last_unlock_time", ANY_STRING_VALIDATOR);
        VALIDATORS.put("sandbox_biometric_enabled", BOOLEAN_VALIDATOR);
        VALIDATORS.put("sandbox_prefer_biometric", BOOLEAN_VALIDATOR);
        VALIDATORS.put("sandbox_security_question", ANY_STRING_VALIDATOR);
        VALIDATORS.put("sandbox_security_answer", ANY_STRING_VALIDATOR);
        VALIDATORS.put("sandbox_locked_app_behavior", NON_NEGATIVE_INTEGER_VALIDATOR);
        VALIDATORS.put("sandbox_lock_recent_tasks", BOOLEAN_VALIDATOR);"""
    t, ok = insert_after(
        text,
        "        VALIDATORS.put(Secure.NEXT_ENV_HIDE_APP_MASKS, ANY_STRING_VALIDATOR);",
        block,
    )
    if not ok:
        t, ok = insert_after(
            text,
            "        VALIDATORS.put(Secure.HIDE_APPLIST, ANY_STRING_VALIDATOR);",
            block,
        )
    if not ok:
        return text, False, "Could not locate validator anchor in SecureSettingsValidators.java"
    return t, True, "added 13 AxSandbox SecureSettingsValidators"


# ---------------------------------------------------------------------------
# 4. SystemServer, ActivityManagerService, ProcessList
# ---------------------------------------------------------------------------

def wire_system_server(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import com.android.server.wm.AxSandboxService;")
    block = """
        t.traceBegin("StartAxSandboxService");
        mSystemServiceManager.startService(new AxSandboxService(mSystemContext, atm));
        t.traceEnd();
"""
    t, ok = insert_before(text, '        t.traceBegin("InitPowerManagement");', block + "\n")
    if not ok:
        return text, False, "Could not locate InitPowerManagement in SystemServer.java"
    return t, True, "started AxSandboxService in startBootstrapServices"


def wire_ams(text: str) -> Tuple[str, bool, str]:
    for imp in [
        "import com.android.internal.app.HiddenNotificationInfo;",
        "import com.android.internal.app.IAppLockStateListener;",
        "import com.android.internal.app.IAppSessionListener;",
        "import com.android.internal.app.IHiddenNotificationListener;",
        "import com.android.server.wm.AxSandboxService;",
    ]:
        text = add_import(text, imp)

    methods = """
    @Override
    public boolean isSandboxAppLocked(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null && s.isAppLocked(packageName, userId);
    }

    @Override
    public int getSandboxAppLockState(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getAppLockState(packageName, userId) : 0;
    }

    @Override
    public boolean isSandboxPackageHidden(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null && s.isPackageHidden(packageName, userId);
    }

    @Override
    public boolean isSandboxPackageHiddenFromLauncher(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null && s.isPackageHiddenFromLauncher(packageName, userId);
    }

    @Override
    public void addSandboxLockedApp(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.addLockedApp(packageName, userId);
    }

    @Override
    public void removeSandboxLockedApp(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.removeLockedApp(packageName, userId);
    }

    @Override
    public void setSandboxPackageHidden(String packageName, boolean hidden, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.setPackageHidden(packageName, hidden, userId);
    }

    @Override
    public void setSandboxPackageHiddenFromLauncher(String packageName, boolean hidden, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.setPackageHiddenFromLauncher(packageName, hidden, userId);
    }

    @Override
    public List<String> getSandboxLockedPackages(int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getLockedPackages(userId) : Collections.emptyList();
    }

    @Override
    public List<String> getSandboxHiddenPackages(int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getHiddenPackages(userId) : Collections.emptyList();
    }

    @Override
    public List<String> getSandboxHiddenFromLauncherPackages(int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getHiddenFromLauncherPackages(userId) : Collections.emptyList();
    }

    @Override
    public List<String> getSandboxLockablePackages(int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getLockablePackages(userId) : Collections.emptyList();
    }

    @Override
    public boolean isSandboxPackageLockable(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null && s.isPackageLockable(packageName, userId);
    }

    @Override
    public void unlockSandboxApp(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.unlockApp(packageName, userId);
    }

    @Override
    public void promptSandboxUnlock(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.promptUnlock(packageName, userId);
    }

    @Override
    public void registerSandboxAppLockStateListener(IAppLockStateListener listener) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.registerAppLockStateListener(listener);
    }

    @Override
    public void unregisterSandboxAppLockStateListener(IAppLockStateListener listener) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.unregisterAppLockStateListener(listener);
    }

    @Override
    public void registerSandboxAppSessionListener(IAppSessionListener listener) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.registerAppSessionListener(listener);
    }

    @Override
    public void unregisterSandboxAppSessionListener(IAppSessionListener listener) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.unregisterAppSessionListener(listener);
    }

    @Override
    public void registerSandboxHiddenNotificationListener(IHiddenNotificationListener listener) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.registerHiddenNotificationListener(listener);
    }

    @Override
    public void unregisterSandboxHiddenNotificationListener(IHiddenNotificationListener listener) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.unregisterHiddenNotificationListener(listener);
    }

    @Override
    public List<HiddenNotificationInfo> getSandboxHiddenNotifications() {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getHiddenNotifications() : Collections.emptyList();
    }

    @Override
    public void onSandboxHiddenNotificationPosted(HiddenNotificationInfo info) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.onHiddenNotificationPosted(info);
    }

    @Override
    public void onSandboxHiddenNotificationRemoved(String key) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.onHiddenNotificationRemoved(key);
    }

    @Override
    public boolean isSandboxPackageSandboxed(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null && s.isPackageSandboxed(packageName, userId);
    }

    @Override
    public void addSandboxPackage(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.addSandboxedPackage(packageName, userId);
    }

    @Override
    public void removeSandboxPackage(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.removeSandboxedPackage(packageName, userId);
    }

    @Override
    public List<String> getSandboxPackages(int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getSandboxedPackages(userId) : Collections.emptyList();
    }

    @Override
    public void setSandboxRestrictedGids(String packageName, int[] gids, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.setRestrictedGids(packageName, gids, userId);
    }

    @Override
    public int[] getSandboxRestrictedGids(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getRestrictedGids(packageName, userId) : null;
    }

    @Override
    public boolean isSandboxDataIsolationEnabled(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null && s.isSandboxDataIsolationEnabled(packageName, userId);
    }

    @Override
    public void setSandboxDataIsolationEnabled(String packageName, boolean enabled, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.setSandboxDataIsolationEnabled(packageName, enabled, userId);
    }

    @Override
    public boolean isSandboxSpoofSettingEnabled(String packageName, String settingKey, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null && s.isSpoofSettingEnabled(packageName, settingKey, userId);
    }

    @Override
    public void setSandboxSpoofSettingEnabled(String packageName, String settingKey,
            boolean enabled, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        if (s != null) s.setSpoofSettingEnabled(packageName, settingKey, enabled, userId);
    }

    @Override
    public List<String> getSandboxEnabledSpoofSettings(String packageName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getEnabledSpoofSettings(packageName, userId) : Collections.emptyList();
    }

    @Override
    public String getSandboxSpoofedSetting(String callingPackage, String settingName, int userId) {
        final AxSandboxService s = AxSandboxService.getInstance();
        return s != null ? s.getSpoofedSetting(callingPackage, settingName, userId) : null;
    }
"""
    t, ok = insert_before(text, "    @Override\n    public String getSpoofPifConfig() {", methods + "\n")
    if not ok:
        return text, False, "Could not locate getSpoofPifConfig() in ActivityManagerService.java"
    return t, True, "wired 36 AxSandbox binder handlers"


def wire_process_list(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import com.android.server.wm.AxSandboxService;")

    gid_block = """
            if (gids != null) {
                try {
                    final AxSandboxService sandbox = AxSandboxService.get();
                    int[] restrictedGids = sandbox != null
                            ? sandbox.getRestrictedGids(app.info.packageName, UserHandle.getUserId(app.uid))
                            : null;
                    if (restrictedGids != null && restrictedGids.length > 0) {
                        java.util.ArrayList<Integer> filtered = new java.util.ArrayList<>();
                        for (int gid : gids) {
                            boolean restricted = false;
                            if (gid != Process.INET_GID) {
                                for (int rg : restrictedGids) {
                                    if (gid == rg) {
                                        restricted = true;
                                        break;
                                    }
                                }
                            }
                            if (!restricted) filtered.add(gid);
                        }
                        if (filtered.size() != gids.length) {
                            gids = new int[filtered.size()];
                            for (int i = 0; i < filtered.size(); i++) gids[i] = filtered.get(i);
                        }
                    }
                } catch (Exception e) {
                    Slog.w(TAG_PROCESSES, "Failed to apply GID restrictions for "
                            + app.info.packageName, e);
                }
            }"""
    t, ok1 = insert_before(text, "            app.setMountMode(mountExternal);", gid_block + "\n")
    if not ok1:
        return text, False, "Could not locate app.setMountMode(mountExternal) in ProcessList.java"

    # Coexist cleanly with VoltageOS voltageIsolated in needsStorageDataIsolation
    t, ok2 = replace_once(
        t,
        "        boolean voltageIsolated = com.android.server.spoof.VoltageAppSpoofCache\n"
        "                .isIsolatedForPackages(app.getProcessPackageNames());\n"
        "        return (mVoldAppDataIsolationEnabled || voltageIsolated)",
        "        boolean voltageIsolated = com.android.server.spoof.VoltageAppSpoofCache\n"
        "                .isIsolatedForPackages(app.getProcessPackageNames());\n"
        "        boolean sandboxIsolation = false;\n"
        "        try {\n"
        "            final AxSandboxService sandbox = AxSandboxService.get();\n"
        "            sandboxIsolation = sandbox != null && sandbox.isSandboxDataIsolationEnabled(\n"
        "                    app.info.packageName, UserHandle.getUserId(app.uid));\n"
        "        } catch (Exception ignored) {}\n"
        "        return (mVoldAppDataIsolationEnabled || voltageIsolated || sandboxIsolation)",
    )
    if not ok2:
        t, ok2 = replace_once(
            t,
            "        return mVoldAppDataIsolationEnabled && UserHandle.isApp(app.uid)",
            "        boolean sandboxIsolation = false;\n"
            "        try {\n"
            "            final AxSandboxService sandbox = AxSandboxService.get();\n"
            "            sandboxIsolation = sandbox != null && sandbox.isSandboxDataIsolationEnabled(\n"
            "                    app.info.packageName, UserHandle.getUserId(app.uid));\n"
            "        } catch (Exception ignored) {}\n"
            "        return (mVoldAppDataIsolationEnabled || sandboxIsolation) && UserHandle.isApp(app.uid)",
        )

    t, ok3 = replace_once(
        t,
        "            boolean voltageIsolated = com.android.server.spoof.VoltageAppSpoofCache\n"
        "                    .isIsolatedForPackages(app.getProcessPackageNames());\n"
        "            boolean bindMountAppsData = (mAppDataIsolationEnabled || voltageIsolated)\n"
        "                    && (UserHandle.isApp(app.uid) || UserHandle.isIsolated(app.uid)\n"
        "                        || app.isSdkSandbox\n"
        "                        || (enablePccFrameworkSupport() && Process.isPrivateComputeCoreUid(uid)))\n"
        "                    && (voltageIsolated\n"
        "                        || mPlatformCompat.isChangeEnabled(APP_DATA_DIRECTORY_ISOLATION,\n"
        "                            app.info));",
        "            boolean voltageIsolated = com.android.server.spoof.VoltageAppSpoofCache\n"
        "                    .isIsolatedForPackages(app.getProcessPackageNames());\n"
        "            boolean sandboxDataIsolation = false;\n"
        "            try {\n"
        "                final AxSandboxService sandbox = AxSandboxService.get();\n"
        "                sandboxDataIsolation = sandbox != null && sandbox.isSandboxDataIsolationEnabled(\n"
        "                        app.info.packageName, UserHandle.getUserId(app.uid));\n"
        "            } catch (Exception ignored) {}\n"
        "            boolean bindMountAppsData = (mAppDataIsolationEnabled || voltageIsolated || sandboxDataIsolation)\n"
        "                    && (UserHandle.isApp(app.uid) || UserHandle.isIsolated(app.uid)\n"
        "                        || app.isSdkSandbox\n"
        "                        || (enablePccFrameworkSupport() && Process.isPrivateComputeCoreUid(uid)))\n"
        "                    && (voltageIsolated || sandboxDataIsolation\n"
        "                        || mPlatformCompat.isChangeEnabled(APP_DATA_DIRECTORY_ISOLATION,\n"
        "                            app.info));",
    )
    if not ok3:
        t, ok3 = replace_once(
            t,
            "            boolean bindMountAppsData = mAppDataIsolationEnabled\n"
            "                    && (UserHandle.isApp(app.uid) || UserHandle.isIsolated(app.uid)\n"
            "                        || app.isSdkSandbox)\n"
            "                    && mPlatformCompat.isChangeEnabled(APP_DATA_DIRECTORY_ISOLATION, app.info);",
            "            boolean sandboxDataIsolation = false;\n"
            "            try {\n"
            "                final AxSandboxService sandbox = AxSandboxService.get();\n"
            "                sandboxDataIsolation = sandbox != null && sandbox.isSandboxDataIsolationEnabled(\n"
            "                        app.info.packageName, UserHandle.getUserId(app.uid));\n"
            "            } catch (Exception ignored) {}\n"
            "            boolean bindMountAppsData = (mAppDataIsolationEnabled || sandboxDataIsolation)\n"
            "                    && (UserHandle.isApp(app.uid) || UserHandle.isIsolated(app.uid)\n"
            "                        || app.isSdkSandbox)\n"
            "                    && (sandboxDataIsolation\n"
            "                        || mPlatformCompat.isChangeEnabled(APP_DATA_DIRECTORY_ISOLATION, app.info));",
        )
    if not (ok1 and ok2 and ok3):
        return text, False, f"ProcessList anchors missing ({ok1},{ok2},{ok3})"
    return t, True, "wired GID filtering (non-INET) & data isolation alongside VoltageOS"


# ---------------------------------------------------------------------------
# 5. NetworkPolicy Enforcement
# ---------------------------------------------------------------------------

def wire_netpolicy_internal(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import android.util.SparseArray;")
    t, ok = insert_after(
        text,
        "    public abstract void setLowPowerStandbyAllowlist(int[] uids);",
        "\n\n    /**\n"
        "     * Updates the per-user set of packages whose network access is restricted by AxSandbox.\n"
        "     */\n"
        "    public abstract void setSandboxNetworkRestrictedPackages(\n"
        "            SparseArray<Set<String>> packagesByUser);",
    )
    if not ok:
        return text, False, "Could not locate setLowPowerStandbyAllowlist in NetworkPolicyManagerInternal.java"
    return t, True, "added setSandboxNetworkRestrictedPackages"


def wire_netpolicy_service(text: str) -> Tuple[str, bool, str]:
    steps: List[Tuple[str, bool]] = []

    t, ok = insert_after(
        text,
        "    @GuardedBy(\"mUidRulesFirstLock\")\n"
        "    private final SparseArray<Set<Integer>> mMeteredRestrictedUids = new SparseArray<>();",
        "\n\n    @GuardedBy(\"mUidRulesFirstLock\")\n"
        "    private final SparseArray<Set<String>> mSandboxRestrictedPackages = new SparseArray<>();\n\n"
        "    @GuardedBy(\"mUidRulesFirstLock\")\n"
        "    private final SparseBooleanArray mSandboxRestrictedUids = new SparseBooleanArray();",
    )
    steps.append(("fields", ok))

    t, ok = insert_before(
        t,
        "                    enableFirewallChainUL(FIREWALL_CHAIN_BACKGROUND, true);",
        "                    recomputeSandboxRestrictedUidsUL();\n",
    )
    steps.append(("init_recompute", ok))

    t, ok = replace_once(
        t,
        "    @GuardedBy(\"mUidRulesFirstLock\")\n"
        "    private void sendUidsAllowedTransportsUL() {\n"
        "        final int size = mUidPolicy.size();\n"
        "        final int[] uids = new int[size];\n"
        "        final long[] allowedTransportsPacked = new long[size];\n"
        "        for (int i = 0; i < size; i++) {\n"
        "            final int uid = mUidPolicy.keyAt(i);\n"
        "            final int policy = mUidPolicy.valueAt(i);\n"
        "            uids[i] = uid;\n"
        "            allowedTransportsPacked[i] = getAllowedTransportsPackedForUidPolicy(policy);\n"
        "        }\n"
        "        dispatchUidsAllowedTransportsUL(uids, allowedTransportsPacked);\n"
        "    }",
        "    @GuardedBy(\"mUidRulesFirstLock\")\n"
        "    private int getAllowedTransportsPackedForUidUL(int uid, int policy) {\n"
        "        if (mSandboxRestrictedUids.get(uid, false)) {\n"
        "            return 0;\n"
        "        }\n"
        "        return getAllowedTransportsPackedForUidPolicy(policy);\n"
        "    }\n\n"
        "    @GuardedBy(\"mUidRulesFirstLock\")\n"
        "    private void sendUidsAllowedTransportsUL() {\n"
        "        final SparseIntArray merged = new SparseIntArray(\n"
        "                mUidPolicy.size() + mSandboxRestrictedUids.size());\n"
        "        for (int i = 0; i < mUidPolicy.size(); i++) {\n"
        "            final int uid = mUidPolicy.keyAt(i);\n"
        "            merged.put(uid, getAllowedTransportsPackedForUidUL(uid, mUidPolicy.valueAt(i)));\n"
        "        }\n"
        "        for (int i = 0; i < mSandboxRestrictedUids.size(); i++) {\n"
        "            if (mSandboxRestrictedUids.valueAt(i)) {\n"
        "                merged.put(mSandboxRestrictedUids.keyAt(i), 0);\n"
        "            }\n"
        "        }\n"
        "        final int size = merged.size();\n"
        "        final int[] uids = new int[size];\n"
        "        final long[] allowedTransportsPacked = new long[size];\n"
        "        for (int i = 0; i < size; i++) {\n"
        "            uids[i] = merged.keyAt(i);\n"
        "            allowedTransportsPacked[i] = merged.valueAt(i);\n"
        "        }\n"
        "        dispatchUidsAllowedTransportsUL(uids, allowedTransportsPacked);\n"
        "    }",
    )
    steps.append(("sendUidsAllowedTransportsUL", ok))

    t, ok = insert_after(
        t,
        "                    mInternetPermissionMap.delete(uid);",
        "\n                    final boolean wasRestrictedChain = isRestrictedChainEnabledUL();\n"
        "                    recomputeSandboxRestrictedUidsUL();\n"
        "                    if (mSandboxRestrictedUids.get(uid, false)) {\n"
        "                        dispatchUidsAllowedTransportsUL(\n"
        "                                new int[] { uid }, new long[] { 0L });\n"
        "                    }",
    )
    steps.append(("pkg_added_recompute", ok))

    t, ok = insert_before(
        t,
        "                    updateRestrictionRulesForUidUL(uid);",
        "                    if (wasRestrictedChain != isRestrictedChainEnabledUL()) {\n"
        "                        updateRestrictedModeAllowlistUL();\n"
        "                    }\n",
    )
    steps.append(("pkg_added_chain", ok))

    t, ok = insert_after(
        t,
        "                        mMeteredRestrictedUids.remove(userId);",
        "\n                        final boolean wasRestrictedChain = isRestrictedChainEnabledUL();\n"
        "                        if (ACTION_USER_REMOVED.equals(action)) {\n"
        "                            mSandboxRestrictedPackages.remove(userId);\n"
        "                        }\n"
        "                        recomputeSandboxRestrictedUidsUL();\n"
        "                        if (mNetworkManagerReady\n"
        "                                && wasRestrictedChain != isRestrictedChainEnabledUL()) {\n"
        "                            updateRestrictedModeAllowlistUL();\n"
        "                        }",
    )
    steps.append(("user_changed", ok))

    t, ok = replace_once(
        t,
        "        final long lastAllowedTransportsPacked = getAllowedTransportsPackedForUidPolicy(oldPolicy);\n"
        "        final long allowedTransportsPacked = getAllowedTransportsPackedForUidPolicy(policy);",
        "        final long lastAllowedTransportsPacked = getAllowedTransportsPackedForUidUL(uid, oldPolicy);\n"
        "        final long allowedTransportsPacked = getAllowedTransportsPackedForUidUL(uid, policy);",
    )
    steps.append(("setUidPolicyUncheckedUL", ok))

    t, ok = replace_once(
        t,
        "    @VisibleForTesting\n"
        "    @GuardedBy(\"mUidRulesFirstLock\")\n"
        "    void updateRestrictedModeAllowlistUL() {",
        "    @GuardedBy(\"mUidRulesFirstLock\")\n"
        "    private boolean isRestrictedChainEnabledUL() {\n"
        "        return mRestrictedNetworkingMode || mSandboxRestrictedUids.size() > 0;\n"
        "    }\n\n"
        "    @VisibleForTesting\n"
        "    @GuardedBy(\"mUidRulesFirstLock\")\n"
        "    void updateRestrictedModeAllowlistUL() {\n"
        "        final boolean chainEnabled = isRestrictedChainEnabledUL();",
    )
    steps.append(("updateRestrictedModeAllowlistUL_hdr", ok))

    t, ok = replace_once(
        t,
        "        if (mRestrictedNetworkingMode) {\n"
        "            // firewall rules only need to be set when this mode is being enabled.\n"
        "            setUidFirewallRulesUL(FIREWALL_CHAIN_RESTRICTED, uidRules);\n"
        "        }\n"
        "        enableFirewallChainUL(FIREWALL_CHAIN_RESTRICTED, mRestrictedNetworkingMode);",
        "        if (chainEnabled) {\n"
        "            // firewall rules only need to be set when this mode is being enabled.\n"
        "            setUidFirewallRulesUL(FIREWALL_CHAIN_RESTRICTED, uidRules);\n"
        "        }\n"
        "        enableFirewallChainUL(FIREWALL_CHAIN_RESTRICTED, chainEnabled);",
    )
    steps.append(("updateRestrictedModeAllowlistUL_body", ok))

    t, ok = replace_once(
        t,
        "        // if restricted networking mode is on, and the app has an access exemption, the uid rule\n"
        "        // will not change, but the firewall rule will have to be updated.\n"
        "        if (mRestrictedNetworkingMode) {",
        "        // if restricted networking mode is on, and the app has an access exemption, the uid rule\n"
        "        // will not change, but the firewall rule will have to be updated.\n"
        "        if (isRestrictedChainEnabledUL()) {",
    )
    steps.append(("updateRestrictedModeForUidUL", ok))

    t, ok = replace_once(
        t,
        "        final boolean isBlockedOnAllNetworks = isUidBlockedOnAllNetworks(uid);\n"
        "        final boolean hasRestrictedModeAccess = hasRestrictedModeAccess(uid)\n"
        "                || !isBlockedOnAllNetworks;",
        "        final boolean isSandboxBlocked = mSandboxRestrictedUids.get(uid, false);\n"
        "        final boolean isBlockedOnAllNetworks = isUidBlockedOnAllNetworks(uid) || isSandboxBlocked;\n"
        "        final boolean hasRestrictedModeAccess = (!isSandboxBlocked && hasRestrictedModeAccess(uid))\n"
        "                || !isBlockedOnAllNetworks;",
    )
    steps.append(("updateBlockedReasons_1", ok))

    t, ok = replace_once(
        t,
        "            oldEffectiveBlockedReasons = uidBlockedState.effectiveBlockedReasons;\n"
        "            if (mRestrictedNetworkingMode) {",
        "            oldEffectiveBlockedReasons = uidBlockedState.effectiveBlockedReasons;\n"
        "            if (mRestrictedNetworkingMode || isSandboxBlocked) {",
    )
    steps.append(("updateBlockedReasons_2", ok))

    t, ok = insert_after(
        t,
        "        mActivityManagerInternal.onUidBlockedReasonsChanged(uid, BLOCKED_REASON_NONE);\n"
        "        mUidPolicy.delete(uid);",
        "\n        if (mSandboxRestrictedUids.get(uid, false)) {\n"
        "            mSandboxRestrictedUids.delete(uid);\n"
        "            dispatchUidsAllowedTransportsUL(\n"
        "                    new int[] { uid }, new long[] { ALL_VALID_TRANSPORTS });\n"
        "            if (mNetworkManagerReady && !isRestrictedChainEnabledUL()) {\n"
        "                updateRestrictedModeAllowlistUL();\n"
        "            }\n"
        "        }",
    )
    steps.append(("onUidDeletedUL", ok))

    t, ok = replace_once(
        t,
        "                    final long[] allowedTransports =\n"
        "                            new long[] { getAllowedTransportsPackedForUidPolicy(policy) };",
        "                    final long packedTransports;\n"
        "                    synchronized (mUidRulesFirstLock) {\n"
        "                        packedTransports = getAllowedTransportsPackedForUidUL(uid, policy);\n"
        "                    }\n"
        "                    final long[] allowedTransports = new long[] { packedTransports };",
    )
    steps.append(("handleMessage", ok))

    t, ok = insert_before(
        t,
        "        @Override\n"
        "        public void setLowPowerStandbyActive(boolean active) {",
        "        @Override\n"
        "        public void setSandboxNetworkRestrictedPackages(\n"
        "                SparseArray<Set<String>> packagesByUser) {\n"
        "            setSandboxNetworkRestrictedPackagesInternal(packagesByUser);\n"
        "        }\n\n",
    )
    steps.append(("internal_impl", ok))

    internal_methods = """
    @GuardedBy("mUidRulesFirstLock")
    private void recomputeSandboxRestrictedUidsUL() {
        mSandboxRestrictedUids.clear();
        for (int i = 0; i < mSandboxRestrictedPackages.size(); i++) {
            final int userId = mSandboxRestrictedPackages.keyAt(i);
            final Set<String> pkgs = mSandboxRestrictedPackages.valueAt(i);
            if (pkgs == null) continue;
            for (String pkg : pkgs) {
                final int uid = getUidForPackage(pkg, userId);
                if (uid >= 0) {
                    mSandboxRestrictedUids.put(uid, true);
                }
            }
        }
    }

    private void setSandboxNetworkRestrictedPackagesInternal(
            SparseArray<Set<String>> packagesByUser) {
        final long token = Binder.clearCallingIdentity();
        try {
            synchronized (mUidRulesFirstLock) {
                final boolean wasChainEnabled = isRestrictedChainEnabledUL();
                final ArraySet<Integer> oldUids = new ArraySet<>(mSandboxRestrictedUids.size());
                for (int i = 0; i < mSandboxRestrictedUids.size(); i++) {
                    if (mSandboxRestrictedUids.valueAt(i)) {
                        oldUids.add(mSandboxRestrictedUids.keyAt(i));
                    }
                }

                mSandboxRestrictedPackages.clear();
                if (packagesByUser != null) {
                    for (int i = 0; i < packagesByUser.size(); i++) {
                        final Set<String> pkgs = packagesByUser.valueAt(i);
                        if (pkgs != null && !pkgs.isEmpty()) {
                            mSandboxRestrictedPackages.put(
                                    packagesByUser.keyAt(i), new ArraySet<>(pkgs));
                        }
                    }
                }
                recomputeSandboxRestrictedUidsUL();

                final ArraySet<Integer> changedUids = new ArraySet<>();
                for (int i = 0; i < oldUids.size(); i++) {
                    final int uid = oldUids.valueAt(i);
                    if (!mSandboxRestrictedUids.get(uid, false)) {
                        changedUids.add(uid);
                    }
                }
                for (int i = 0; i < mSandboxRestrictedUids.size(); i++) {
                    if (mSandboxRestrictedUids.valueAt(i)) {
                        final int uid = mSandboxRestrictedUids.keyAt(i);
                        if (!oldUids.contains(uid)) {
                            changedUids.add(uid);
                        }
                    }
                }

                final boolean chainChanged = wasChainEnabled != isRestrictedChainEnabledUL();
                if (!mNetworkManagerReady || (changedUids.isEmpty() && !chainChanged)) {
                    return;
                }

                final int count = changedUids.size();
                if (count > 0) {
                    final int[] uidArray = new int[count];
                    final long[] transportsArray = new long[count];
                    for (int i = 0; i < count; i++) {
                        final int uid = changedUids.valueAt(i);
                        uidArray[i] = uid;
                        transportsArray[i] = getAllowedTransportsPackedForUidUL(
                                uid, mUidPolicy.get(uid, POLICY_NONE));
                    }
                    dispatchUidsAllowedTransportsUL(uidArray, transportsArray);

                    if (!chainChanged) {
                        for (int i = 0; i < count; i++) {
                            updateRestrictedModeForUidUL(uidArray[i]);
                        }
                    }
                }

                if (chainChanged) {
                    updateRestrictedModeAllowlistUL();
                }
            }
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }
"""
    t, ok = insert_before(
        t,
        "    private void setMeteredRestrictedPackagesInternal(Set<String> packageNames, int userId) {",
        internal_methods + "\n",
    )
    steps.append(("internal_methods", ok))

    failed = [name for name, ok_ in steps if not ok_]
    if failed:
        return text, False, f"NetworkPolicyManagerService anchors failed: {failed}"
    return t, True, "wired NetworkPolicyManagerService sandbox internet restriction"


# ---------------------------------------------------------------------------
# 6. Accessibility, PlatformCompat, IME, Notifications, PM, UriGrants
# ---------------------------------------------------------------------------

def wire_accessibility(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import com.android.server.wm.AxSandboxService;")
    t, ok1 = insert_after(
        text,
        "            final int resolvedUserId = mSecurityPolicy\n"
        "                    .resolveCallingUserIdEnforcingPermissionsLocked(userId);",
        "\n            final int axCallingUid = Binder.getCallingUid();\n"
        "            String[] axClientPackages = mPackageManager.getPackagesForUid(axCallingUid);\n"
        "            if (axClientPackages != null && axClientPackages.length > 0) {\n"
        "                final AxSandboxService sandbox = AxSandboxService.get();\n"
        "                if (sandbox != null && sandbox.isPackageSandboxed(axClientPackages[0], resolvedUserId)) {\n"
        "                    return IntPair.of(0, 0);\n"
        "                }\n"
        "            }",
    )
    t, ok2 = insert_after(
        t,
        "                final AccessibilityServiceConnection service = services.get(i);",
        "\n                final AxSandboxService sandbox = AxSandboxService.get();\n"
        "                if (sandbox != null && sandbox.isPackageSandboxed(\n"
        "                        service.getComponentName().getPackageName(), userState.mUserId)) {\n"
        "                    continue;\n"
        "                }",
    )
    if not (ok1 and ok2):
        return text, False, f"AccessibilityManagerService anchors missing ({ok1},{ok2})"
    return t, True, "wired AxSandbox accessibility isolation"


def wire_platform_compat(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import android.os.UserHandle;")
    text = add_import(text, "import com.android.server.wm.AxSandboxService;")
    t, ok = insert_after(
        text,
        "        CompatChange c = mCompatConfig.getCompatChange(changeId);",
        "\n\n        if (changeId == 143937733L && appInfo != null) {\n"
        "            final AxSandboxService sandbox = AxSandboxService.get();\n"
        "            if (sandbox != null && sandbox.isPackageSandboxed(\n"
        "                    appInfo.packageName, UserHandle.getUserId(appInfo.uid))) {\n"
        "                return true;\n"
        "            }\n"
        "        }",
    )
    if not ok:
        return text, False, "Could not locate CompatChange lookup in PlatformCompat.java"
    return t, True, "wired APP_DATA_DIRECTORY_ISOLATION override for sandboxed apps"


def wire_imms(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import com.android.server.wm.AxSandboxService;")
    t, ok1 = replace_once(
        text,
        "        return settings.getMethodMap().get(selectedImeId);",
        "        InputMethodInfo originalImi = settings.getMethodMap().get(selectedImeId);\n"
        "        final int axCallingUid = Binder.getCallingUid();\n"
        "        final int axCallingUserId = UserHandle.getUserId(axCallingUid);\n"
        "        String[] axClientPackages = mContext.getPackageManager().getPackagesForUid(axCallingUid);\n"
        "        if (axClientPackages != null && axClientPackages.length > 0) {\n"
        "            final AxSandboxService sandbox = AxSandboxService.get();\n"
        "            if (sandbox != null && sandbox.isPackageSandboxed(axClientPackages[0], axCallingUserId)) {\n"
        "                for (InputMethodInfo imi : settings.getMethodList()) {\n"
        "                    if (imi.isSystem()) return imi;\n"
        "                }\n"
        "            }\n"
        "        }\n"
        "        return originalImi;",
    )
    ime_access_hook = """
        final AxSandboxService axSandbox = AxSandboxService.get();
        if (axSandbox != null) {
            if (axSandbox.isPackageSandboxed(targetPkgName, userId)) {
                if (!UserHandle.isCore(callingUid)) {
                    String[] packages = mContext.getPackageManager().getPackagesForUid(callingUid);
                    boolean isItself = false;
                    if (packages != null) {
                        for (String pkg : packages) {
                            if (pkg.equals(targetPkgName)) {
                                isItself = true;
                                break;
                            }
                        }
                    }
                    if (!isItself) return false;
                }
            }
            String[] axCallingPackages = mContext.getPackageManager().getPackagesForUid(callingUid);
            if (axCallingPackages != null && axCallingPackages.length > 0) {
                String axCallingPkg = axCallingPackages[0];
                if (axSandbox.isPackageSandboxed(axCallingPkg, userId)) {
                    if (axCallingPkg.equals(targetPkgName)) {
                        return true;
                    }
                    for (InputMethodInfo imi : settings.getMethodList()) {
                        if (imi.getPackageName().equals(targetPkgName)) {
                            return imi.isSystem();
                        }
                    }
                    return false;
                }
            }
        }
"""
    t, ok2 = insert_before(
        t,
        "        final boolean canAccess = !mPackageManagerInternal.filterAppAccess(",
        ime_access_hook + "\n",
    )
    if not (ok1 and ok2):
        return text, False, f"InputMethodManagerService anchors missing ({ok1},{ok2})"
    return t, True, "wired AxSandbox IME isolation"


def wire_nms(text: str) -> Tuple[str, bool, str]:
    for imp in [
        "import android.app.AxSandboxManager;",
        "import com.android.internal.app.HiddenNotificationInfo;",
        "import com.android.server.wm.AxSandboxService;",
    ]:
        text = add_import(text, imp)

    cancel_hook = """
        final AxSandboxService axSandboxCancel = AxSandboxService.get();
        if (axSandboxCancel != null && axSandboxCancel.isPackageHidden(pkg, userId)) {
            try {
                String key = pkg + "|" + (tag != null ? tag : "") + "|" + id;
                axSandboxCancel.onHiddenNotificationRemoved(key);
                return;
            } catch (Exception e) {
                Slog.w(TAG, "Failed to remove hidden app notification: " + pkg, e);
            }
        }
"""
    t, ok1 = insert_before(
        text,
        "        cancelNotification(uid, callingPid, pkg, tag, id, 0,",
        cancel_hook + "\n",
    )

    enqueue_hook = """
        final AxSandboxService axSandboxEnq = AxSandboxService.get();
        if (axSandboxEnq != null && axSandboxEnq.isPackageHidden(pkg, userId)) {
            try {
                String key = pkg + "|" + (tag != null ? tag : "") + "|" + id;
                Icon appIcon = notification.getSmallIcon();
                CharSequence title = notification.extras.getCharSequence(Notification.EXTRA_TITLE);
                CharSequence textContent = notification.extras.getCharSequence(Notification.EXTRA_TEXT);
                PendingIntent contentIntent = notification.contentIntent;
                long postTime = System.currentTimeMillis();

                HiddenNotificationInfo info = new HiddenNotificationInfo(
                        key, pkg, appIcon, title, textContent, contentIntent, postTime, userId);

                axSandboxEnq.onHiddenNotificationPosted(info);
                return true;
            } catch (Exception e) {
                Slog.w(TAG, "Failed to redirect hidden app notification: " + pkg, e);
            }
        }
"""
    t, ok2 = insert_after(
        t,
        "        final UserHandle user = UserHandle.of(userId);",
        "\n" + enqueue_hook,
    )

    lock_tag = """
        final AxSandboxService axSandboxLock = AxSandboxService.get();
        if (axSandboxLock != null && axSandboxLock.hasAppLock(pkg, userId)) {
            notification.extras.putBoolean(AxSandboxManager.EXTRA_NOTIFICATION_APP_LOCKED, true);
        } else {
            notification.extras.remove(AxSandboxManager.EXTRA_NOTIFICATION_APP_LOCKED);
        }"""
    t, ok3 = insert_after(
        t,
        "        final NotificationRecord r = new NotificationRecord(getContext(), n, channel);",
        lock_tag,
    )
    if not (ok1 and ok2 and ok3):
        return text, False, f"NotificationManagerService anchors missing ({ok1},{ok2},{ok3})"
    return t, True, "wired hidden notification redirect & locked-app notification tag"


def wire_computer_engine(text: str) -> Tuple[str, bool, str]:
    for imp in [
        "import android.app.ActivityManagerInternal;",
        "import com.android.server.LocalServices;",
        "import com.android.server.wm.AxSandboxService;",
    ]:
        text = add_import(text, imp)

    helpers = """
    private static final Set<String> AX_SANDBOX_PACKAGES_SHOULD_NOT_HIDE = Set.of(
            "android",
            "android.media",
            "android.uid.system",
            "android.uid.shell",
            "android.uid.systemui",
            "com.android.permissioncontroller",
            "com.android.providers.downloads",
            "com.android.providers.downloads.ui",
            "com.android.providers.media",
            "com.android.providers.media.module",
            "com.android.providers.settings",
            "com.google.android.webview",
            "com.google.android.providers.media.module"
    );

    private ActivityManagerInternal mAxSandboxAmInternal = null;

    private ActivityManagerInternal getAxSandboxAmInternal() {
        if (mAxSandboxAmInternal == null) {
            mAxSandboxAmInternal = LocalServices.getService(ActivityManagerInternal.class);
        }
        return mAxSandboxAmInternal;
    }

    private boolean isAxSandboxSystemReady() {
        final ActivityManagerInternal ami = getAxSandboxAmInternal();
        return ami != null && ami.isBooted();
    }

    private boolean axSandboxShouldHideFromCaller(int callingUid, String targetPackage, int targetUserId) {
        if (!isAxSandboxSystemReady() || targetPackage == null) return false;
        final AxSandboxService sandbox = AxSandboxService.get();
        if (sandbox == null || !sandbox.isPackageHidden(targetPackage, targetUserId)) return false;
        if (AX_SANDBOX_PACKAGES_SHOULD_NOT_HIDE.contains(targetPackage)) return false;
        if (Process.isIsolated(callingUid) || Process.isSdkSandboxUid(callingUid)) return false;
        if (callingUid == Process.SYSTEM_UID || callingUid == Process.ROOT_UID) return false;

        String callingPkg = null;
        final ActivityManagerInternal ami = getAxSandboxAmInternal();
        if (ami != null) {
            callingPkg = ami.getPackageNameByPid(Binder.getCallingPid());
        }
        if (TextUtils.isEmpty(callingPkg)) return false;
        if (AX_SANDBOX_PACKAGES_SHOULD_NOT_HIDE.contains(callingPkg)) return false;
        if (AxSandboxService.BLACKLISTED_PACKAGES.contains(callingPkg)) return false;
        if (callingPkg.equals(targetPackage)) return false;
        return true;
    }

    private static final int AX_SPOOF_INSTALL_DISABLED = 0;
    private static final int AX_SPOOF_INSTALL_USER = 1;
    private static final int AX_SPOOF_INSTALL_SYSTEM = 2;
    private static final String AX_VENDING_PACKAGE = "com.android.vending";

    private int axSandboxShouldSpoofInstallSource(int callingUid, String targetPackage, int targetUserId) {
        if (!isAxSandboxSystemReady() || targetPackage == null) return AX_SPOOF_INSTALL_DISABLED;
        final AxSandboxService sandbox = AxSandboxService.get();
        if (sandbox == null || !sandbox.isPackageHidden(targetPackage, targetUserId)) {
            return AX_SPOOF_INSTALL_DISABLED;
        }
        if (callingUid == Process.SYSTEM_UID || callingUid == Process.ROOT_UID) {
            return AX_SPOOF_INSTALL_DISABLED;
        }
        if (Process.isIsolated(callingUid) || Process.isSdkSandboxUid(callingUid)) {
            return AX_SPOOF_INSTALL_DISABLED;
        }
        String callingPkg = null;
        final ActivityManagerInternal ami = getAxSandboxAmInternal();
        if (ami != null) {
            callingPkg = ami.getPackageNameByPid(Binder.getCallingPid());
        }
        if (callingPkg == null || AxSandboxService.BLACKLISTED_PACKAGES.contains(callingPkg)
                || callingPkg.equals(targetPackage)) {
            return AX_SPOOF_INSTALL_DISABLED;
        }
        final PackageStateInternal ps = mSettings.getPackage(targetPackage);
        if (ps != null && ps.isSystem()) {
            return AX_SPOOF_INSTALL_SYSTEM;
        }
        return AX_SPOOF_INSTALL_USER;
    }

    private boolean axSandboxIsAppDetached(String packageName, int userId) {
        if (!isAxSandboxSystemReady() || TextUtils.isEmpty(packageName)) return false;
        final AxSandboxService sandbox = AxSandboxService.get();
        if (sandbox == null || !sandbox.isPackageSandboxed(packageName, userId)) return false;

        final int callingUid = Binder.getCallingUid();
        String callingPackage = null;
        final ActivityManagerInternal ami = getAxSandboxAmInternal();
        if (ami != null) {
            callingPackage = ami.getPackageNameByPid(Binder.getCallingPid());
        }
        if (TextUtils.isEmpty(callingPackage)) return false;
        if (callingPackage.contains(AX_VENDING_PACKAGE)) return true;
        if (callingPackage.contains(packageName)) return false;
        if (packageName.contains("youtube")
                || packageName.contains("microg")
                || packageName.contains("revanced")
                || packageName.contains("gms")) {
            return false;
        }
        return !axSandboxIsCallerSystem(callingUid)
                && !Process.isIsolated(callingUid)
                && !Process.isSdkSandboxUid(callingUid);
    }

    private boolean axSandboxIsCallerSystem(int callingUid) {
        if (isSystemOrRootOrShell(callingUid)) return true;
        final SettingBase callingPs = mSettings.getSettingBase(UserHandle.getAppId(callingUid));
        if (callingPs == null) return false;
        final int callingFlags = callingPs.getFlags();
        return ((callingFlags & ApplicationInfo.FLAG_SYSTEM) == ApplicationInfo.FLAG_SYSTEM)
                || ((callingFlags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)
                        == ApplicationInfo.FLAG_UPDATED_SYSTEM_APP);
    }

    private ParceledListSlice<PackageInfo> axSandboxRecreatePackageList(
            int userId, ParceledListSlice<PackageInfo> list) {
        if (list == null) return null;
        List<PackageInfo> appList = new ArrayList<>(list.getList());
        appList.removeIf(info -> axSandboxIsAppDetached(info.packageName, userId));
        return new ParceledListSlice<>(appList);
    }

    private List<ApplicationInfo> axSandboxRecreateApplicationList(
            int userId, List<ApplicationInfo> list) {
        if (list == null) return null;
        List<ApplicationInfo> appList = new ArrayList<>(list);
        appList.removeIf(info -> axSandboxIsAppDetached(info.packageName, userId));
        return appList;
    }
"""
    steps: List[Tuple[str, bool]] = []
    t, ok = insert_before(text, "    @Override\n    public int getVersion() {", helpers + "\n")
    steps.append(("helpers", ok))

    t, ok = insert_after(
        t,
        "    public final ApplicationInfo getApplicationInfo(String packageName,\n"
        "            @PackageManager.ApplicationInfoFlagsBits long flags, int userId) {",
        "\n        if (axSandboxIsAppDetached(packageName, userId)) return null;\n"
        "        if (axSandboxShouldHideFromCaller(Binder.getCallingUid(), packageName, userId)) return null;",
    )
    steps.append(("getApplicationInfo", ok))

    t, ok = insert_after(
        t,
        "        if (!mUserManager.exists(userId)) return null;",
        "\n        if (axSandboxIsAppDetached(packageName, userId)) return null;\n"
        "        if (axSandboxShouldHideFromCaller(filterCallingUid, packageName, userId)) return null;",
    )
    steps.append(("getApplicationInfoInternal", ok))

    t, ok = insert_after(
        t,
        "        for (int i = resolveInfos.size() - 1; i >= 0; i--) {\n"
        "            final ResolveInfo info = resolveInfos.get(i);",
        "\n            if (info.activityInfo != null\n"
        "                    && axSandboxShouldHideFromCaller(filterCallingUid, info.activityInfo.packageName, userId)) {\n"
        "                resolveInfos.remove(i);\n"
        "                continue;\n"
        "            }",
    )
    steps.append(("applyPostResolutionFilter", ok))

    t, ok = insert_after(
        t,
        "    public final PackageInfo getPackageInfo(String packageName,\n"
        "            @PackageManager.PackageInfoFlagsBits long flags, int userId) {",
        "\n        if (axSandboxIsAppDetached(packageName, userId)) return null;\n"
        "        if (axSandboxShouldHideFromCaller(Binder.getCallingUid(), packageName, userId)) return null;",
    )
    steps.append(("getPackageInfo", ok))

    t, ok = replace_once(
        t,
        "        return getInstalledPackagesBody(flags, userId, callingUid);",
        "        return axSandboxRecreatePackageList(userId,\n"
        "                getInstalledPackagesBody(flags, userId, callingUid));",
    )
    steps.append(("getInstalledPackages", ok))

    t, ok = insert_after(
        t,
        "        final boolean packageArchivedForUser = ps != null && PackageArchiver.isArchived(\n"
        "                ps.getUserStateOrDefault(userId));",
        "\n        if (ps != null && (axSandboxIsAppDetached(ps.getPackageName(), userId)\n"
        "                || axSandboxShouldHideFromCaller(callingUid, ps.getPackageName(), userId))) {\n"
        "            return true;\n"
        "        }",
    )
    steps.append(("shouldFilterApplication", ok))

    t, ok = insert_after(
        t,
        "    private void addPackageHoldingPermissions(ArrayList<PackageInfo> list, PackageStateInternal ps,\n"
        "            String[] permissions, boolean[] tmp, @PackageManager.PackageInfoFlagsBits long flags,\n"
        "            int userId) {",
        "\n        if (axSandboxShouldHideFromCaller(Binder.getCallingUid(), ps.getPackageName(), userId)) return;",
    )
    steps.append(("addPackageHoldingPermissions", ok))

    t, ok = insert_after(
        t,
        "    @Override\n"
        "    public String getInstallerPackageName(@NonNull String packageName, @UserIdInt int userId) {\n"
        "        final int callingUid = Binder.getCallingUid();",
        "\n        int axSpoofResult = axSandboxShouldSpoofInstallSource(callingUid, packageName, userId);\n"
        "        if (axSpoofResult == AX_SPOOF_INSTALL_USER) return AX_VENDING_PACKAGE;\n"
        "        if (axSpoofResult == AX_SPOOF_INSTALL_SYSTEM) return null;",
    )
    steps.append(("getInstallerPackageName", ok))

    t, ok = insert_after(
        t,
        "        enforceCrossUserPermission(callingUid, userId, false /* requireFullPermission */,\n"
        '                false /* checkShell */, "getInstallSourceInfo");',
        "\n        int axSpoofResult = axSandboxShouldSpoofInstallSource(callingUid, packageName, userId);\n"
        "        if (axSpoofResult == AX_SPOOF_INSTALL_USER) {\n"
        "            return new InstallSourceInfo(\n"
        "                    AX_VENDING_PACKAGE, null, AX_VENDING_PACKAGE,\n"
        "                    AX_VENDING_PACKAGE, AX_VENDING_PACKAGE,\n"
        "                    android.content.pm.PackageInstaller.PACKAGE_SOURCE_STORE);\n"
        "        }\n"
        "        if (axSpoofResult == AX_SPOOF_INSTALL_SYSTEM) {\n"
        "            return new InstallSourceInfo(\n"
        "                    null, null, null, null, null,\n"
        "                    android.content.pm.PackageInstaller.PACKAGE_SOURCE_UNSPECIFIED);\n"
        "        }",
    )
    steps.append(("getInstallSourceInfo", ok))

    t, ok = insert_after(
        t,
        "    public boolean isCallerInstallerOfRecord(@NonNull AndroidPackage pkg, int callingUid) {\n"
        "        if (pkg == null) {\n"
        "            return false;\n"
        "        }",
        "\n        if (axSandboxShouldSpoofInstallSource(\n"
        "                callingUid, pkg.getPackageName(), UserHandle.getUserId(callingUid))\n"
        "                != AX_SPOOF_INSTALL_DISABLED) {\n"
        "            return false;\n"
        "        }",
    )
    steps.append(("isCallerInstallerOfRecord", ok))

    failed = [name for name, ok_ in steps if not ok_]
    if failed:
        return text, False, f"ComputerEngine anchors failed: {failed}"
    return t, True, "wired axSandbox* hide/detach/install-source-spoof hooks"


def wire_launcher_apps_service(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import com.android.server.wm.AxSandboxService;")
    t, ok1 = insert_after(
        text,
        "            List<LauncherActivityInfoInternal> results = new ArrayList<>();",
        "\n            String axCallingPkg = mActivityManagerInternal.getPackageNameByPid(Binder.getCallingPid());\n"
        "            boolean isCallerSandboxApp = axCallingPkg != null\n"
        "                    && axCallingPkg.contains(AxSandboxService.SANDBOX_PACKAGE);\n"
        "            List<String> axHiddenPkgs = Collections.emptyList();\n"
        "            List<String> axLauncherHiddenPkgs = Collections.emptyList();\n"
        "            if (!isCallerSandboxApp) {\n"
        "                final AxSandboxService sandbox = AxSandboxService.get();\n"
        "                if (sandbox != null) {\n"
        "                    try {\n"
        "                        axHiddenPkgs = sandbox.getHiddenPackages(user.getIdentifier());\n"
        "                        axLauncherHiddenPkgs = sandbox.getHiddenFromLauncherPackages(user.getIdentifier());\n"
        "                    } catch (Exception e) {\n"
        "                        Slog.e(TAG, \"Failed to retrieve hidden lists from AxSandboxService\", e);\n"
        "                    }\n"
        "                }\n"
        "            }",
    )
    t, ok2 = insert_after(
        t,
        "                final String packageName = ri.activityInfo.packageName;\n"
        "                if (packageName == null) {\n"
        "                    // should not happen\n"
        "                    continue;\n"
        "                }",
        "\n                if (!isCallerSandboxApp && (axHiddenPkgs.contains(packageName)\n"
        "                        || axLauncherHiddenPkgs.contains(packageName))) {\n"
        "                    continue;\n"
        "                }",
    )
    if not (ok1 and ok2):
        return text, False, f"LauncherAppsService anchors missing ({ok1},{ok2})"
    return t, True, "wired hidden & launcher-hidden filtering in LauncherAppsService"


def wire_uri_grants(text: str) -> Tuple[str, bool, str]:
    t, ok = replace_once(
        text,
        '            if ("com.android.settings.files".equals(grantUri.uri.getAuthority())\n'
        '                    || "com.android.settings.module_licenses".equals(grantUri.uri.getAuthority())) {',
        '            if ("com.android.settings.files".equals(grantUri.uri.getAuthority())\n'
        '                    || "com.android.settings.module_licenses".equals(grantUri.uri.getAuthority())\n'
        '                    || "com.android.axion.sandbox.vault".equals(grantUri.uri.getAuthority())) {',
    )
    if not ok:
        return text, False, "Could not locate settings.module_licenses exemption in UriGrantsManagerService.java"
    return t, True, "exempted com.android.axion.sandbox.vault authority for system UID grants"


# ---------------------------------------------------------------------------
# 7. WindowManager App Lock Hooks
# ---------------------------------------------------------------------------

def wire_activity_record(text: str) -> Tuple[str, bool, str]:
    steps: List[Tuple[str, bool]] = []
    t, ok = insert_after(
        text,
        "    private int getStartingWindowType(boolean newTask, boolean taskSwitch, boolean processRunning,\n"
        "            boolean allowTaskSnapshot, boolean activityCreated, boolean activityAllDrawn,\n"
        "            TaskSnapshot snapshot) {",
        "\n        final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "        boolean isAppLockerActivity = axSandbox != null\n"
        "                && axSandbox.isAppLockerActivity(this.intent.getComponent());\n"
        "        if ((axSandbox != null && axSandbox.isAppLocked(this)) || isAppLockerActivity) {\n"
        "            return (isAppLockerActivity || processRunning)\n"
        "                    ? STARTING_WINDOW_TYPE_NONE : STARTING_WINDOW_TYPE_SPLASH_SCREEN;\n"
        "        }",
    )
    steps.append(("getStartingWindowType", ok))

    t, ok = insert_after(
        t,
        "    private void finishActivityResults(int resultCode, Intent resultData,\n"
        "            NeededUriGrants resultGrants) {",
        "\n        final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "        if (axSandbox != null && axSandbox.checkUnlockApp(this, resultCode, resultData)) {\n"
        "            resultTo = null;\n"
        "        }",
    )
    steps.append(("finishActivityResults", ok))

    t, ok = insert_after(
        t,
        "    void handleAppDied() {",
        "\n        final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "        if (axSandbox != null) axSandbox.onAppDied(packageName, mUserId);",
    )
    steps.append(("handleAppDied", ok))

    t, ok = insert_after(
        t,
        "        } else if (fromActivity.mStartingData != null) {",
        "\n            final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "            if (axSandbox != null && axSandbox.isAppLockerActivity(this.intent.getComponent())) {\n"
        "                return false;\n"
        "            }",
    )
    steps.append(("transferStartingWindow", ok))

    t, ok = replace_once(
        t,
        "        if (isNoHistory()) {\n"
        "            if (!task.shouldSleepActivities()) {",
        "        if (isNoHistory()) {\n"
        "            final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "            if (axSandbox != null && axSandbox.isAppLocked(this)) {\n"
        '                Slog.d(TAG_STATES, "AppLocker: Skip no-history finish for locked app " + this);\n'
        "            } else if (!task.shouldSleepActivities()) {",
    )
    steps.append(("stopIfPossible", ok))

    t, ok = insert_before(
        t,
        "        return true;\n    }\n",
        "        final AxSandboxService axSandboxSnap = AxSandboxService.get();\n"
        "        if (axSandboxSnap != null && (axSandboxSnap.isAppLocked(this)\n"
        "                || axSandboxSnap.isAppLockerActivity(this.intent.getComponent()))) {\n"
        "            return false;\n"
        "        }\n\n",
    )
    # Better: target allowTaskSnapshot specifically
    m = re.search(r"(private boolean allowTaskSnapshot\(\)\s*\{[\s\S]*?)(        return true;\n    \})", text if not ok else t)
    if m:
        # Undo generic insert_before if we used it, and insert specifically in allowTaskSnapshot
        pass
    # Re-apply cleanly on allowTaskSnapshot only:
    t2 = t
    if "axSandboxSnap" in t2:
        # Verify it landed inside allowTaskSnapshot; if not, relocate it
        m_allow = re.search(r"private boolean allowTaskSnapshot\(\)\s*\{[\s\S]*?\n    \}", t2)
        if not (m_allow and "axSandboxSnap" in m_allow.group(0)):
            t2 = t2.replace(
                "        final AxSandboxService axSandboxSnap = AxSandboxService.get();\n"
                "        if (axSandboxSnap != null && (axSandboxSnap.isAppLocked(this)\n"
                "                || axSandboxSnap.isAppLockerActivity(this.intent.getComponent()))) {\n"
                "            return false;\n"
                "        }\n\n",
                "",
                1,
            )
            m_allow = re.search(r"(private boolean allowTaskSnapshot\(\)\s*\{[\s\S]*?)(        return true;\n    \})", t2)
            if m_allow:
                t2 = (
                    t2[: m_allow.start(2)]
                    + "        final AxSandboxService axSandboxSnap = AxSandboxService.get();\n"
                    + "        if (axSandboxSnap != null && (axSandboxSnap.isAppLocked(this)\n"
                    + "                || axSandboxSnap.isAppLockerActivity(this.intent.getComponent()))) {\n"
                    + "            return false;\n"
                    + "        }\n\n"
                    + t2[m_allow.start(2) :]
                )
                steps.append(("allowTaskSnapshot", True))
            else:
                steps.append(("allowTaskSnapshot", False))
        else:
            steps.append(("allowTaskSnapshot", True))
    else:
        steps.append(("allowTaskSnapshot", False))

    failed = [name for name, ok_ in steps if not ok_]
    if failed:
        return text, False, f"ActivityRecord anchors failed: {failed}"
    return t2, True, "wired 6 ActivityRecord app-lock hooks"


def wire_activity_starter(text: str) -> Tuple[str, bool, str]:
    hook = """
                    if (mRequest.intent != null && mRequest.intent.getComponent() != null) {
                        String targetPkg = mRequest.intent.getComponent().getPackageName();
                        String callerPkg = mRequest.callingPackage;
                        int targetUserId = mRequest.userId;
                        final AxSandboxService axSandbox = AxSandboxService.get();
                        if (axSandbox != null && targetPkg != null
                                && axSandbox.isPackageHidden(targetPkg, targetUserId)
                                && !AxSandboxService.BLACKLISTED_PACKAGES.contains(callerPkg)
                                && !targetPkg.equals(callerPkg)) {
                            int callerUid = mRequest.callingUid;
                            if (callerUid != android.os.Process.SYSTEM_UID
                                    && callerUid != android.os.Process.ROOT_UID) {
                                return ActivityManager.START_CLASS_NOT_FOUND;
                            }
                        }
                    }
"""
    t, ok = insert_before(text, "                    res = resolveToHeavyWeightSwitcherIfNeeded();", hook + "\n")
    if not ok:
        return text, False, "Could not locate resolveToHeavyWeightSwitcherIfNeeded in ActivityStarter.java"
    return t, True, "wired hidden-app launch blocking"


def wire_activity_task_supervisor(text: str) -> Tuple[str, bool, str]:
    t, ok1 = insert_after(
        text,
        "            mBalController.checkActivityAllowedToClearTask(\n"
        "                            task, callingUid, callingPid, callerActivityClassName);",
        "\n            final AxSandboxService sandboxService = AxSandboxService.get();\n"
        "            if (sandboxService != null) {\n"
        "                sandboxService.removeTask(task, reason);\n"
        "            }",
    )
    t, ok2 = insert_before(
        t,
        "                if (moveHomeTaskForward) {",
        "                final AxSandboxService axSandboxRecents = AxSandboxService.get();\n"
        "                if (axSandboxRecents != null) {\n"
        "                    axSandboxRecents.clearUnlockedApp();\n"
        '                    axSandboxRecents.lockTopApp(task, "startActivityFromRecents");\n'
        "                }\n\n",
    )
    if not (ok1 and ok2):
        return text, False, f"ActivityTaskSupervisor anchors missing ({ok1},{ok2})"
    return t, True, "wired removeTask & startActivityFromRecents hooks"


def wire_display_content(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_before(
        text,
        "        if (newFocus != null && isDefaultDisplay) {",
        "        if (mDisplayId == DEFAULT_DISPLAY && newFocus != null) {\n"
        "            final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "            if (axSandbox != null) axSandbox.onAppFocusChanged(newFocus, newTask);\n"
        "        }\n\n",
    )
    if not ok:
        t, ok = insert_after(
            text,
            "        if (newFocus != null) {\n"
            "            newTask = newFocus.getTask();\n"
            "        }",
            "\n        if (mDisplayId == DEFAULT_DISPLAY && newFocus != null) {\n"
            "            final AxSandboxService axSandbox = AxSandboxService.get();\n"
            "            if (axSandbox != null) axSandbox.onAppFocusChanged(newFocus, newTask);\n"
            "        }",
        )
    if not ok:
        return text, False, "Could not locate setFocusedApp hook point in DisplayContent.java"
    return t, True, "wired onAppFocusChanged"


def wire_keyguard_controller(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_before(
        text,
        "        // Update the sleep token first such that ensureActivitiesVisible has correct sleep token",
        "        if (displayId == DEFAULT_DISPLAY && keyguardChanged) {\n"
        "            final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "            if (axSandbox != null) axSandbox.setKeyguardDoneLocked(!keyguardShowing);\n"
        "        }\n\n",
    )
    if not ok:
        return text, False, "Could not locate updateKeyguardSleepToken in KeyguardController.java"
    return t, True, "wired setKeyguardDoneLocked"


def wire_recent_tasks(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_after(
        text,
        "        if (!getTasksAllowed) {\n"
        "            Task.trimIneffectiveInfo(tr, rti);\n"
        "        }",
        "\n        final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "        if (axSandbox != null) axSandbox.isTopAppLocked(rti, tr.effectiveUid);",
    )
    if not ok:
        return text, False, "Could not locate createRecentTaskInfo anchor in RecentTasks.java"
    return t, True, "wired isTopAppLocked"


def wire_task(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_after(
        text,
        "        if (prevWindowingMode != getWindowingMode()) {\n"
        "            taskDisplayArea.onRootTaskWindowingModeChanged(this);",
        "\n            final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "            if (axSandbox != null) axSandbox.onWindowingModeChanged(this, prevWindowingMode);",
    )
    if not ok:
        return text, False, "Could not locate onRootTaskWindowingModeChanged in Task.java"
    return t, True, "wired onWindowingModeChanged"


def wire_task_fragment(text: str) -> Tuple[str, bool, str]:
    t, ok1 = insert_before(
        text,
        "        final ActivityRecord prevR = mResumedActivity;",
        "        final AxSandboxService axSandboxResume = AxSandboxService.get();\n"
        "        if (axSandboxResume != null && axSandboxResume.checkLockApp(mResumedActivity, r)) {\n"
        "            return;\n"
        "        }\n\n",
    )
    t, ok2 = insert_before(
        t,
        "        if (pausing) {\n"
        '            ProtoLog.v(WM_DEBUG_STATES, "resumeTopActivity: Skip resume: need to"',
        "        final AxSandboxService axSandboxTop = AxSandboxService.get();\n"
        "        if (axSandboxTop != null && axSandboxTop.checkLockApp(prev, next)) {\n"
        "            return true;\n"
        "        }\n",
    )
    if not (ok1 and ok2):
        return text, False, f"TaskFragment anchors missing ({ok1},{ok2})"
    return t, True, "wired checkLockApp in setResumedActivity & resumeTopActivity"


def wire_transition(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_after(
        text,
        "            dc.getInputMonitor().setActiveRecents(null /* task */, null /* layer */);\n"
        "            dc.getInputMonitor().updateInputWindowsLw(false /* force */);",
        "\n            if (mRecentsDisplayId == DEFAULT_DISPLAY) {\n"
        "                final AxSandboxService axSandbox = AxSandboxService.get();\n"
        "                if (axSandbox != null) axSandbox.clearUnlockedApp(dc.mFocusedApp);\n"
        "            }",
    )
    if not ok:
        return text, False, "Could not locate finishTransition recents anchor in Transition.java"
    return t, True, "wired clearUnlockedApp on recents transition finish"


# ---------------------------------------------------------------------------
# 8. SystemUI AppLocker Integration
# ---------------------------------------------------------------------------

def wire_sysui_startable_module(text: str) -> Tuple[str, bool, str]:
    text = add_kt_import(text, "import com.axion.applocker.AxAppLockerHelper")
    idx = text.rfind("}")
    if idx == -1:
        return text, False, "Could not find closing brace in SystemUICoreStartableModule.kt"
    binding = """
    @Binds
    @IntoMap
    @ClassKey(AxAppLockerHelper::class)
    abstract fun bindAxAppLockerHelper(impl: AxAppLockerHelper): CoreStartable
"""
    return text[:idx] + binding + text[idx:], True, "bound AxAppLockerHelper CoreStartable"


def wire_sysui_framework_services(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import android.app.AxSandboxManager;")
    idx = text.rfind("}")
    if idx == -1:
        return text, False, "Could not find closing brace in FrameworkServicesModule.java"
    provider = """
    @Provides
    @Singleton
    @Nullable
    static AxSandboxManager provideAxSandboxManager(Context context) {
        return context.getSystemService(AxSandboxManager.class);
    }
"""
    return text[:idx] + provider + text[idx:], True, "provided AxSandboxManager in SystemUI Dagger"


def wire_custom_tile(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import com.axion.applocker.AxAppLockerHelper;")
    t, ok1 = insert_after(
        text,
        "    private final IUriGrantsManager mIUriGrantsManager;",
        "\n    private final AxAppLockerHelper mAxAppLockerHelper;",
    )
    t, ok2 = replace_once(
        t,
        "            IUriGrantsManager uriGrantsManager\n    ) {",
        "            IUriGrantsManager uriGrantsManager,\n"
        "            AxAppLockerHelper axAppLockerHelper\n    ) {",
    )
    t, ok3 = insert_after(
        t,
        "        mIUriGrantsManager = uriGrantsManager;",
        "\n        mAxAppLockerHelper = axAppLockerHelper;",
    )
    t, ok4 = insert_after(
        t,
        "        if (mTile.getState() == Tile.STATE_UNAVAILABLE) {\n"
        "            return;\n"
        "        }",
        "\n\n        if (mAxAppLockerHelper.needsAuth(mComponent.getPackageName(), mUser)) {\n"
        "            mAxAppLockerHelper.promptUnlock(mComponent.getPackageName(), mUser);\n"
        "            return;\n"
        "        }",
    )
    if not (ok1 and ok2 and ok3 and ok4):
        return text, False, f"CustomTile anchors missing ({ok1},{ok2},{ok3},{ok4})"
    return t, True, "gated CustomTile clicks with AxAppLockerHelper"


def wire_qs_controller_impl(text: str) -> Tuple[str, bool, str]:
    idx = text.rfind("}")
    if idx == -1:
        return text, False, "Could not find closing brace in QuickSettingsControllerImpl.java"
    method = """
    public final void onAppLockerUpdated(String packageName) {
        NotificationStackScrollLayoutController controller = mNotificationStackScrollLayoutController;
        if (controller == null || controller.getView() == null) {
            return;
        }
        NotificationStackScrollLayout view = controller.getView();
        view.post(() -> view.onAppLockerUpdate(packageName));
    }
"""
    return text[:idx] + method + text[idx:], True, "added onAppLockerUpdated"


def wire_notif_lockscreen_user_mgr(text: str) -> Tuple[str, bool, str]:
    t, ok = insert_after(
        text,
        "    void removeNotificationStateChangedListener(NotificationStateChangedListener listener);",
        "\n\n    default void onAppLockRefresh() {}",
    )
    if not ok:
        return text, False, "Could not locate removeNotificationStateChangedListener"
    return t, True, "added onAppLockRefresh()"


def wire_notif_lockscreen_user_mgr_impl(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import android.app.AxSandboxManager;")
    text = add_import(text, "import com.axion.applocker.AxAppLockerHelper;")

    t, ok1 = insert_after(
        text,
        "    private final Lazy<DeviceUnlockedInteractor> mDeviceUnlockedInteractorLazy;",
        "\n    private final AxAppLockerHelper mAxAppLockerHelper;",
    )
    t, ok2 = replace_once(
        t,
        "            @Background CoroutineScope coroutineScope\n    ) {",
        "            @Background CoroutineScope coroutineScope,\n"
        "            AxAppLockerHelper axAppLockerHelper\n    ) {",
    )
    t, ok3 = insert_after(
        t,
        "        mDeviceUnlockedInteractorLazy = deviceUnlockedInteractorLazy;",
        "\n        mAxAppLockerHelper = axAppLockerHelper;\n"
        "        mAxAppLockerHelper.addRefreshListener(this::notifyNotificationStateChanged);",
    )
    t, ok4 = insert_after(
        t,
        "    public @RedactionType int getRedactionType(NotificationEntry ent) {\n"
        "        int userId = ent.getSbn().getUserId();",
        "\n\n        if (ent.getSbn().getNotification().extras\n"
        "                        .getBoolean(AxSandboxManager.EXTRA_NOTIFICATION_APP_LOCKED, false)\n"
        "                && mAxAppLockerHelper.needsAuth(\n"
        "                        ent.getSbn().getPackageName(), ent.getSbn().getUserId())) {\n"
        "            return REDACTION_TYPE_PUBLIC;\n"
        "        }",
    )
    t, ok5 = insert_before(
        t,
        "    private void notifyNotificationStateChanged() {",
        "    @Override\n"
        "    public void onAppLockRefresh() {\n"
        "        notifyNotificationStateChanged();\n"
        "    }\n\n",
    )
    if not (ok1 and ok2 and ok3 and ok4 and ok5):
        return text, False, f"NotificationLockscreenUserManagerImpl anchors missing ({ok1},{ok2},{ok3},{ok4},{ok5})"
    return t, True, "wired locked-app notification redaction"


def wire_notif_entry(text: str) -> Tuple[str, bool, str]:
    t, ok = replace_once(
        text,
        "        getRow().setSensitive(sensitive, deviceSensitive);",
        "        if (getRow() != null) {\n"
        "            getRow().setSensitive(sensitive, deviceSensitive);\n"
        "        }",
    )
    if not ok:
        return text, False, "Could not locate getRow().setSensitive in NotificationEntry.java"
    return t, True, "null-guarded getRow().setSensitive"


def wire_sensitive_content_coordinator(text: str) -> Tuple[str, bool, str]:
    text = add_kt_import(text, "import android.app.AxSandboxManager")
    text = add_kt_import(text, "import com.axion.applocker.AxAppLockerHelper")
    t, ok1 = insert_after(
        text,
        "    private val sceneInteractor: SceneInteractor,",
        "\n    private val axAppLockerHelper: AxAppLockerHelper,",
    )
    t, ok2 = insert_before(
        t,
        "    override fun attach(pipeline: NotifPipeline) {",
        "    private val onAppLockStateChanged = Runnable {\n"
        '        invalidateList("applock-state-changed")\n'
        "    }\n\n",
    )
    t, ok3 = insert_before(
        t,
        "        pipeline.addOnBeforeRenderListListener(this)",
        "        axAppLockerHelper.addRefreshListener(onAppLockStateChanged)\n",
    )
    t, ok4 = replace_once(
        t,
        "            val needsRedaction =\n"
        "                lockscreenUserManager.getRedactionType(entry) != REDACTION_TYPE_NONE\n"
        "            val isSensitive = userPublic && needsRedaction\n"
        "            entry.setSensitive(isSensitive || shouldProtectNotification, deviceSensitive)",
        "            val isAppLocked =\n"
        "                entry.sbn.notification.extras.getBoolean(\n"
        "                    AxSandboxManager.EXTRA_NOTIFICATION_APP_LOCKED,\n"
        "                    false,\n"
        "                ) &&\n"
        "                    axAppLockerHelper.needsAuth(entry.sbn.packageName, entry.sbn.user.identifier)\n"
        "            val needsRedaction =\n"
        "                isAppLocked || lockscreenUserManager.getRedactionType(entry) != REDACTION_TYPE_NONE\n"
        "            val isSensitive = userPublic && needsRedaction\n"
        "            entry.setSensitive(\n"
        "                isSensitive || shouldProtectNotification,\n"
        "                isAppLocked || deviceSensitive,\n"
        "            )",
    )
    if not (ok1 and ok2 and ok3 and ok4):
        return text, False, f"SensitiveContentCoordinator anchors missing ({ok1},{ok2},{ok3},{ok4})"
    return t, True, "wired SensitiveContentCoordinator app-lock redaction"


def wire_expandable_notif_row(text: str) -> Tuple[str, bool, str]:
    for imp in [
        "import android.app.AxSandboxManager;",
        "import android.service.notification.StatusBarNotification;",
        "import com.axion.applocker.AxAppLockerHelper;",
    ]:
        text = add_import(text, imp)

    steps: List[Tuple[str, bool]] = []
    t, ok = insert_after(
        text,
        "    private NotificationActivityStarter mNotificationActivityStarter;",
        "\n    private AxAppLockerHelper mAxAppLockerHelper;",
    )
    steps.append(("field", ok))

    t, ok = insert_after(
        t,
        "    private void toggleExpansionState(View v, boolean shouldLogExpandClickMetric) {",
        "\n        if (doesNotificationNeedAuth() && !isOnKeyguard()) {\n"
        "            promptAppUnlock();\n"
        "            return;\n"
        "        }",
    )
    steps.append(("toggleExpansionState", ok))

    helpers = """
    private StatusBarNotification getAppLockSbn() {
        if (NotificationBundleUi.isEnabled()) {
            return mEntryAdapter != null ? mEntryAdapter.getSbn() : null;
        }
        return mEntry != null ? mEntry.getSbn() : null;
    }

    private boolean isNotificationAppLocked() {
        if (mAxAppLockerHelper == null) return false;
        StatusBarNotification sbn = getAppLockSbn();
        if (sbn == null) return false;
        if (!sbn.getNotification().extras
                .getBoolean(AxSandboxManager.EXTRA_NOTIFICATION_APP_LOCKED, false)) {
            return false;
        }
        return mAxAppLockerHelper.needsAuth(sbn.getPackageName(), sbn.getUserId());
    }

    private boolean doesNotificationNeedAuth() {
        if (mAxAppLockerHelper == null) return false;
        StatusBarNotification sbn = getAppLockSbn();
        if (sbn == null) return false;
        return mAxAppLockerHelper.needsAuth(sbn.getPackageName(), sbn.getUserId());
    }

    private void promptAppUnlock() {
        if (mAxAppLockerHelper == null) return;
        StatusBarNotification sbn = getAppLockSbn();
        if (sbn == null) return;
        mAxAppLockerHelper.promptUnlock(sbn.getPackageName(), sbn.getUserId());
    }
"""
    t, ok = insert_before(t, "    private boolean mKeepInParentForDismissAnimation;", helpers + "\n")
    steps.append(("helpers", ok))

    t, ok = replace_once(
        t,
        "            NotificationActivityStarter notificationActivityStarter) {",
        "            NotificationActivityStarter notificationActivityStarter,\n"
        "            AxAppLockerHelper axAppLockerHelper) {",
    )
    steps.append(("initialize_sig", ok))

    t, ok = insert_after(
        t,
        "        mNotificationActivityStarter = notificationActivityStarter;",
        "\n        mAxAppLockerHelper = axAppLockerHelper;",
    )
    steps.append(("initialize_assign", ok))

    t, ok = replace_once(
        t,
        "            if (mSensitive && mHideSensitiveForIntrinsicHeight) {\n"
        "                return getMinHeight();\n"
        "            }\n"
        "            if (mIsSummaryWithChildren) {",
        "            if ((mSensitive && mHideSensitiveForIntrinsicHeight) || isNotificationAppLocked()) {\n"
        "                return getMinHeight();\n"
        "            }\n"
        "            if (mIsSummaryWithChildren) {",
    )
    steps.append(("intrinsicHeight_bundle", ok))

    t, ok = insert_after(
        t,
        "            if (isChildInGroup() && !isGroupExpanded()) {\n"
        "                return mPrivateLayout.getMinHeight();\n"
        "            }",
        " else if (isNotificationAppLocked()) {\n"
        "                return getMinHeight();\n"
        "            }",
    )
    steps.append(("intrinsicHeight_classic", ok))

    t, ok = insert_after(
        t,
        "            getShowingLayout().requestSelectLayout(/* needsAnimation= */ true);\n"
        "        }",
        "\n        updateAppLockedShowingState();\n"
        "    }\n\n"
        "    private void updateAppLockedShowingState() {\n"
        "        boolean wasPublic = mShowingPublic;\n"
        "        mShowingPublic = (mSensitive && mHideSensitiveForIntrinsicHeight)\n"
        "                || isNotificationAppLocked();\n"
        "        if (wasPublic != mShowingPublic) {\n"
        "            if (mShowingPublicInitialized) {\n"
        "                mPublicLayout.setVisibility(mShowingPublic ? View.VISIBLE : View.INVISIBLE);\n"
        "                updateChildrenVisibility();\n"
        "            }\n"
        "            notifyHeightChanged(true);\n"
        "        }",
    )
    steps.append(("setSensitive", ok))

    t, ok = replace_once(
        t,
        "        mShowingPublic = mSensitive && hideSensitive;",
        "        mShowingPublic = (mSensitive && hideSensitive) || isNotificationAppLocked();",
    )
    steps.append(("setHideSensitive", ok))

    t, ok = insert_after(
        t,
        "    private boolean shouldShowPublic() {",
        "\n        if (isNotificationAppLocked()) {\n"
        "            return true;\n"
        "        }",
    )
    steps.append(("shouldShowPublic", ok))

    failed = [name for name, ok_ in steps if not ok_]
    if failed:
        return text, False, f"ExpandableNotificationRow anchors failed: {failed}"
    return t, True, "wired ExpandableNotificationRow app-lock redaction & unlock prompt"


def wire_expandable_notif_row_controller(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import com.axion.applocker.AxAppLockerHelper;")
    t, ok1 = insert_after(
        text,
        "    private final NotificationActivityStarter mNotificationActivityStarter;",
        "\n    private final AxAppLockerHelper mAxAppLockerHelper;",
    )
    t, ok2 = replace_once(
        t,
        "            NotificationActivityStarter notificationActivityStarter) {",
        "            NotificationActivityStarter notificationActivityStarter,\n"
        "            AxAppLockerHelper axAppLockerHelper) {",
    )
    t, ok3 = insert_after(
        t,
        "        mNotificationActivityStarter = notificationActivityStarter;",
        "\n        mAxAppLockerHelper = axAppLockerHelper;",
    )
    t, ok4 = replace_once(
        t,
        "                mNotificationActivityStarter\n        );",
        "                mNotificationActivityStarter,\n"
        "                mAxAppLockerHelper\n        );",
    )
    if not (ok1 and ok2 and ok3 and ok4):
        return text, False, f"ExpandableNotificationRowController anchors missing ({ok1},{ok2},{ok3},{ok4})"
    return t, True, "passed AxAppLockerHelper to ExpandableNotificationRow"


def wire_nssl(text: str) -> Tuple[str, bool, str]:
    text = add_import(text, "import android.service.notification.StatusBarNotification;")
    idx = text.rfind("}")
    if idx == -1:
        return text, False, "Could not find closing brace in NotificationStackScrollLayout.java"
    method = """
    public void onAppLockerUpdate(String packageName) {
        boolean hideSensitive = mAmbientState.isHideSensitive();
        int childCount = getChildCount();
        for (int i = 0; i < childCount; i++) {
            ExpandableView child = getChildAtIndex(i);
            if (child instanceof ExpandableNotificationRow row) {
                NotificationEntry entry = row.getEntry();
                if (entry == null) continue;
                StatusBarNotification sbn = entry.getSbn();
                if (packageName != null && !packageName.equals(sbn.getPackageName())) {
                    continue;
                }
                row.setHideSensitive(hideSensitive, false, 0, 0);
                onChildHeightChanged(child, true);
            }
        }
        updateContentHeight();
    }
"""
    return text[:idx] + method + text[idx:], True, "added onAppLockerUpdate"


def wire_notif_activity_starter(text: str) -> Tuple[str, bool, str]:
    for imp in [
        "import android.app.AxSandboxManager;",
        "import com.android.systemui.statusbar.notification.shared.NotificationBundleUi;",
        "import com.axion.applocker.AxAppLockerHelper;",
    ]:
        text = add_import(text, imp)

    t, ok1 = insert_after(
        text,
        "    private final OnUserInteractionCallback mOnUserInteractionCallback;",
        "\n    private final AxAppLockerHelper mAxAppLockerHelper;",
    )
    t, ok2 = replace_once(
        t,
        "            UserTracker userTracker) {",
        "            UserTracker userTracker,\n"
        "            AxAppLockerHelper axAppLockerHelper) {",
    )
    t, ok3 = insert_after(
        t,
        "        mUserTracker = userTracker;",
        "\n        mAxAppLockerHelper = axAppLockerHelper;",
    )
    t, ok4 = insert_before(
        t,
        "        OnKeyguardDismissedAction action =",
        "        if (shouldOpenLockedShadeForAppLockedNotification(entry, row)) {\n"
        "            openLockedShadeForAppLockedNotification(entry, row);\n"
        "            return;\n"
        "        }\n",
    )
    helpers = """
    private boolean shouldOpenLockedShadeForAppLockedNotification(
            NotificationEntry entry,
            ExpandableNotificationRow row) {
        StatusBarNotification sbn = entry.getSbn();
        return mKeyguardStateController.isShowing()
                && row.isOnKeyguard()
                && sbn.getNotification().extras.getBoolean(
                        AxSandboxManager.EXTRA_NOTIFICATION_APP_LOCKED, false)
                && mAxAppLockerHelper.needsAuth(sbn.getPackageName(), sbn.getUserId());
    }

    private void openLockedShadeForAppLockedNotification(
            NotificationEntry entry,
            ExpandableNotificationRow row) {
        if (NotificationBundleUi.isEnabled()) {
            mPresenter.onExpandClicked(row, row.getEntryAdapter(), true);
        } else {
            mPresenter.onExpandClicked(entry, row, true);
        }
    }
"""
    t, ok5 = insert_before(
        t,
        "    private void performActionAfterKeyguardDismissed(NotificationEntry entry,",
        helpers + "\n",
    )
    if not (ok1 and ok2 and ok3 and ok4 and ok5):
        return text, False, f"StatusBarNotificationActivityStarter anchors missing ({ok1},{ok2},{ok3},{ok4},{ok5})"
    return t, True, "wired keyguard locked-app notification tap handling"


def verify_tree(root: Path) -> int:
    checks = [
        ("vendor/axion/sandbox/ax_sandbox/common/Android.bp", "ax_sandbox_common_sources"),
        ("vendor/axion/sandbox/ax_sandbox/server/Android.bp", "ax_sandbox_server_sources"),
        ("vendor/axion/sandbox/ax_sandbox/shared/Android.bp", "ax_sandbox_shared"),
        ("packages/apps/AxSandbox/Android.bp", 'name: "AxSandbox"'),
        ("vendor/voltage/config/packages.mk", "AxSandbox"),
        ("frameworks/base/core/java/Android.bp", ":ax_sandbox_common_sources"),
        ("frameworks/base/services/core/Android.bp", ":ax_sandbox_server_sources"),
        ("frameworks/base/core/java/android/content/Context.java", "AX_SANDBOX_SERVICE"),
        ("frameworks/base/core/java/android/app/IActivityManager.aidl", "isSandboxAppLocked"),
        ("frameworks/base/core/java/com/android/internal/app/HiddenNotificationInfo.java", "HiddenNotificationInfo"),
        ("frameworks/base/services/java/com/android/server/SystemServer.java", "StartAxSandboxService"),
        ("frameworks/base/services/core/java/com/android/server/am/ActivityManagerService.java", "isSandboxAppLocked"),
        ("frameworks/base/services/core/java/com/android/server/net/NetworkPolicyManagerService.java", "setSandboxNetworkRestrictedPackagesInternal"),
        ("frameworks/base/services/core/java/com/android/server/pm/ComputerEngine.java", "axSandboxShouldHideFromCaller"),
        ("frameworks/base/services/core/java/com/android/server/wm/ActivityRecord.java", "checkUnlockApp"),
        ("frameworks/base/packages/SystemUI/src/com/axion/applocker/AxAppLockerHelper.kt", "class AxAppLockerHelper"),
        ("frameworks/base/packages/SystemUI/src/com/android/systemui/dagger/SystemUICoreStartableModule.kt", "bindAxAppLockerHelper"),
    ]
    missing = 0
    for rel, needle in checks:
        p = root / rel
        if not p.is_file():
            print(f"[MISSING] {rel}")
            missing += 1
        elif needle not in p.read_text(encoding="utf-8", errors="ignore"):
            print(f"[UNWIRED] {rel} (missing '{needle}')")
            missing += 1
        else:
            print(f"[OK] {rel}")
    if missing:
        print(f"[FAIL] {missing} check(s) failed.")
        return 1
    print(f"[VERIFY] All {len(checks)} AxSandbox checks passed!")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="NEXTAOSP AxSandbox wiring engine")
    parser.add_argument("--root", type=Path, required=True, help="NEXTAOSP (VoltageOS 17) root")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--dry-run", action="store_true", help="Check anchors without writing")
    mode.add_argument("--apply", action="store_true", help="Copy files & apply wiring")
    mode.add_argument("--verify", action="store_true", help="Verify wired tree")
    args = parser.parse_args()

    if args.verify:
        return verify_tree(args.root)

    repo_root = Path(__file__).resolve().parent.parent
    files_dir = repo_root / "patches/nextaosp/axsandbox/files"
    runner = PatchRunner(args.root, files_dir, apply=bool(args.apply))

    runner.log("MODE", "APPLY" if args.apply else "DRY-RUN")

    # 1. Copy standalone framework/SystemUI files
    for rel in STAGED_FILES:
        runner.copy_staged_file(rel)

    # 2. Manifest & Vendor
    runner.edit_file(".repo/manifests/snippets/voltage.xml", "vendor_axion_sandbox", wire_manifest, optional=True)
    runner.edit_file("vendor/voltage/config/packages.mk", "AxSandbox", wire_vendor_packages)

    # 3. Core Build & APIs
    runner.edit_file("frameworks/base/core/java/Android.bp", ":ax_sandbox_common_sources", wire_core_android_bp)
    runner.edit_file("frameworks/base/services/core/Android.bp", ":ax_sandbox_server_sources", wire_services_core_bp)
    runner.edit_file("frameworks/base/core/java/android/content/Context.java", "AX_SANDBOX_SERVICE", wire_context_java)
    runner.edit_file("frameworks/base/core/java/android/app/SystemServiceRegistry.java", "Context.AX_SANDBOX_SERVICE", wire_system_service_registry)
    runner.edit_file("frameworks/base/core/java/android/app/TaskInfo.java", "isTopAppLocked", wire_task_info)
    runner.edit_file("frameworks/base/core/java/android/app/IActivityManager.aidl", "isSandboxAppLocked", wire_iactivity_manager_aidl)

    # 4. SettingsProvider & Validators
    runner.edit_file("frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/SettingsProvider.java", "axSandboxGetSpoofedValue", wire_settings_provider)
    runner.edit_file("frameworks/base/packages/SettingsProvider/src/android/provider/settings/validators/SecureSettingsValidators.java", '"sandbox_config"', wire_secure_validators)

    # 5. SystemServer, AMS, ProcessList
    runner.edit_file("frameworks/base/services/java/com/android/server/SystemServer.java", "StartAxSandboxService", wire_system_server)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/am/ActivityManagerService.java", "isSandboxAppLocked", wire_ams)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/am/ProcessList.java", "getRestrictedGids", wire_process_list)

    # 6. NetworkPolicy Enforcement
    runner.edit_file("frameworks/base/services/core/java/com/android/server/net/NetworkPolicyManagerInternal.java", "setSandboxNetworkRestrictedPackages", wire_netpolicy_internal)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/net/NetworkPolicyManagerService.java", "setSandboxNetworkRestrictedPackagesInternal", wire_netpolicy_service)

    # 7. Accessibility, PlatformCompat, IME, Notifications, PM, UriGrants
    runner.edit_file("frameworks/base/services/accessibility/java/com/android/server/accessibility/AccessibilityManagerService.java", "AxSandboxService", wire_accessibility)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/compat/PlatformCompat.java", "AxSandboxService", wire_platform_compat)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/inputmethod/InputMethodManagerService.java", "AxSandboxService", wire_imms)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/notification/NotificationManagerService.java", "EXTRA_NOTIFICATION_APP_LOCKED", wire_nms)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/pm/ComputerEngine.java", "axSandboxShouldHideFromCaller", wire_computer_engine)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/pm/LauncherAppsService.java", "getHiddenFromLauncherPackages", wire_launcher_apps_service)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/uri/UriGrantsManagerService.java", "com.android.axion.sandbox.vault", wire_uri_grants)

    # 8. WindowManager App Lock Hooks
    runner.edit_file("frameworks/base/services/core/java/com/android/server/wm/ActivityRecord.java", "checkUnlockApp", wire_activity_record)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/wm/ActivityStarter.java", "isPackageHidden", wire_activity_starter)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/wm/ActivityTaskSupervisor.java", "startActivityFromRecents", wire_activity_task_supervisor)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/wm/DisplayContent.java", "onAppFocusChanged", wire_display_content)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/wm/KeyguardController.java", "setKeyguardDoneLocked", wire_keyguard_controller)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/wm/RecentTasks.java", "isTopAppLocked", wire_recent_tasks)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/wm/Task.java", "onWindowingModeChanged", wire_task)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/wm/TaskFragment.java", "checkLockApp", wire_task_fragment)
    runner.edit_file("frameworks/base/services/core/java/com/android/server/wm/Transition.java", "clearUnlockedApp", wire_transition)

    # 9. SystemUI AppLocker Integration
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/dagger/SystemUICoreStartableModule.kt", "bindAxAppLockerHelper", wire_sysui_startable_module)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/dagger/FrameworkServicesModule.java", "provideAxSandboxManager", wire_sysui_framework_services)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/qs/external/CustomTile.java", "mAxAppLockerHelper", wire_custom_tile)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/shade/QuickSettingsControllerImpl.java", "onAppLockerUpdated", wire_qs_controller_impl)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/NotificationLockscreenUserManager.java", "onAppLockRefresh", wire_notif_lockscreen_user_mgr)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/NotificationLockscreenUserManagerImpl.java", "mAxAppLockerHelper", wire_notif_lockscreen_user_mgr_impl)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/notification/collection/NotificationEntry.java", "if (getRow() != null)", wire_notif_entry)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/notification/collection/coordinator/SensitiveContentCoordinator.kt", "axAppLockerHelper", wire_sensitive_content_coordinator)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/notification/row/ExpandableNotificationRow.java", "mAxAppLockerHelper", wire_expandable_notif_row)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/notification/row/ExpandableNotificationRowController.java", "mAxAppLockerHelper", wire_expandable_notif_row_controller)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/notification/stack/NotificationStackScrollLayout.java", "onAppLockerUpdate", wire_nssl)
    runner.edit_file("frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/StatusBarNotificationActivityStarter.java", "mAxAppLockerHelper", wire_notif_activity_starter)

    runner.log(
        "SUMMARY",
        f"updated={runner.applied_count}, already_ok={runner.skipped_count}, warnings={len(runner.warnings)}",
    )
    if runner.warnings:
        print("\nWarnings encountered:")
        for w in runner.warnings:
            print(f"  - {w}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
