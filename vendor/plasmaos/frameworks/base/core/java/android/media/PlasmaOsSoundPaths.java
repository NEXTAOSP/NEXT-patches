/*
 * Copyright (C) 2026 PlasmaOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package android.media;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.Context;
import android.os.Environment;
import android.os.UserHandle;
import android.provider.Settings;

import java.io.File;

/**
 * Resolves UI/system sound file paths for PlasmaOS sound presets.
 *
 * @hide
 */
public final class PlasmaOsSoundPaths {

    public static final String PRESET_AXION = "axion";
    public static final String PRESET_OXYGEN = "oxygen";
    public static final String PRESET_HYDROGEN = "hydrogen";

    private static final String UI_PRESET_ROOT =
            Environment.getProductDirectory() + "/media/audio/ui_presets/";
    private static final String UI_DEFAULT_ROOT =
            Environment.getProductDirectory() + "/media/audio/ui/";
    private static final String TONE_PRESET_ROOT =
            Environment.getProductDirectory() + "/media/audio/sound_presets/";

    private PlasmaOsSoundPaths() {}

    @NonNull
    public static String getActivePreset(@NonNull Context context) {
        String preset = Settings.System.getStringForUser(
                context.getContentResolver(),
                Settings.System.PLASMA_SOUND_PRESET,
                UserHandle.USER_CURRENT);
        if (PRESET_HYDROGEN.equals(preset)) {
            return preset;
        }
        return PRESET_AXION;
    }

    /** Resolve a UI sound path or bare filename to the active preset file when present. */
    @Nullable
    public static String resolveUiSoundPath(
            @NonNull Context context, @Nullable String pathOrFileName) {
        if (pathOrFileName == null || pathOrFileName.isEmpty()) {
            return pathOrFileName;
        }
        String fileName = pathOrFileName;
        int slash = pathOrFileName.lastIndexOf('/');
        if (slash >= 0) {
            fileName = pathOrFileName.substring(slash + 1);
        }
        String presetPath = resolvePresetUiFile(getActivePreset(context), fileName);
        if (presetPath != null) {
            return presetPath;
        }
        return pathOrFileName;
    }

    @Nullable
    public static String resolvePresetUiFile(@NonNull String preset, @Nullable String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return null;
        }
        String[] presets = PRESET_AXION.equals(preset)
                ? new String[] { preset }
                : new String[] { preset, PRESET_AXION };
        for (String candidate : presets) {
            String path = UI_PRESET_ROOT + candidate + "/" + fileName;
            if (new File(path).isFile()) {
                return path;
            }
        }
        return null;
    }

    @NonNull
    public static String presetUiPath(@NonNull String preset, @NonNull String fileName) {
        return UI_PRESET_ROOT + preset + "/" + fileName;
    }

    @NonNull
    public static String defaultUiPath(@NonNull String fileName) {
        return UI_DEFAULT_ROOT + fileName;
    }

    @NonNull
    public static String presetTonePath(
            @NonNull String preset, @NonNull String category, @NonNull String fileName) {
        return TONE_PRESET_ROOT + preset + "/" + category + "/" + fileName;
    }

    @NonNull
    public static String mediaTonePath(
            @NonNull String category, @NonNull String subDir, @NonNull String fileName) {
        return Environment.getProductDirectory() + "/media/audio/" + category + "/"
                + subDir + "/" + fileName;
    }

    @NonNull
    public static String fileUri(@NonNull String absolutePath) {
        return "file://" + absolutePath;
    }
}
