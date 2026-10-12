#!/usr/bin/env python3
"""Patch MediaActionSound to honor AuroraOS UI sound presets."""
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")

marker = "// AuroraOS: preset-aware media action sounds"
if marker in text:
    print(f"[plasma] {path.name}: media action sound patch already applied")
    sys.exit(0)

old = """    private static final String[] SOUND_DIRS = {
        "/product/media/audio/ui/",
        "/system/media/audio/ui/",
    };"""

new = """    private static final String[] SOUND_DIRS = {
        "/product/media/audio/ui/",
        "/system/media/audio/ui/",
    };

    // AuroraOS: preset-aware media action sounds
    private static String resolveAuroraOsPresetSoundPath(String fileName) {
        Context context = android.app.ActivityThread.currentApplication();
        if (context == null) {
            return null;
        }
        String preset = android.provider.Settings.System.getStringForUser(
                context.getContentResolver(),
                android.provider.Settings.System.AURORA_SOUND_PRESET,
                android.os.UserHandle.USER_CURRENT);
        if (preset == null || preset.isEmpty()) {
            preset = "axion";
        }
        String[] presets = "axion".equals(preset)
                ? new String[] { preset }
                : new String[] { preset, "axion" };
        for (String candidate : presets) {
            String path = "/product/media/audio/ui_presets/" + candidate + "/" + fileName;
            if (new java.io.File(path).isFile()) {
                return path;
            }
        }
        return null;
    }"""

load_old = """    private int loadSound(SoundState sound) {
        final String soundFileName = SOUND_FILES[sound.name];
        for (String soundDir : SOUND_DIRS) {
            int id = mSoundPool.load(soundDir + soundFileName, 1);
            if (id > 0) {
                sound.state = STATE_LOADING;
                sound.id = id;
                return id;
            }
        }
        return 0;
    }"""

load_new = """    private int loadSound(SoundState sound) {
        final String soundFileName = SOUND_FILES[sound.name];
        String presetPath = resolveAuroraOsPresetSoundPath(soundFileName);
        if (presetPath != null) {
            int id = mSoundPool.load(presetPath, 1);
            if (id > 0) {
                sound.state = STATE_LOADING;
                sound.id = id;
                return id;
            }
        }
        for (String soundDir : SOUND_DIRS) {
            int id = mSoundPool.load(soundDir + soundFileName, 1);
            if (id > 0) {
                sound.state = STATE_LOADING;
                sound.id = id;
                return id;
            }
        }
        return 0;
    }"""

if old not in text or load_old not in text:
    sys.exit(f"{path.name}: anchor not found")

text = text.replace(old, new, 1)
text = text.replace(load_old, load_new, 1)
path.write_text(text, encoding="utf-8")
print(f"[plasma] patched {path.name} (preset-aware camera/media UI sounds)")
