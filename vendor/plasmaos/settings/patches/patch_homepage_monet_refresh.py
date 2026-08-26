#!/usr/bin/env python3
"""Refresh Settings homepage tile colors when wallpaper Monet theme changes (idempotent)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: refresh homepage icons for Monet"


def patch_homepage_preference(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[artistos-settings] {path.name} already patched")
        return

    imports = """\
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;

import androidx.annotation.DrawableRes;
"""
    if "import android.content.res.TypedArray;" not in text:
        text = text.replace(
            "import android.content.Context;\n",
            "import android.content.Context;\n" + imports,
        )

    text = text.replace(
        "    private final HomepagePreferenceLayoutHelper mHelper;\n",
        "    private final HomepagePreferenceLayoutHelper mHelper;\n"
        "    @DrawableRes private int mHomepageIconResId;\n",
        1,
    )

    for old, new in [
        (
            "        mHelper = new HomepagePreferenceLayoutHelper(this);\n"
            "    }\n\n"
            "    public HomepagePreference(Context context, AttributeSet attrs, int defStyleAttr) {",
            "        mHelper = new HomepagePreferenceLayoutHelper(this);\n"
            "        captureIconResId(context, attrs);\n"
            "    }\n\n"
            "    public HomepagePreference(Context context, AttributeSet attrs, int defStyleAttr) {",
        ),
        (
            "        mHelper = new HomepagePreferenceLayoutHelper(this);\n"
            "    }\n\n"
            "    public HomepagePreference(Context context, AttributeSet attrs) {",
            "        mHelper = new HomepagePreferenceLayoutHelper(this);\n"
            "        captureIconResId(context, attrs);\n"
            "    }\n\n"
            "    public HomepagePreference(Context context, AttributeSet attrs) {",
        ),
        (
            "        mHelper = new HomepagePreferenceLayoutHelper(this);\n"
            "    }\n\n"
            "    public HomepagePreference(Context context) {",
            "        mHelper = new HomepagePreferenceLayoutHelper(this);\n"
            "        captureIconResId(context, null);\n"
            "    }\n\n"
            "    public HomepagePreference(Context context) {",
        ),
    ]:
        text = text.replace(old, new, 1)

    helper_methods = f"""

    private void captureIconResId(Context context, AttributeSet attrs) {{
        if (attrs == null) {{
            return;
        }}
        final TypedArray a = context.obtainStyledAttributes(
                attrs, androidx.preference.R.styleable.Preference);
        mHomepageIconResId = a.getResourceId(androidx.preference.R.styleable.Preference_icon, 0);
        a.recycle();
    }}

    /** {MARKER} */
    public void refreshHomepageIcon() {{
        if (mHomepageIconResId != 0) {{
            setIcon(mHomepageIconResId);
        }} else {{
            final Drawable icon = getIcon();
            if (icon != null && icon.getConstantState() != null) {{
                setIcon(icon.getConstantState().newDrawable().mutate());
            }}
        }}
    }}
"""
    text = text.replace(
        "    @Override\n    public HomepagePreferenceLayoutHelper getHelper() {\n",
        helper_methods + "\n    @Override\n    public HomepagePreferenceLayoutHelper getHelper() {\n",
        1,
    )

    path.write_text(text, encoding="utf-8")
    print(f"[artistos-settings] patched {path}")


def patch_top_level_settings(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[artistos-settings] {path.name} already patched")
        return

    imports = """\
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import com.android.settings.widget.HomepagePreference;
"""
    if "import android.database.ContentObserver;" not in text:
        text = text.replace(
            "import android.content.res.Configuration;\n",
            "import android.content.res.Configuration;\n" + imports,
        )

    observer_field = f"""
    // {MARKER}
    private final ContentObserver mThemeOverlayObserver =
            new ContentObserver(new Handler(Looper.getMainLooper())) {{
                @Override
                public void onChange(boolean selfChange) {{
                    refreshHomepagePreferenceIcons();
                }}

                @Override
                public void onChange(boolean selfChange, Uri uri) {{
                    refreshHomepagePreferenceIcons();
                }}
            }};

"""
    text = text.replace(
        "    private ActivityEmbeddingController mActivityEmbeddingController;\n",
        "    private ActivityEmbeddingController mActivityEmbeddingController;\n" + observer_field,
        1,
    )

    on_start = """\
        final Context context = getContext();
        if (context != null) {
            context.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(
                            Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES),
                    false,
                    mThemeOverlayObserver);
        }
"""
    text = text.replace(
        "        super.onStart();\n    }\n\n    private boolean isOnlyOneActivityInTask()",
        "        super.onStart();\n" + on_start + "    }\n\n    @Override\n"
        "    public void onStop() {\n"
        "        final Context context = getContext();\n"
        "        if (context != null) {\n"
        "            context.getContentResolver().unregisterContentObserver(mThemeOverlayObserver);\n"
        "        }\n"
        "        super.onStop();\n"
        "    }\n\n    private boolean isOnlyOneActivityInTask()",
        1,
    )

    on_config = """\
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        highlightPreferenceIfNeeded();
        refreshHomepagePreferenceIcons();
    }

    private void refreshHomepagePreferenceIcons() {
        iteratePreferences(preference -> {
            if (preference instanceof HomepagePreference) {
                ((HomepagePreference) preference).refreshHomepageIcon();
            }
        });
        final RecyclerView listView = getListView();
        if (listView != null && listView.getAdapter() != null) {
            listView.getAdapter().notifyDataSetChanged();
        }
    }
"""
    text = text.replace(
        "    public void onConfigurationChanged(Configuration newConfig) {\n"
        "        super.onConfigurationChanged(newConfig);\n"
        "        highlightPreferenceIfNeeded();\n"
        "    }\n",
        on_config,
        1,
    )

    path.write_text(text, encoding="utf-8")
    print(f"[artistos-settings] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1])
    patch_homepage_preference(
        source / "packages/apps/Settings/src/com/android/settings/widget/HomepagePreference.java"
    )
    patch_top_level_settings(
        source / "packages/apps/Settings/src/com/android/settings/homepage/TopLevelSettings.java"
    )


if __name__ == "__main__":
    main()
