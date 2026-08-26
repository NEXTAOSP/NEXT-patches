/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.avium.launcher.data;

import org.avium.launcher.EdgeSwipeSettings;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

import com.android.launcher3.model.data.AppInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

import android.icu.text.Transliterator;

public class AppCategorizer {

  private static final String[] COLOR_BUCKETS = ColorBuckets.KEYS;

  public static class CategorizedApps {
    public final TreeMap<String, List<AppInfo>> appsMap;
    public final List<String> letters;

    public CategorizedApps(TreeMap<String, List<AppInfo>> appsMap, List<String> letters) {
      this.appsMap = appsMap;
      this.letters = letters;
    }
  }

  public CategorizedApps categorize(AppInfo[] apps, String mode, Context context) {
    if (EdgeSwipeSettings.MODE_COLOR.equals(mode)) {
      return categorizeByColor(apps, context);
    }

    TreeMap<String, List<AppInfo>> appsMap = new TreeMap<>(new LetterComparator());
    for (AppInfo app : apps) {
      String category = getLetterCategory(app.title.toString(), mode);
      if (category == null) {
        continue;
      }
      List<AppInfo> list = appsMap.computeIfAbsent(category, k -> new ArrayList<>());
      list.add(app);
    }

    for (List<AppInfo> list : appsMap.values()) {
      list.sort(Comparator.comparing(a -> a.title.toString().toLowerCase(Locale.getDefault())));
    }

    List<String> letters = new ArrayList<>(appsMap.keySet());
    return new CategorizedApps(appsMap, letters);
  }

  public CategorizedApps categorize(AppInfo[] apps) {
    return categorize(apps, EdgeSwipeSettings.MODE_DEFAULT, null);
  }

  public CategorizedApps categorize(AppInfo[] apps, String mode) {
    return categorize(apps, mode, null);
  }

  private CategorizedApps categorizeByColor(AppInfo[] apps, Context context) {
    TreeMap<String, List<AppInfo>> appsMap = new TreeMap<>();
    for (String bucket : COLOR_BUCKETS) {
      appsMap.put(bucket, new ArrayList<>());
    }

    for (AppInfo app : apps) {
      String bucket = getColorBucket(app, context);
      appsMap.get(bucket).add(app);
    }

    List<String> letters = new ArrayList<>();
    for (String bucket : COLOR_BUCKETS) {
      if (!appsMap.get(bucket).isEmpty()) {
        letters.add(bucket);
      }
    }
    return new CategorizedApps(appsMap, letters);
  }

  private String getColorBucket(AppInfo app, Context context) {
    try {
      Bitmap bitmap = getIconBitmap(app);
      if (bitmap == null) {
        return "B";
      }
      long r = 0, g = 0, b = 0, count = 0;
      int step = Math.max(1, Math.min(bitmap.getWidth(), bitmap.getHeight()) / 8);
      for (int y = 0; y < bitmap.getHeight(); y += step) {
        for (int x = 0; x < bitmap.getWidth(); x += step) {
          int color = bitmap.getPixel(x, y);
          if (Color.alpha(color) < 128) continue;
          r += Color.red(color);
          g += Color.green(color);
          b += Color.blue(color);
          count++;
        }
      }
      if (count == 0) return "B";
      float[] hsv = new float[3];
      Color.RGBToHSV((int) (r / count), (int) (g / count), (int) (b / count), hsv);
      return ColorBuckets.bucketForHue(hsv[0]);
    } catch (Exception e) {
      return "B";
    }
  }

  private Bitmap getIconBitmap(AppInfo app) {
    if (app.bitmap == null || app.bitmap.icon == null) {
      return null;
    }
    return toSoftwareBitmap(app.bitmap.icon);
  }

  /** Copy hardware/bitmaps to a CPU-readable ARGB bitmap for color sampling. */
  public static Bitmap toSoftwareBitmap(Bitmap icon) {
    if (icon == null) return null;
    if (icon.getConfig() != Bitmap.Config.HARDWARE) {
      return icon;
    }
    try {
      return icon.copy(Bitmap.Config.ARGB_8888, false);
    } catch (Exception e) {
      return null;
    }
  }

  private String getLetterCategory(String title, String mode) {
    if (title == null || title.isEmpty()) {
      return EdgeSwipeSettings.MODE_DEFAULT.equals(mode) ? "#" : null;
    }
    char c = title.charAt(0);

    if (EdgeSwipeSettings.MODE_ENGLISH.equals(mode)) {
      if (c >= 'A' && c <= 'Z') return String.valueOf(c);
      if (c >= 'a' && c <= 'z') return String.valueOf(Character.toUpperCase(c));
      return null;
    }

    if (EdgeSwipeSettings.MODE_CHINESE.equals(mode)) {
      if (!(Character.isLetter(c) && c > 127)) {
        return null;
      }
      return getPinyinInitial(c);
    }

    // default
    if (c >= 'A' && c <= 'Z') return String.valueOf(c);
    if (c >= 'a' && c <= 'z') return String.valueOf(Character.toUpperCase(c));
    if (c >= '0' && c <= '9') return "#";
    if (Character.isLetter(c) && c > 127) {
      return getPinyinInitial(c);
    }
    return "#";
  }

  private String getPinyinInitial(char c) {
    try {
      Transliterator t = Transliterator.getInstance("Han-Latin");
      String latin = t.transliterate(String.valueOf(c)).trim();
      if (latin.isEmpty()) return "#";
      char initial = Character.toUpperCase(latin.charAt(0));
      if (initial >= 'A' && initial <= 'Z') {
        return String.valueOf(initial);
      }
    } catch (Exception ignored) {
    }
    return "#";
  }

  private static class LetterComparator implements Comparator<String> {
    @Override
    public int compare(String s1, String s2) {
      boolean isS1Letter = s1.length() == 1 && s1.charAt(0) >= 'A' && s1.charAt(0) <= 'Z';
      boolean isS2Letter = s2.length() == 1 && s2.charAt(0) >= 'A' && s2.charAt(0) <= 'Z';

      if (isS1Letter && isS2Letter) {
        return s1.compareTo(s2);
      } else if (isS1Letter) {
        return -1;
      } else if (isS2Letter) {
        return 1;
      } else if (s1.equals("#") && !s2.equals("#")) {
        return 1;
      } else if (!s1.equals("#") && s2.equals("#")) {
        return -1;
      } else {
        return s1.compareTo(s2);
      }
    }
  }
}
