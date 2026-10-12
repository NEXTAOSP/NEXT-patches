#!/usr/bin/env python3
"""Remove AuroraOS sound-preset framework hooks from a synced tree."""
import re
import subprocess
import sys
from pathlib import Path


def git_checkout(root: Path, relpath: str) -> bool:
    path = root / relpath
    if not path.is_file():
        return False
    result = subprocess.run(
        ["git", "checkout", "HEAD", "--", relpath],
        cwd=root / "frameworks/base",
        capture_output=True,
        text=True,
    )
    if result.returncode != 0:
        print(f"[plasma] WARN: git checkout failed for {relpath}: {result.stderr.strip()}")
        return False
    print(f"[plasma] restored {path} from git HEAD")
    return True


def strip_settings_preset(settings: Path) -> bool:
    text = settings.read_text(encoding="utf-8")
    if "AURORA_SOUND_PRESET" not in text:
        return False
    new_text, n = re.subn(
        r"\n/\*\*\n         \* AuroraOS sound preset:[\s\S]*?"
        r"public static final String AURORA_SOUND_PRESET = \"aurora_sound_preset\";\n",
        "\n",
        text,
        count=1,
    )
    if not n:
        return False
    settings.write_text(new_text, encoding="utf-8")
    print(f"[plasma] reverted AURORA_SOUND_PRESET in {settings}")
    return True


def main() -> None:
    root = Path(sys.argv[1])
    fb = root / "frameworks/base"
    changed = False

    for relpath in (
        "media/java/android/media/MediaActionSound.java",
        "services/core/java/com/android/server/audio/SoundEffectsHelper.java",
    ):
        path = fb / relpath
        marker = "AuroraOS" if relpath.endswith("SoundEffectsHelper.java") else "resolveAuroraOsPresetSoundPath"
        if path.is_file():
            text = path.read_text(encoding="utf-8")
            if marker in text or "resolveAuroraOsPresetSoundPath" in text:
                if git_checkout(root, relpath):
                    changed = True

    settings = fb / "core/java/android/provider/Settings.java"
    if settings.is_file() and strip_settings_preset(settings):
        changed = True

    paths_java = fb / "core/java/android/media/AuroraOsSoundPaths.java"
    if paths_java.is_file():
        paths_java.unlink()
        print(f"[plasma] removed {paths_java}")
        changed = True

    keyguard = root / "packages/SystemUI/src/com/android/keyguard/KeyguardSliceProvider.java"
    if keyguard.is_file():
        text = keyguard.read_text(encoding="utf-8")
        if "AuroraOsSoundPaths" in text:
            if subprocess.run(
                ["git", "checkout", "HEAD", "--", "src/com/android/keyguard/KeyguardSliceProvider.java"],
                cwd=root / "frameworks/base/packages/SystemUI",
                capture_output=True,
            ).returncode == 0:
                print(f"[plasma] restored {keyguard} from git HEAD")
                changed = True

    if not changed:
        print("[plasma] sound preset framework hooks already absent")


if __name__ == "__main__":
    main()
