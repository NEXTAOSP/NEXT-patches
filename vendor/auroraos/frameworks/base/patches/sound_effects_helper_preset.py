#!/usr/bin/env python3
"""Patch SoundEffectsHelper for AuroraOS UI sound presets."""
import re
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")

GET_RESOURCE_OLD = """    private String getResourceFilePath(Resource res) {
        String filePath = Environment.getProductDirectory() + SOUND_EFFECTS_PATH + res.mFileName;
        if (!new File(filePath).isFile()) {
            filePath = Environment.getRootDirectory() + SOUND_EFFECTS_PATH + res.mFileName;
        }
        return filePath;
    }"""

GET_RESOURCE_NEW = """    private String resolveAuroraOsPresetSoundPath(String fileName) {
        String preset = android.provider.Settings.System.getStringForUser(
                mContext.getContentResolver(),
                android.provider.Settings.System.AURORA_SOUND_PRESET,
                android.os.UserHandle.USER_CURRENT);
        if (preset == null || preset.isEmpty()) {
            preset = "axion";
        }
        String[] presets = "axion".equals(preset)
                ? new String[] { preset }
                : new String[] { preset, "axion" };
        for (String candidate : presets) {
            String presetPath = Environment.getProductDirectory()
                    + "/media/audio/ui_presets/" + candidate + "/" + fileName;
            if (new File(presetPath).isFile()) {
                return presetPath;
            }
        }
        return null;
    }

    private String getResourceFilePath(Resource res) {
        // AuroraOS: sound preset pack path
        String presetPath = resolveAuroraOsPresetSoundPath(res.mFileName);
        if (presetPath != null) {
            return presetPath;
        }
        String filePath = Environment.getProductDirectory() + SOUND_EFFECTS_PATH + res.mFileName;
        if (!new File(filePath).isFile()) {
            filePath = Environment.getRootDirectory() + SOUND_EFFECTS_PATH + res.mFileName;
        }
        return filePath;
    }"""

OBSERVER_MARKER = "// AuroraOS: reload sound effects when preset changes"
CONSTRUCTOR_OLD = """    SoundEffectsHelper(Context context, Consumer<PlayerBase> playerAvailableCb) {
        mContext = context;
        mSfxAttenuationDb = mContext.getResources().getInteger(
                com.android.internal.R.integer.config_soundEffectVolumeDb);
        mPlayerAvailableCb = playerAvailableCb;
        startWorker();
    }"""

CONSTRUCTOR_NEW = """    SoundEffectsHelper(Context context, Consumer<PlayerBase> playerAvailableCb) {
        mContext = context;
        mSfxAttenuationDb = mContext.getResources().getInteger(
                com.android.internal.R.integer.config_soundEffectVolumeDb);
        mPlayerAvailableCb = playerAvailableCb;
        startWorker();
        registerAuroraOsSoundPresetObserver();
    }

    private void registerAuroraOsSoundPresetObserver() {
        // AuroraOS: reload sound effects when preset changes
        mContext.getContentResolver().registerContentObserver(
                android.provider.Settings.System.getUriFor(
                        android.provider.Settings.System.AURORA_SOUND_PRESET),
                false,
                new android.database.ContentObserver(null) {
                    @Override
                    public void onChange(boolean selfChange) {
                        unloadSoundEffects();
                        loadSoundEffects(null);
                    }
                },
                android.os.UserHandle.USER_ALL);
    }"""

changed = False

if "// AuroraOS: sound preset pack path" in text and "resolveAuroraOsPresetSoundPath" not in text:
    text = re.sub(
        r"    private String getResourceFilePath\(Resource res\) \{[\s\S]*?"
        r"        return filePath;\n    \}\n",
        GET_RESOURCE_NEW + "\n",
        text,
        count=1,
    )
    changed = True
elif "resolveAuroraOsPresetSoundPath" not in text:
    if GET_RESOURCE_OLD not in text:
        sys.exit(f"{path.name}: getResourceFilePath anchor not found")
    text = text.replace(GET_RESOURCE_OLD, GET_RESOURCE_NEW, 1)
    changed = True

if OBSERVER_MARKER not in text:
    if CONSTRUCTOR_OLD not in text:
        sys.exit(f"{path.name}: constructor anchor not found")
    text = text.replace(CONSTRUCTOR_OLD, CONSTRUCTOR_NEW, 1)
    changed = True

if not changed:
    print(f"[plasma] {path.name}: sound preset patch already up to date")
else:
    path.write_text(text, encoding="utf-8")
    print(f"[plasma] patched {path.name} (sound preset paths + reload observer)")
