#!/usr/bin/env python3
"""Patch KeyguardViewMediator to honor PlasmaOS sound presets."""
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")

marker = "// PlasmaOS: preset-aware lock sounds"
if marker in text:
    # Validate structure: helper must live at class scope, not inside setupLocked().
    start_idx = text.find("    @Override\n    public void start()")
    marker_idx = text.find(marker)
    setup_end = text.rfind("    }", 0, start_idx)
    if marker_idx == -1 or start_idx == -1 or not (setup_end < marker_idx < start_idx):
        print(f"[plasma] {path.name}: repairing invalid keyguard sound preset patch")
    else:
        print(f"[plasma] {path.name}: keyguard sound preset patch already applied")
        sys.exit(0)

import_anchor = "import android.provider.Settings;\n"
if import_anchor not in text:
    sys.exit(f"{path.name}: Settings import anchor not found")
if "import android.media.PlasmaOsSoundPaths;\n" not in text:
    text = text.replace(
        import_anchor,
        import_anchor
        + "import android.database.ContentObserver;\n"
        + "import android.media.PlasmaOsSoundPaths;\n"
        + "import android.os.UserHandle;\n",
        1,
    )

sound_block_old = """        mLockSounds = new SoundPool.Builder()
                .setMaxStreams(1)
                .setAudioAttributes(
                        new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                .build();
        String soundPath = Settings.Global.getString(cr, Settings.Global.LOCK_SOUND);
        if (soundPath != null) {
            mLockSoundId = mLockSounds.load(soundPath, 1);
        }
        if (soundPath == null || mLockSoundId == 0) {
            Log.w(TAG, "failed to load lock sound from " + soundPath);
        }
        soundPath = Settings.Global.getString(cr, Settings.Global.UNLOCK_SOUND);
        if (soundPath != null) {
            mUnlockSoundId = mLockSounds.load(soundPath, 1);
        }
        if (soundPath == null || mUnlockSoundId == 0) {
            Log.w(TAG, "failed to load unlock sound from " + soundPath);
        }
        soundPath = Settings.Global.getString(cr, Settings.Global.TRUSTED_SOUND);
        if (soundPath != null) {
            mTrustedSoundId = mLockSounds.load(soundPath, 1);
        }
        if (soundPath == null || mTrustedSoundId == 0) {
            Log.w(TAG, "failed to load trusted sound from " + soundPath);
        }"""

sound_block_new = """        reloadPlasmaOsLockSounds(cr);"""

helper = """
    // PlasmaOS: preset-aware lock sounds
    private void reloadPlasmaOsLockSounds(ContentResolver cr) {
        if (mLockSounds != null) {
            if (mLockSoundStreamId != 0) {
                mLockSounds.stop(mLockSoundStreamId);
                mLockSoundStreamId = 0;
            }
            mLockSounds.release();
            mLockSounds = null;
        }
        mLockSoundId = 0;
        mUnlockSoundId = 0;
        mTrustedSoundId = 0;

        mLockSounds = new SoundPool.Builder()
                .setMaxStreams(1)
                .setAudioAttributes(
                        new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                .build();

        String soundPath = PlasmaOsSoundPaths.resolveUiSoundPath(mContext,
                Settings.Global.getString(cr, Settings.Global.LOCK_SOUND));
        if (soundPath != null) {
            mLockSoundId = mLockSounds.load(soundPath, 1);
        }
        if (soundPath == null || mLockSoundId == 0) {
            Log.w(TAG, "failed to load lock sound from " + soundPath);
        }
        soundPath = PlasmaOsSoundPaths.resolveUiSoundPath(mContext,
                Settings.Global.getString(cr, Settings.Global.UNLOCK_SOUND));
        if (soundPath != null) {
            mUnlockSoundId = mLockSounds.load(soundPath, 1);
        }
        if (soundPath == null || mUnlockSoundId == 0) {
            Log.w(TAG, "failed to load unlock sound from " + soundPath);
        }
        soundPath = PlasmaOsSoundPaths.resolveUiSoundPath(mContext,
                Settings.Global.getString(cr, Settings.Global.TRUSTED_SOUND));
        if (soundPath != null) {
            mTrustedSoundId = mLockSounds.load(soundPath, 1);
        }
        if (soundPath == null || mTrustedSoundId == 0) {
            Log.w(TAG, "failed to load trusted sound from " + soundPath);
        }
    }

    private void registerPlasmaOsSoundPresetObserver() {
        mContext.getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.PLASMA_SOUND_PRESET),
                false,
                new ContentObserver(null) {
                    @Override
                    public void onChange(boolean selfChange) {
                        reloadPlasmaOsLockSounds(mContext.getContentResolver());
                    }
                },
                UserHandle.USER_ALL);
    }

"""

start_anchor = "    @Override\n    public void start() {"
if start_anchor not in text:
    sys.exit(f"{path.name}: start() anchor not found")

# Strip any previous broken inline insertion before re-applying.
if marker in text:
    helper_start = text.find(marker)
    start_idx = text.find(start_anchor)
    if helper_start != -1 and helper_start < start_idx:
        text = text[:helper_start] + text[start_idx:]

if sound_block_old not in text and "reloadPlasmaOsLockSounds(cr);" not in text:
    sys.exit(f"{path.name}: lock sound load anchor not found")

if sound_block_old in text:
    text = text.replace(sound_block_old, sound_block_new, 1)

init_anchor = "        mWorkLockController = new WorkLockActivityController(mContext, mUserTracker);"
if init_anchor not in text:
    sys.exit(f"{path.name}: init anchor not found")
if "registerPlasmaOsSoundPresetObserver();" not in text:
    text = text.replace(
        init_anchor,
        "        registerPlasmaOsSoundPresetObserver();\n" + init_anchor,
        1,
    )

if marker not in text:
    text = text.replace(start_anchor, helper + start_anchor, 1)

path.write_text(text, encoding="utf-8")
print(f"[plasma] patched {path.name} (preset lock/unlock/trusted sounds)")
