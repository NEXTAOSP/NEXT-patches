#!/usr/bin/env python3
"""Install the adapted AxionOS lock-screen widget host into SystemUI.

The source is kept under vendor/auroraos/axion-lockscreen. The upstream Axion tree is
Android 16; this script applies the A17 adaptations (KeyguardStateController instead of
ScrimUtils, standard ComposeView instead of AxComposeView) and only adds a widget section
to the existing keyguard blueprint, preserving AOSP Smartspace/Slice sections.
"""
from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "source"
SYSTEMUI = SOURCE / "frameworks/base/packages/SystemUI"
TRUTH = ROOT / "vendor/auroraos/axion-lockscreen"


def copy_tree():
    (SYSTEMUI / "src/com/android/systemui/lockscreen").mkdir(parents=True, exist_ok=True)
    for file in (TRUTH / "src/com/android/systemui/lockscreen").glob("*.kt"):
        shutil.copy2(file, SYSTEMUI / "src/com/android/systemui/lockscreen" / file.name)
    section = TRUTH / "src/com/android/systemui/keyguard/ui/view/layout/sections/KeyguardWidgetViewSection.kt"
    shutil.copy2(section, SYSTEMUI / "src/com/android/systemui/keyguard/ui/view/layout/sections/KeyguardWidgetViewSection.kt")
    (SYSTEMUI / "res/layout").mkdir(parents=True, exist_ok=True)
    shutil.copy2(TRUTH / "res/layout/keyguard_widgets_area.xml", SYSTEMUI / "res/layout/keyguard_widgets_area.xml")
    (SYSTEMUI / "res/values").mkdir(parents=True, exist_ok=True)
    shutil.copy2(TRUTH / "res/values/axion_lockscreen.xml", SYSTEMUI / "res/values/axion_lockscreen.xml")
    flags = SYSTEMUI / "proguard.flags"
    text = flags.read_text()
    if "com.android.systemui.lockscreen.**" not in text:
        flags.write_text(text + "\n# Axion lock-screen widgets\n-keep class com.android.systemui.lockscreen.** { *; }\n-keep class com.android.systemui.keyguard.ui.view.layout.sections.KeyguardWidgetViewSection { *; }\n")


def patch_manifest():
    path = SYSTEMUI / "AndroidManifest.xml"
    text = path.read_text()
    if "KeyguardWidgetConfigActivity" in text:
        return
    text = text.replace(
        "    <permission android:name=\"com.android.systemui.permission.SEND_ALERT_BROADCASTS\" android:protectionLevel=\"preinstalled|signature\"/>\n",
        "    <permission android:name=\"com.android.systemui.permission.SEND_ALERT_BROADCASTS\" android:protectionLevel=\"preinstalled|signature\"/>\n"
        "    <permission android:name=\"com.android.systemui.permission.CONFIGURE_KEYGUARD_WIDGETS\" android:protectionLevel=\"signature\"/>\n",
    )
    text = text.replace(
        "    </application>\n</manifest>",
        "        <activity\n"
        "            android:name=\".lockscreen.KeyguardWidgetConfigActivity\"\n"
        "            android:exported=\"true\"\n"
        "            android:permission=\"com.android.systemui.permission.CONFIGURE_KEYGUARD_WIDGETS\"\n"
        "            android:theme=\"@android:style/Theme.DeviceDefault.Dialog\" />\n"
        "    </application>\n</manifest>",
    )
    path.write_text(text)


def patch_startables():
    path = SYSTEMUI / "src/com/android/systemui/dagger/SystemUICoreStartableModule.kt"
    text = path.read_text()
    if "PrismClockThemeStartable" in text:
        return
    text = text.replace(
        "import com.android.systemui.keyguard.ui.binder.KeyguardDismissBinder\n",
        "import com.android.systemui.keyguard.ui.binder.KeyguardDismissBinder\n"
        "import com.android.systemui.lockscreen.PrismClockThemeStartable\n",
    )
    text = text.replace(
        "    /** Inject into OledBurnInCareCoreStartable. */",
        "    /** Inject into PrismClockThemeStartable. */\n"
        "    @Binds\n"
        "    @IntoMap\n"
        "    @ClassKey(PrismClockThemeStartable::class)\n"
        "    abstract fun bindPrismClockThemeStartable(impl: PrismClockThemeStartable): CoreStartable\n\n"
        "    /** Inject into OledBurnInCareCoreStartable. */",
    )
    path.write_text(text)


def patch_settings_ext():
    settings_ext = SOURCE / "packages/apps/uwuSettingsExt"
    for rel in ("res/values", "res/values-zh-rCN"):
        (settings_ext / rel).mkdir(parents=True, exist_ok=True)
        shutil.copy2(
            TRUTH / "settings-ext" / rel / "aurora_lockscreen.xml",
            settings_ext / rel / "aurora_lockscreen.xml",
        )

    manifest = settings_ext / "AndroidManifest.xml"
    manifest_text = manifest.read_text()
    if "CONFIGURE_KEYGUARD_WIDGETS" not in manifest_text:
        manifest.write_text(
            manifest_text.replace(
                '    <uses-permission android:name="android.permission.WRITE_SECURE_SETTINGS" />\n',
                '    <uses-permission android:name="android.permission.WRITE_SECURE_SETTINGS" />\n'
                '    <uses-permission android:name="com.android.systemui.permission.CONFIGURE_KEYGUARD_WIDGETS" />\n',
            )
        )

    path = settings_ext / "src/org/uwuaosp/settingsext/SettingsExtActivity.kt"
    text = path.read_text()
    if "settings_ext_keyguard_widgets_title" in text:
        return
    text = text.replace(
        "import android.content.ComponentName\n",
        "import android.app.Activity\n"
        "import android.content.ComponentName\n",
    )
    text = text.replace(
        "import android.os.Bundle\n",
        "import android.os.Bundle\nimport android.os.UserHandle\n",
    )
    text = text.replace(
        "import android.content.SharedPreferences\n",
        "import android.content.SharedPreferences\nimport android.provider.Settings\n",
    )
    text = text.replace(
        "import org.uwuaosp.settingsext.util.FeatureUtils\n",
        "import org.uwuaosp.settingsext.util.FeatureUtils\nimport org.json.JSONArray\n",
    )
    text = text.replace(
        'private const val PRISM_STUDIO_ACTIVITY = "org.prismengine.studio.StudioActivity"\n',
        'private const val PRISM_STUDIO_ACTIVITY = "org.prismengine.studio.StudioActivity"\n'
        'private const val KEYGUARD_WIDGETS_CONFIG = "lockscreen_widgets_config"\n'
        'private const val KEYGUARD_WIDGETS_ENABLED = "lockscreen_widgets_enabled"\n'
        'private const val SYSTEMUI_PACKAGE = "com.android.systemui"\n'
        'private const val KEYGUARD_WIDGET_CONFIG_ACTIVITY = '
        '"com.android.systemui.lockscreen.KeyguardWidgetConfigActivity"\n',
    )
    anchor = (
        "    val externalDesktopSettingsLauncher = rememberLauncherForActivityResult(\n"
        "        ActivityResultContracts.StartActivityForResult(),\n"
        "    ) {\n"
        "        externalDesktopEnabled = ExternalDesktopSecureSettings.isEnabled(context)\n"
        "    }\n"
    )
    block = (
        "\n    var keyguardWidgetCount by remember { mutableStateOf(keyguardWidgetCount(context)) }\n"
        "    val keyguardWidgetConfig = rememberLauncherForActivityResult(\n"
        "        ActivityResultContracts.StartActivityForResult(),\n"
        "    ) { result ->\n"
        "        if (result.resultCode == Activity.RESULT_OK) {\n"
        "            keyguardWidgetCount = keyguardWidgetCount(context)\n"
        "        }\n"
        "    }\n"
    )
    if anchor not in text:
        raise RuntimeError("SettingsExt launcher anchor missing")
    text = text.replace(anchor, anchor + block, 1)
    row_anchor = (
        "            onClick = {\n"
        "                context.startActivity(Intent(context, InterfaceSettingsActivity::class.java))\n"
        "            },\n"
        "                )\n"
        "            }\n"
    )
    row = (
        "            item {\n"
        "                PreferenceRow(\n"
        "            title = stringResource(R.string.settings_ext_keyguard_widgets_title),\n"
        "            summary = if (keyguardWidgetCount == 0) {\n"
        "                stringResource(R.string.settings_ext_keyguard_widgets_summary)\n"
        "            } else {\n"
        "                stringResource(R.string.settings_ext_keyguard_widgets_count, keyguardWidgetCount)\n"
        "            },\n"
        "            iconContent = {\n"
        "                SettingsHomepageIcon(iconRes = R.drawable.ic_interface_settings)\n"
        "            },\n"
        "            onClick = {\n"
        "                keyguardWidgetConfig.launch(\n"
        "                    Intent().setComponent(\n"
        "                        ComponentName(SYSTEMUI_PACKAGE, KEYGUARD_WIDGET_CONFIG_ACTIVITY),\n"
        "                    ),\n"
        "                )\n"
        "            },\n"
        "                )\n"
        "            }\n"
    )
    if row_anchor not in text:
        raise RuntimeError("SettingsExt interface row anchor missing")
    text = text.replace(row_anchor, row_anchor + row, 1)
    helper = (
        "\nprivate fun keyguardWidgetCount(context: android.content.Context): Int {\n"
        "    val raw = Settings.System.getStringForUser(\n"
        "        context.contentResolver,\n"
        "        KEYGUARD_WIDGETS_CONFIG,\n"
        "        UserHandle.USER_CURRENT,\n"
        "    ).orEmpty()\n"
        "    return runCatching { JSONArray(raw.ifBlank { \"[]\" }).length() }.getOrDefault(0)\n"
        "}\n\n"
    )
    text = text.replace(
        "private fun SharedPreferences.isAiEntryUnlocked(): Boolean {",
        helper + "private fun SharedPreferences.isAiEntryUnlocked(): Boolean {",
    )
    path.write_text(text)


def patch_blueprint():
    path = SYSTEMUI / "src/com/android/systemui/keyguard/ui/view/layout/blueprints/DefaultKeyguardBlueprint.kt"
    text = path.read_text()
    if "KeyguardWidgetViewSection" in text:
        return
    text = text.replace(
        "import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardSliceViewSection\n",
        "import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardSliceViewSection\n"
        "import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardWidgetViewSection\n",
    )
    text = text.replace(
        "    keyguardSliceViewSection: KeyguardSliceViewSection,\n",
        "    keyguardSliceViewSection: KeyguardSliceViewSection,\n"
        "    keyguardWidgetViewSection: KeyguardWidgetViewSection,\n",
    )
    text = text.replace(
        "            clockSection,\n            keyguardSliceViewSection,\n",
        "            clockSection,\n            keyguardWidgetViewSection,\n            keyguardSliceViewSection,\n",
    )
    path.write_text(text)


copy_tree()
patch_manifest()
patch_blueprint()
patch_startables()
patch_settings_ext()
print("Axion lock-screen widget host installed")
