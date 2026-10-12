#!/usr/bin/env python3
"""Register AuroraOS Personalizations fragments in SettingsGateway."""
import sys
from pathlib import Path

IMPORTS = """import com.custom.settings.fragments.AuroraOsFeaturesFragment;
import com.custom.settings.fragments.BootAnimationSettings;
import com.custom.settings.fragments.QuickSettings;
import com.custom.settings.fragments.LayoutSettings;
import com.custom.settings.fragments.Appearance;
import com.custom.settings.fragments.AuroraOsPrivacyProtectionFragment;
import com.custom.settings.fragments.AuroraOsPowerMenuSettingsFragment;
import com.custom.settings.fragments.HideDeveloperStatusSettings;
import com.custom.settings.fragments.HideAppListSettings;
import com.custom.settings.fragments.GradientSettings;
import com.alpha.settings.fragments.quicksettings.QsHeaderImageSettings;
"""

FRAGMENTS = """            AuroraOsFeaturesFragment.class.getName(),
            BootAnimationSettings.class.getName(),
            QuickSettings.class.getName(),
            LayoutSettings.class.getName(),
            Appearance.class.getName(),
            AuroraOsPrivacyProtectionFragment.class.getName(),
            AuroraOsPowerMenuSettingsFragment.class.getName(),
            HideDeveloperStatusSettings.class.getName(),
            HideAppListSettings.class.getName(),
            GradientSettings.class.getName(),
            QsHeaderImageSettings.class.getName(),
"""

IMPORT_ANCHOR_LUNARIS = "import org.lunaris.settings.LunarisSettings;"
IMPORT_ANCHOR_VOLTAGE = "import com.android.settings.DisplaySettings;"
FRAGMENT_ANCHOR_LUNARIS = "            LunarisSettings.class.getName(),"
FRAGMENT_ANCHOR_VOLTAGE = (
    "            com.android.settings.applications.AppManagePlayIntegrityApiFragment.class.getName(),"
)

STALE_IMPORTS = (
    "import com.custom.settings.fragments.UdfpsCustomization;\n",
    "import com.custom.settings.fragments.UdfpsIconPicker;\n",
    "import com.custom.settings.fragments.AuroraOsButtonsSettings;\n",
    "import com.custom.settings.fragments.IconifyCustomization;\n",
    "import com.custom.settings.fragments.SoundPreset;\n",
    "import com.custom.settings.fragments.RomHideExcludeSettings;\n",
    "import com.custom.settings.fragments.PlasmaOsFeaturesFragment;\n",
    "import com.custom.settings.fragments.PlasmaOsPrivacyProtectionFragment;\n",
    "import com.custom.settings.fragments.PlasmaOsPowerMenuSettingsFragment;\n",
)
STALE_FRAGMENTS = (
    "            UdfpsCustomization.class.getName(),\n",
    "            UdfpsIconPicker.class.getName(),\n",
    "            AuroraOsButtonsSettings.class.getName(),\n",
    "            IconifyCustomization.class.getName(),\n",
    "            SoundPreset.class.getName(),\n",
    "            RomHideExcludeSettings.class.getName(),\n",
    "            PlasmaOsFeaturesFragment.class.getName(),\n",
    "            PlasmaOsPrivacyProtectionFragment.class.getName(),\n",
    "            PlasmaOsPowerMenuSettingsFragment.class.getName(),\n",
)


def patch_gateway(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    changed = False

    for stale in STALE_IMPORTS + STALE_FRAGMENTS:
        if stale in text:
            text = text.replace(stale, "")
            changed = True

    if "com.custom.settings.fragments.AuroraOsFeaturesFragment" not in text:
        if IMPORT_ANCHOR_LUNARIS in text:
            text = text.replace(IMPORT_ANCHOR_LUNARIS, IMPORTS + IMPORT_ANCHOR_LUNARIS, 1)
        elif IMPORT_ANCHOR_VOLTAGE in text:
            text = text.replace(IMPORT_ANCHOR_VOLTAGE, IMPORTS + IMPORT_ANCHOR_VOLTAGE, 1)
        else:
            print(f"[plasma] 跳过: {path}: no import anchor for AuroraOS fragments")
            return
        changed = True
    else:
        for imp in (
            "import com.custom.settings.fragments.HideDeveloperStatusSettings;",
            "import com.custom.settings.fragments.HideAppListSettings;",
            "import com.custom.settings.fragments.GradientSettings;",
        ):
            if imp not in text:
                text = text.replace(
                    "import com.custom.settings.fragments.AuroraOsPrivacyProtectionFragment;",
                    "import com.custom.settings.fragments.AuroraOsPrivacyProtectionFragment;\n" + imp,
                    1,
                )
                changed = True

    if "AuroraOsFeaturesFragment.class.getName()" not in text:
        if FRAGMENT_ANCHOR_LUNARIS in text:
            text = text.replace(FRAGMENT_ANCHOR_LUNARIS, FRAGMENTS + FRAGMENT_ANCHOR_LUNARIS, 1)
        elif FRAGMENT_ANCHOR_VOLTAGE in text:
            text = text.replace(FRAGMENT_ANCHOR_VOLTAGE, FRAGMENTS + FRAGMENT_ANCHOR_VOLTAGE, 1)
        else:
            print(f"[plasma] 跳过: {path}: no ENTRY_FRAGMENTS anchor for AuroraOS")
            return
        changed = True
    else:
        for frag in (
            "            HideDeveloperStatusSettings.class.getName(),",
            "            HideAppListSettings.class.getName(),",
            "            GradientSettings.class.getName(),",
        ):
            if frag not in text:
                text = text.replace(
                    "            AuroraOsPrivacyProtectionFragment.class.getName(),",
                    "            AuroraOsPrivacyProtectionFragment.class.getName(),\n" + frag,
                    1,
                )
                changed = True

    if changed:
        path.write_text(text, encoding="utf-8")
        print(f"[plasma] SettingsGateway: registered AuroraOS fragments ({path})")
    else:
        print(f"[plasma] SettingsGateway already has AuroraOS fragments ({path})")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SettingsGateway.java>")
    path = Path(sys.argv[1])
    if not path.is_file():
        raise SystemExit(f"missing {path}")
    patch_gateway(path)


if __name__ == "__main__":
    main()
