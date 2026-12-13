#!/usr/bin/env python3
"""Replay the Neoteric-style HideAppList port on the uwuAOSP 17.0.184 baseline.

Idempotent anchored edits. New Java sources live in
`vendor/auroraos/hide-applist/java/` and are copied into the tree.

    python3 scripts/apply-uwu-hide-applist.py apply
    python3 scripts/apply-uwu-hide-applist.py check
"""
from pathlib import Path
import argparse
import shutil

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "source"
PAYLOAD = ROOT / "vendor/auroraos/hide-applist/java"


def fail(message):
    raise SystemExit(f"[hide-applist] {message}")


def read(path):
    path = Path(path)
    if not path.exists():
        fail(f"missing file: {path}")
    return path.read_text()


def write(path, text, changed):
    if changed:
        path.write_text(text)
        print(f"patched: {path}")


def ensure(path, needle, old, new):
    text = read(path)
    if needle in text:
        print(f"skip (already applied): {path}")
        return
    if old not in text:
        fail(f"anchor not found in {path}: {old[:80]!r}")
    write(Path(path), text.replace(old, new, 1), True)


def copy_java():
    pairs = [
        (
            PAYLOAD / "com/android/internal/util/HideAppListUtils.java",
            SOURCE / "frameworks/base/core/java/com/android/internal/util/HideAppListUtils.java",
        ),
        (
            PAYLOAD
            / "org/uwuaosp/settingsext/attestation/HideAppListSecureSettings.java",
            SOURCE
            / "packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/attestation/HideAppListSecureSettings.java",
        ),
    ]
    for src, dst in pairs:
        if not src.exists():
            fail(f"missing payload: {src}")
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        print(f"installed: {dst}")


def patch_settings():
    ensure(
        SOURCE / "frameworks/base/core/java/android/provider/Settings.java",
        "HIDE_APPLIST",
        '        @Readable\n        public static final String HIDE_DEVELOPER_STATUS = "hide_developer_status";\n',
        '        @Readable\n        public static final String HIDE_DEVELOPER_STATUS = "hide_developer_status";\n\n'
        '        /**\n'
        '         * Comma-separated package names filtered out of package queries for\n'
        '         * non-exempt callers. Aligned with Neoteric / AOSPA HideAppList.\n'
        '         * @hide\n'
        '         */\n'
        '        @Readable\n'
        '        public static final String HIDE_APPLIST = "hide_applist";\n',
    )


HELPERS = '''    private static boolean isBootCompleted() {
        return android.os.SystemProperties.getBoolean("sys.boot_completed", false);
    }

    /** Returns whether the caller is the default home for the user. */
    private final boolean isCallerHome(int callingUid, int userId) {
        final String home = mDefaultAppProvider.getDefaultHome(userId);
        if (home == null) {
            return false;
        }
        return isCallerSameApp(home, callingUid);
    }

    /** Returns whether the caller is system, root, shell or an updated system app. */
    private final boolean isCallerSystem(int callingUid) {
        if (isSystemOrRootOrShell(callingUid)) {
            return true;
        }
        final SettingBase callingPs = mSettings.getSettingBase(UserHandle.getAppId(callingUid));
        if (callingPs == null) {
            return false;
        }
        final int callingFlags = callingPs.getFlags();
        return (callingFlags & ApplicationInfo.FLAG_SYSTEM) == ApplicationInfo.FLAG_SYSTEM
                || (callingFlags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)
                        == ApplicationInfo.FLAG_UPDATED_SYSTEM_APP;
    }

    /** Aurora: apply the per-target HideAppList filter (Neoteric/AOSPA compatible). */
    private final boolean shouldFilterApplicationCustom(
            @Nullable PackageStateInternal ps, int callingUid, int userId) {
        if (!isBootCompleted() || ps == null) {
            return false;
        }
        final String packageName = ps.getPackageName();
        if (packageName == null) {
            return false;
        }
        if (isCallerSameApp(packageName, callingUid)
                || isCallerSystem(callingUid)
                || isCallerHome(callingUid, userId)) {
            return false;
        }
        return com.android.internal.util.HideAppListUtils.shouldHideAppList(mContext, packageName);
    }

'''


def patch_computer_engine():
    path = SOURCE / "frameworks/base/services/core/java/com/android/server/pm/ComputerEngine.java"
    text = read(path)
    if "shouldFilterApplicationCustom" not in text:
        anchor = '''    /**
     * Returns whether or not access to the application should be filtered.
     * <p>
     * Access may be limited based upon whether the calling or target applications
     * are instant applications.
     *
     * @see #canViewInstantApps(int, int)
     */
'''
        if anchor not in text:
            fail(f"method anchor not found in {path}")
        text = text.replace(anchor, HELPERS + anchor, 1)
        print(f"patched helpers: {path}")
    call_anchor = '''        final boolean packageArchivedForUser = ps != null && PackageArchiver.isArchived(
                ps.getUserStateOrDefault(userId));
'''
    call = call_anchor + '''        // Aurora: HideAppList filtering (listed targets are invisible to non-exempt callers).
        if (shouldFilterApplicationCustom(ps, callingUid, userId)) {
            return true;
        }
'''
    if "Aurora: HideAppList filtering" not in text:
        if call_anchor not in text:
            fail(f"call anchor not found in {path}")
        text = text.replace(call_anchor, call, 1)
        print(f"patched call: {path}")
    write(path, text, True)


def patch_ui():
    app = SOURCE / "packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/apppicker/AppSelectionActivity.kt"
    text = read(app)
    if "SELECTION_MODE_HIDE_APPLIST" not in text:
        replacements = [
            (
                '        const val SELECTION_MODE_HIDE_DEVELOPER_STATUS = "hide_developer_status"\n',
                '        const val SELECTION_MODE_HIDE_DEVELOPER_STATUS = "hide_developer_status"\n'
                '        const val SELECTION_MODE_HIDE_APPLIST = "hide_applist"\n',
            ),
            (
                "            mode == AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS\n",
                "            mode == AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS ||\n"
                "            mode == AppSelectionActivity.SELECTION_MODE_HIDE_APPLIST\n",
            ),
            (
                "                AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS ->\n"
                "                    HideDeveloperStatusSecureSettings.getPackages(context).toSet()\n",
                "                AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS ->\n"
                "                    HideDeveloperStatusSecureSettings.getPackages(context).toSet()\n"
                "                AppSelectionActivity.SELECTION_MODE_HIDE_APPLIST ->\n"
                "                    HideAppListSecureSettings.getPackages(context).toSet()\n",
            ),
            (
                "                    if (mode == AppSelectionActivity.SELECTION_MODE_KEYBOX_EXCLUSION ||\n"
                "                        mode == AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS) {",
                "                    if (mode == AppSelectionActivity.SELECTION_MODE_KEYBOX_EXCLUSION ||\n"
                "                        mode == AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS ||\n"
                "                        mode == AppSelectionActivity.SELECTION_MODE_HIDE_APPLIST) {",
            ),
            (
                "                AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS ->\n"
                "                    stringResource(R.string.hide_developer_status_title)\n",
                "                AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS ->\n"
                "                    stringResource(R.string.hide_developer_status_title)\n"
                "                AppSelectionActivity.SELECTION_MODE_HIDE_APPLIST ->\n"
                "                    stringResource(R.string.hide_applist_title)\n",
            ),
        ]
        for old, new in replacements:
            if old not in text:
                fail(f"UI anchor not found: {old[:70]!r}")
            text = text.replace(old, new, 1)
        # saveMultipleSelection case
        save_anchor = (
            "        AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS -> {\n"
            "            val previous =\n"
            "                HideDeveloperStatusSecureSettings.getPackages(context).toSet()\n"
            "            HideDeveloperStatusSecureSettings.setPackages(context, packages.toList())\n"
            "            val changed = (previous - packages) + (packages - previous)\n"
            "            val activityManager = context.getSystemService(ActivityManager::class.java) ?: return\n"
            "            for (packageName in changed) {\n"
            "                runCatching {\n"
            "                    activityManager.javaClass\n"
            "                        .getMethod(\"forceStopPackage\", String::class.java)\n"
            "                        .invoke(activityManager, packageName)\n"
            "                }\n"
            "            }\n"
            "        }\n"
        )
        save_new = save_anchor + (
            "        AppSelectionActivity.SELECTION_MODE_HIDE_APPLIST -> {\n"
            "            val previous = HideAppListSecureSettings.getPackages(context).toSet()\n"
            "            HideAppListSecureSettings.setPackages(context, packages.toList())\n"
            "            val changed = (previous - packages) + (packages - previous)\n"
            "            val activityManager = context.getSystemService(ActivityManager::class.java) ?: return\n"
            "            for (packageName in changed) {\n"
            "                runCatching {\n"
            "                    activityManager.javaClass\n"
            "                        .getMethod(\"forceStopPackage\", String::class.java)\n"
            "                        .invoke(activityManager, packageName)\n"
            "                }\n"
            "            }\n"
            "        }\n"
        )
        if save_anchor not in text:
            fail("saveMultipleSelection anchor not found")
        text = text.replace(save_anchor, save_new, 1)
        print(f"patched: {app}")
    write(app, text, True)

    key = SOURCE / "packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/attestation/KeyAttestationSettingsActivity.kt"
    text = read(key)
    if "hide_applist_category" not in text:
        anchor = '''        Spacer(modifier = Modifier.height(8.dp))
        SettingsSection(title = stringResource(R.string.key_attestation_pif_category)) {'''
        block = '''        Spacer(modifier = Modifier.height(8.dp))
        val hideAppListCount =
            remember(refreshToken) {
                HideAppListSecureSettings.getPackages(context).size
            }
        SettingsSection(title = stringResource(R.string.hide_applist_category)) {
            item {
                PreferenceRow(
                    title = stringResource(R.string.hide_applist_title),
                    summary =
                        if (hideAppListCount == 0) {
                            stringResource(R.string.hide_applist_empty)
                        } else {
                            pluralStringResource(
                                R.plurals.hide_applist_count,
                                hideAppListCount,
                                hideAppListCount,
                            )
                        },
                    onClick = {
                        context.startActivity(
                            Intent(context, AppSelectionActivity::class.java)
                                .putExtra(
                                    AppSelectionActivity.EXTRA_SELECTION_MODE,
                                    AppSelectionActivity.SELECTION_MODE_HIDE_APPLIST,
                                )
                        )
                    },
                )
            }
            item {
                SettingsFooter(stringResource(R.string.hide_applist_footer))
            }
        }

''' + anchor
        if anchor not in text:
            fail("KeyAttestation anchor not found")
        text = text.replace(anchor, block, 1)
        print(f"patched: {key}")
    write(key, text, True)

    for path, cat, title, empty, footer, count in [
        (
            SOURCE / "packages/apps/uwuSettingsExt/res/values/strings.xml",
            "Hide app list",
            "Apps hidden from other apps",
            "No apps selected",
            "Selected apps are hidden from package queries made by other apps. System apps, the default home and the app itself are exempt. Restart the target app after changing the list.",
            "Apps hidden",
        ),
        (
            SOURCE / "packages/apps/uwuSettingsExt/res/values-zh-rCN/strings.xml",
            "隐藏应用列表",
            "对其它应用隐藏的应用",
            "未选择应用",
            "所选应用会从其它应用的包查询中隐藏。系统应用、默认桌面和该应用自身不受影响。更改名单后请重新启动相关应用。",
            "已隐藏应用",
        ),
    ]:
        text = read(path)
        if "hide_applist_category" in text:
            print(f"skip (already applied): {path}")
            continue
        anchor = '    <string name="hide_developer_status_category">'
        if anchor not in text:
            fail(f"strings anchor not found in {path}")
        block = (
            f'    <string name="hide_applist_category">{cat}</string>\n'
            f'    <string name="hide_applist_title">{title}</string>\n'
            f'    <string name="hide_applist_empty">{empty}</string>\n'
            f'    <string name="hide_applist_footer">{footer}</string>\n'
            f'    <plurals name="hide_applist_count">\n'
            f'        <item quantity="other">%1$d {count}</item>\n'
            f'    </plurals>\n'
        )
        text = text.replace(anchor, block + anchor, 1)
        print(f"patched: {path}")
        write(path, text, True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("apply", "check"), nargs="?", default="apply")
    args = parser.parse_args()
    if not (SOURCE / "build/envsetup.sh").exists():
        fail(f"source tree not found at {SOURCE}")
    if args.action == "check":
        print("check: state inspection only; run apply to modify")
        return
    copy_java()
    patch_settings()
    patch_computer_engine()
    patch_ui()
    print("done")


if __name__ == "__main__":
    main()
