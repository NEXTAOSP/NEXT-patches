#!/usr/bin/env python3
"""Apply Aurora ZeroTier and identity overlays onto a NectarLink checkout."""
from pathlib import Path
import shutil
import sys

ROOT = Path(__file__).resolve().parent
OVERLAY = ROOT / "overlay"


def replace_once(path: Path, old: str, new: str):
    text = path.read_text()
    if old not in text:
        raise SystemExit(f"Expected overlay marker missing in {path}")
    if text.count(old) != 1:
        raise SystemExit(f"Overlay marker is not unique in {path}")
    path.write_text(text.replace(old, new, 1))


def copy_overlay(dest: Path):
    for src in OVERLAY.rglob("*"):
        if src.is_dir():
            continue
        target = dest / src.relative_to(OVERLAY)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, target)


def main():
    if len(sys.argv) != 2:
        raise SystemExit("Usage: apply.py NECTARLINK_CHECKOUT")
    dest = Path(sys.argv[1]).resolve()
    if not (dest / "android/app/build.gradle.kts").is_file():
        raise SystemExit(f"Not a NectarLink checkout: {dest}")
    copy_overlay(dest)
    gradle = dest / "android/app/build.gradle.kts"
    replace_once(
        dest / "android/app/src/main/res/values/strings.xml",
        '    <string name="app_name">NectarLink</string>\n',
        '    <string name="app_name">Aurora Interconnect</string>\n',
    )
    zh = dest / "android/app/src/main/res/values-zh-rCN/strings.xml"
    if zh.is_file() and '    <string name="app_name">NectarLink</string>\n' in zh.read_text():
        replace_once(
            zh,
            '    <string name="app_name">NectarLink</string>\n',
            '    <string name="app_name">Aurora 互联</string>\n',
        )
    for locale, name in (("values-de", "Aurora Interconnect"), ("values-tr", "Aurora Interconnect")):
        strings = dest / "android/app/src/main/res" / locale / "strings.xml"
        if strings.is_file() and '    <string name="app_name">NectarLink</string>\n' in strings.read_text():
            replace_once(
                strings,
                '    <string name="app_name">NectarLink</string>\n',
                f'    <string name="app_name">{name}</string>\n',
            )
    replace_once(
        dest / "android/app/src/main/AndroidManifest.xml",
        '        android:allowBackup="true"\n',
        '        android:allowBackup="false"\n',
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/update/AppUpdater.kt",
        "    val enabled: Boolean get() = !BuildConfig.DEBUG\n",
        "    val enabled: Boolean get() = false\n",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/ui/pairing/QrScanner.kt",
        "@Composable\n"
        "fun QrScanner(onLink: (String) -> Unit, modifier: Modifier = Modifier) {\n",
        "@Composable\n"
        "fun QrScanner(\n"
        "    onLink: (String) -> Unit,\n"
        "    modifier: Modifier = Modifier,\n"
        "    prefix: String = LINK_PREFIX,\n"
        ") {\n",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/ui/pairing/QrScanner.kt",
        "        CameraPreview(onLink, modifier)\n",
        "        CameraPreview(onLink, modifier, prefix)\n",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/ui/pairing/QrScanner.kt",
        "private fun CameraPreview(onLink: (String) -> Unit, modifier: Modifier) {\n",
        "private fun CameraPreview(onLink: (String) -> Unit, modifier: Modifier, prefix: String) {\n",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/ui/pairing/QrScanner.kt",
        "                    if (text != null && text.startsWith(LINK_PREFIX) && found.compareAndSet(false, true)) {\n",
        "                    if (text != null && text.startsWith(prefix) && found.compareAndSet(false, true)) {\n",
    )
    replace_once(gradle, '    applicationId = "app.nectarlink"\n',
                 '    applicationId = "org.auroraaosp.interconnect"\n')
    replace_once(
        gradle,
        "    buildFeatures {\n        compose = true\n        buildConfig = true\n    }\n",
        "    buildFeatures {\n        compose = true\n        buildConfig = true\n"
        "        aidl = true\n    }\n",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/core/Core.kt",
        "                val job = currentRunScope.launch(Dispatchers.IO) {\n"
        "            initLogging(if (BuildConfig.DEBUG)",
        "                val job = currentRunScope.launch(Dispatchers.IO) {\n"
        "            app.nectarlink.android.aurora.ZeroTierSession.start(context)\n"
        "            val ztPrefs = context.getSharedPreferences(\"network\", android.content.Context.MODE_PRIVATE)\n"
        "            if (ztPrefs.getBoolean(\"auto_connect\", false)) {\n"
        "                app.nectarlink.android.aurora.ZeroTierSession.waitForTap()\n"
        "            }\n"
        "            initLogging(if (BuildConfig.DEBUG)",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/NectarlinkApplication.kt",
        "            .registerOnSharedPreferenceChangeListener(prefListener)\n\n"
        "        if (Preferences.isBackgroundServiceEnabled(this)) {\n"
        "            android.view.Choreographer.getInstance().postFrameCallback {\n",
        "            .registerOnSharedPreferenceChangeListener(prefListener)\n\n"
        "        app.nectarlink.android.aurora.ZeroTierSession.start(this)\n"
        "        if (Preferences.isBackgroundServiceEnabled(this)) {\n"
        "            android.view.Choreographer.getInstance().postFrameCallback {\n",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/service/StartupReceiver.kt",
        "import app.nectarlink.android.NectarlinkApplication\n",
        "import app.nectarlink.android.NectarlinkApplication\n"
        "import app.nectarlink.android.aurora.ZeroTierSession\n",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/service/StartupReceiver.kt",
        "                app.core.start()\n",
        "                ZeroTierSession.start(app)\n"
        "                app.core.start()\n",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/ui/settings/SettingsScreen.kt",
        "        if (showAppearance) {\n",
        "        item(key = \"aurora_zerotier\", contentType = \"section\") {\n"
        "            app.nectarlink.android.aurora.ZeroTierSettingsCard()\n"
        "        }\n"
        "        if (showAppearance) {\n",
    )
    replace_once(
        dest / "android/app/src/main/kotlin/app/nectarlink/android/core/Core.kt",
        "                return@launch\n"
        "            }\n"
        "            if (!currentRun.isActive || startGuard.isCancelled(token)) {\n"
        "                shutdownAndCloseNode(started)\n",
        "                return@launch\n"
        "            }\n"
        "            app.nectarlink.android.aurora.DeviceIdentityArchive.applyPendingPeers(context)\n"
        "            if (!currentRun.isActive || startGuard.isCancelled(token)) {\n"
        "                shutdownAndCloseNode(started)\n",
    )
    print(f"Applied Aurora NectarLink overlay at {dest}")


if __name__ == "__main__":
    main()
