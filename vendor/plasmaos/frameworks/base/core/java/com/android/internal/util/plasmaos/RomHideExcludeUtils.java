/*
 * Copyright (C) 2026 PlasmaOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.android.internal.util.plasmaos;

import android.content.ContentResolver;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Apps on this list are exempt from bionic {@code custom_rom_hide} hooks.
 * Persisted in {@link Settings.Secure#ROM_HIDE_EXCLUDE_APPLIST} and mirrored to
 * {@link #RUNTIME_LIST_PATH} for libc to read without remounting vendor.
 *
 * @hide
 */
public final class RomHideExcludeUtils {
  public static final String RUNTIME_LIST_PATH = "/data/misc/rom_hide/exclude.list";

  private static final String VENDOR_DEFAULTS =
      "/vendor/etc/rom_hide_exclude.list";

  private static volatile Set<String> sVendorDefaults;

  private enum Action {
    ADD,
    REMOVE,
    SET
  }

  private RomHideExcludeUtils() {}

  public static Set<String> getApps(ContentResolver cr) {
    if (cr == null) {
      return new HashSet<>();
    }
    String apps;
    try {
      apps = Settings.Secure.getString(cr, Settings.Secure.ROM_HIDE_EXCLUDE_APPLIST);
    } catch (IllegalStateException e) {
      return new HashSet<>();
    }
    if (apps == null) {
      return getVendorDefaults();
    }
    if (apps.isEmpty() || apps.equals(",")) {
      return new HashSet<>();
    }
    return new HashSet<>(Arrays.asList(apps.split(",")));
  }

  private static Set<String> getVendorDefaults() {
    if (sVendorDefaults != null) {
      return new HashSet<>(sVendorDefaults);
    }
    final Set<String> defaults = new HashSet<>();
    final File file = new File(VENDOR_DEFAULTS);
    if (!file.isFile()) {
      sVendorDefaults = defaults;
      return new HashSet<>(defaults);
    }
    try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
      String line;
      while ((line = reader.readLine()) != null) {
        line = line.trim();
        if (line.isEmpty() || line.startsWith("#")) {
          continue;
        }
        defaults.add(line);
      }
    } catch (IOException ignored) {
    }
    sVendorDefaults = defaults;
    return new HashSet<>(defaults);
  }

  private static void putAppsForUser(
      ContentResolver cr, String packageName, int userId, Action action) {
    if (cr == null || userId < 0) {
      return;
    }
    final Set<String> apps = new HashSet<>(getApps(cr));
    switch (action) {
      case ADD:
        if (packageName != null) {
          apps.add(packageName);
        }
        break;
      case REMOVE:
        if (packageName != null) {
          apps.remove(packageName);
        }
        break;
      case SET:
        break;
      default:
        break;
    }
    Settings.Secure.putStringForUser(
        cr, Settings.Secure.ROM_HIDE_EXCLUDE_APPLIST, String.join(",", apps), userId);
    syncRuntimeList(cr);
  }

  public static void addApp(ContentResolver cr, String packageName, int userId) {
    if (packageName == null || userId < 0) {
      return;
    }
    putAppsForUser(cr, packageName, userId, Action.ADD);
  }

  public static void removeApp(ContentResolver cr, String packageName, int userId) {
    if (packageName == null || userId < 0) {
      return;
    }
    putAppsForUser(cr, packageName, userId, Action.REMOVE);
  }

  /** Writes vendor defaults into Secure when the user has never customized the list. */
  public static void seedDefaultsIfUnset(ContentResolver cr, int userId) {
    if (cr == null || userId < 0) {
      return;
    }
    try {
      if (Settings.Secure.getStringForUser(
              cr, Settings.Secure.ROM_HIDE_EXCLUDE_APPLIST, userId)
          != null) {
        return;
      }
    } catch (IllegalStateException e) {
      return;
    }
    final Set<String> defaults = getVendorDefaults();
    Settings.Secure.putStringForUser(
        cr, Settings.Secure.ROM_HIDE_EXCLUDE_APPLIST, String.join(",", defaults), userId);
    syncRuntimeList(cr);
  }

  /** Mirrors Secure to a world-readable runtime file for bionic. */
  public static void syncRuntimeList(ContentResolver cr) {
    if (cr == null) {
      return;
    }
    final Set<String> apps = getApps(cr);
    final File dir = new File(RUNTIME_LIST_PATH).getParentFile();
    if (dir != null && !dir.exists() && !dir.mkdirs()) {
      return;
    }
    final File out = new File(RUNTIME_LIST_PATH);
    try (PrintWriter writer = new PrintWriter(new FileWriter(out, false))) {
      for (String pkg : apps) {
        if (pkg != null && !pkg.isEmpty()) {
          writer.println(pkg);
        }
      }
    } catch (IOException ignored) {
      return;
    }
    out.setReadable(true, false);
  }

  /** Called from SettingsProvider when {@link Settings.Secure#ROM_HIDE_EXCLUDE_APPLIST} changes. */
  public static void onSecureSettingChanged(ContentResolver cr, String name) {
    if (cr == null || name == null) {
      return;
    }
    if (!Settings.Secure.ROM_HIDE_EXCLUDE_APPLIST.equals(name)) {
      return;
    }
    syncRuntimeList(cr);
  }
}
