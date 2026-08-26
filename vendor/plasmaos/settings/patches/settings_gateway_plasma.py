#!/usr/bin/env python3
"""Register PlasmaOS Personalizations fragments in SettingsGateway."""
import sys
from pathlib import Path

IMPORTS = """import com.custom.settings.fragments.PlasmaOsFeaturesFragment;
import com.custom.settings.fragments.BootAnimationSettings;
import com.custom.settings.fragments.QuickSettings;
import com.custom.settings.fragments.Appearance;
import com.custom.settings.fragments.PlasmaOsPrivacyProtectionFragment;
import com.custom.settings.fragments.PlasmaOsPowerMenuSettingsFragment;
import com.custom.settings.fragments.RomHideExcludeSettings;
"""

FRAGMENTS = """            PlasmaOsFeaturesFragment.class.getName(),
            BootAnimationSettings.class.getName(),
            QuickSettings.class.getName(),
            Appearance.class.getName(),
            PlasmaOsPrivacyProtectionFragment.class.getName(),
            PlasmaOsPowerMenuSettingsFragment.class.getName(),
            RomHideExcludeSettings.class.getName(),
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
    "import com.custom.settings.fragments.PlasmaOsButtonsSettings;\n",
    "import com.custom.settings.fragments.IconifyCustomization;\n",
    "import com.custom.settings.fragments.SoundPreset;\n",
)
STALE_FRAGMENTS = (
    "            UdfpsCustomization.class.getName(),\n",
    "            UdfpsIconPicker.class.getName(),\n",
    "            PlasmaOsButtonsSettings.class.getName(),\n",
    "            IconifyCustomization.class.getName(),\n",
    "            SoundPreset.class.getName(),\n",
)


def patch_gateway(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    changed = False

    for stale in STALE_IMPORTS + STALE_FRAGMENTS:
        if stale in text:
            text = text.replace(stale, "")
            changed = True

    if "com.custom.settings.fragments.PlasmaOsFeaturesFragment" not in text:
        if IMPORT_ANCHOR_LUNARIS in text:
            text = text.replace(IMPORT_ANCHOR_LUNARIS, IMPORTS + IMPORT_ANCHOR_LUNARIS, 1)
        elif IMPORT_ANCHOR_VOLTAGE in text:
            text = text.replace(IMPORT_ANCHOR_VOLTAGE, IMPORTS + IMPORT_ANCHOR_VOLTAGE, 1)
        else:
            print(f"[plasma] 跳过: {path}: no import anchor for PlasmaOS fragments")
            return
        changed = True
    else:
        if "import com.custom.settings.fragments.Appearance;" not in text:
            text = text.replace(
                "import com.custom.settings.fragments.QuickSettings;",
                "import com.custom.settings.fragments.QuickSettings;\n"
                "import com.custom.settings.fragments.Appearance;",
                1,
            )
            changed = True
        if "import com.custom.settings.fragments.RomHideExcludeSettings;" not in text:
            text = text.replace(
                "import com.custom.settings.fragments.PlasmaOsPrivacyProtectionFragment;",
                "import com.custom.settings.fragments.PlasmaOsPrivacyProtectionFragment;\n"
                "import com.custom.settings.fragments.RomHideExcludeSettings;",
                1,
            )
            changed = True

    if "PlasmaOsFeaturesFragment.class.getName()" not in text:
        if FRAGMENT_ANCHOR_LUNARIS in text:
            text = text.replace(FRAGMENT_ANCHOR_LUNARIS, FRAGMENTS + FRAGMENT_ANCHOR_LUNARIS, 1)
        elif FRAGMENT_ANCHOR_VOLTAGE in text:
            text = text.replace(FRAGMENT_ANCHOR_VOLTAGE, FRAGMENTS + FRAGMENT_ANCHOR_VOLTAGE, 1)
        else:
            print(f"[plasma] 跳过: {path}: no ENTRY_FRAGMENTS anchor for PlasmaOS")
            return
        changed = True
    else:
        if "Appearance.class.getName()" not in text:
            text = text.replace(
                "            QuickSettings.class.getName(),",
                "            QuickSettings.class.getName(),\n"
                "            Appearance.class.getName(),",
                1,
            )
            changed = True
        if "RomHideExcludeSettings.class.getName()" not in text:
            text = text.replace(
                "            PlasmaOsPrivacyProtectionFragment.class.getName(),",
                "            PlasmaOsPrivacyProtectionFragment.class.getName(),\n"
                "            RomHideExcludeSettings.class.getName(),",
                1,
            )
            changed = True

    if changed:
        path.write_text(text, encoding="utf-8")
        print(f"[plasma] SettingsGateway: registered PlasmaOS fragments ({path})")
    else:
        print(f"[plasma] SettingsGateway already has PlasmaOS fragments ({path})")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SettingsGateway.java>")
    path = Path(sys.argv[1])
    if not path.is_file():
        raise SystemExit(f"missing {path}")
    patch_gateway(path)


if __name__ == "__main__":
    main()
