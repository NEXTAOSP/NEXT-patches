#!/usr/bin/env python3
"""AuroraOS: Lunaris-style layered long-press popup (blur + non-Compose menu)."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

MARKER = "AuroraOS: Lunaris popup blur"
ROOT = Path(__file__).resolve().parents[1]
POPUP_BLUR = ROOT / "popup-blur"
LEGACY_MENU = "false /* AuroraOS: Lunaris layered popup */"

ARROW_FIELD = f"""
    private final BlurBackgroundHelper mBlurBackgroundHelper; // {MARKER}
"""

ARROW_INIT = f"""
        mBlurBackgroundHelper =
                mActivityContext.getActivityComponent().getBlurBackgroundHelper(); // {MARKER}
"""

ARROW_BLUR_METHODS = f"""
    private Drawable getPopupSurfaceDrawable(Drawable bg) {{ // {MARKER}
        if (bg instanceof LayerDrawable layer && layer.getNumberOfLayers() > 1) {{
            return layer.getDrawable(layer.getNumberOfLayers() - 1);
        }}
        return bg;
    }}

    private void applyPopupBlurToHierarchy() {{ // {MARKER}
        applyPopupBlurToHierarchy(this, null);
    }}

    private void applyPopupBlurToHierarchy(View view, View parent) {{ // {MARKER}
        if (isShortcutContainer(view)) {{
            mBlurBackgroundHelper.applyPopupBlurBackground(view);
        }} else if (isShortcutOrWrapper(view)
                && (parent == null || !isShortcutContainer(parent))) {{
            mBlurBackgroundHelper.applyPopupBlurBackground(view);
        }}
        if (view instanceof ViewGroup viewGroup) {{
            for (int i = 0; i < viewGroup.getChildCount(); i++) {{
                applyPopupBlurToHierarchy(viewGroup.getChildAt(i), view);
            }}
        }}
    }}
"""

ARROW_BLUR_HIERARCHY_OLD = """\
    private void applyPopupBlurToHierarchy(View view, View parent) { // AuroraOS: Lunaris popup blur
        if (isShortcutContainer(view)) {
            mBlurBackgroundHelper.applyPopupBlurBackground(view);
        } else if (isShortcutOrWrapper(view)
                && (parent == null || !isShortcutContainer(parent))) {
            mBlurBackgroundHelper.applyPopupBlurBackground(view);
        }
        if (view instanceof ViewGroup viewGroup) {
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                applyPopupBlurToHierarchy(viewGroup.getChildAt(i), view);
            }
        }
    }
"""

ARROW_BLUR_HIERARCHY_NEW = f"""\
    private void applyPopupBlurToHierarchy(View view, View parent) {{ // {MARKER}
        // Sheet containers keep one blur; null-bg category wrappers blur each child row
        // (Axion-style intra-category seams for app long-press).
        if (isShortcutContainer(view) && view.getBackground() != null) {{
            mBlurBackgroundHelper.applyPopupBlurBackground(view);
        }} else if (isShortcutOrWrapper(view)
                && (parent == null
                        || !isShortcutContainer(parent)
                        || parent.getBackground() == null)) {{
            mBlurBackgroundHelper.applyPopupBlurBackground(view);
        }}
        if (view instanceof ViewGroup viewGroup) {{
            for (int i = 0; i < viewGroup.getChildCount(); i++) {{
                applyPopupBlurToHierarchy(viewGroup.getChildAt(i), view);
            }}
        }}
    }}
"""

COMPOSE_FLAG_FILES = [
    "src/com/android/launcher3/popup/PopupContainer.kt",
    "src/com/android/launcher3/popup/PopupContainerWithArrow.kt",
    "src/com/android/launcher3/popup/PopupControllerAppIcons.kt",
    "src/com/android/launcher3/popup/LauncherPopupLiveUpdateHandler.java",
    "quickstep/src/com/android/launcher3/taskbar/TaskbarPopupController.java",
]


def copy_blur_helpers(launcher: Path) -> None:
    shutil.copy2(
        POPUP_BLUR / "BlurBackgroundHelper.kt",
        launcher / "src/com/android/launcher3/util/BlurBackgroundHelper.kt",
    )
    shutil.copy2(
        POPUP_BLUR / "QuickstepBackgroundBlurHelper.kt",
        launcher
        / "quickstep/src/com/android/launcher3/util/QuickstepBackgroundBlurHelper.kt",
    )
    shutil.copy2(
        POPUP_BLUR / "res/color/drop_target_text.xml",
        launcher / "res/color/drop_target_text.xml",
    )
    print("[aurora-lunaris-popup] installed blur helpers + drop_target_text fix")


def patch_v31_drop_target_colors(launcher: Path) -> None:
    """Monet system_* colors / theme attrs break DropTarget TextView on API 37."""
    path = launcher / "res/values-v31/colors.xml"
    if not path.is_file():
        print("[aurora-lunaris-popup] skip v31 colors (no file)")
        return
    text = path.read_text(encoding="utf-8")
    marker = "AuroraOS: solid drop target colors"
    replacements = {
        "<color name=\"workspace_accent_color_light\">@android:color/system_accent1_100</color>":
            f"<color name=\"workspace_accent_color_light\">#D3E3FD</color> <!-- {marker} -->",
        "<color name=\"workspace_accent_color_dark\">@android:color/system_accent1_900</color>":
            f"<color name=\"workspace_accent_color_dark\">#041E49</color> <!-- {marker} -->",
        "<color name=\"drop_target_hover_text_color_light\">@android:color/system_accent1_900</color>":
            f"<color name=\"drop_target_hover_text_color_light\">#041E49</color> <!-- {marker} -->",
        "<color name=\"drop_target_hover_text_color_dark\">@android:color/system_accent1_100</color>":
            f"<color name=\"drop_target_hover_text_color_dark\">#D3E3FD</color> <!-- {marker} -->",
        "<color name=\"workspace_text_color_light\">@android:color/system_neutral1_0</color>":
            f"<color name=\"workspace_text_color_light\">#FFFFFFFF</color> <!-- {marker} -->",
        "<color name=\"workspace_text_color_dark\">@android:color/system_neutral1_1000</color>":
            f"<color name=\"workspace_text_color_dark\">#FF000000</color> <!-- {marker} -->",
        "<color name=\"workspace_surface_color\">@android:color/system_accent1_100</color>":
            f"<color name=\"workspace_surface_color\">#D3E3FD</color> <!-- {marker} -->",
    }
    changed = False
    for old, new in replacements.items():
        if old in text:
            text = text.replace(old, new)
            changed = True
    if not changed:
        print("[aurora-lunaris-popup] v31 drop target colors already patched")
        return
    path.write_text(text, encoding="utf-8")
    print("[aurora-lunaris-popup] patched values-v31 drop target colors")


def patch_search_container_colors(launcher: Path) -> None:
    """?attr/ textColorHint becomes ComplexColor type=0x2 on API 37 TextView inflate."""
    path = launcher / "res/layout/search_container_all_apps.xml"
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    marker = "AuroraOS: solid search text colors"
    if marker in text:
        print("[aurora-lunaris-popup] search_container colors already patched")
        return
    old = """    android:textColor="@color/materialColorOnSurface"
    android:textColorHint="?attr/allAppsSearchTextColor"
    android:textSize="20sp" />"""
    new = """    android:textColor="#FF30323A"
    android:textColorHint="#FF5D5F68"
    android:textSize="20sp" />"""
    if old not in text:
        raise SystemExit("[aurora-lunaris-popup] search_container_all_apps color anchor missing")
    text = text.replace(old, new)
    if marker not in text:
        text = text.replace(
            "-->\n<com.android.launcher3.allapps.search.AppsSearchContainerLayout",
            f"-->\n<!-- {marker} -->\n"
            "<com.android.launcher3.allapps.search.AppsSearchContainerLayout",
            1,
        )
    path.write_text(text, encoding="utf-8")
    print("[aurora-lunaris-popup] patched search_container_all_apps solid colors")


def patch_v34_system_color_aliases(launcher: Path) -> None:
    """Avoid @android:color/system_* dynamic aliases that break TextView ColorStateList."""
    path = launcher / "res/values-v34/colors.xml"
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    marker = "AuroraOS: solid system color aliases"
    if marker in text:
        print("[aurora-lunaris-popup] v34 system color aliases already patched")
        return
    # Solid fallbacks matching frameworks/base values/colors.xml static palette.
    replacements = {
        "<color name=\"system_on_surface_light\">@android:color/system_on_surface_light</color>":
            f"<color name=\"system_on_surface_light\">#30323A</color> <!-- {marker} -->",
        "<color name=\"system_on_surface_variant_light\">@android:color/system_on_surface_variant_light</color>":
            f"<color name=\"system_on_surface_variant_light\">#5D5F68</color> <!-- {marker} -->",
        "<color name=\"system_on_surface_dark\">@android:color/system_on_surface_dark</color>":
            f"<color name=\"system_on_surface_dark\">#E3E2E4</color> <!-- {marker} -->",
        "<color name=\"system_on_surface_variant_dark\">@android:color/system_on_surface_variant_dark</color>":
            f"<color name=\"system_on_surface_variant_dark\">#C6C5D0</color> <!-- {marker} -->",
    }
    changed = False
    for old, new in replacements.items():
        if old in text:
            text = text.replace(old, new)
            changed = True
    if not changed:
        print("[aurora-lunaris-popup] v34 system color aliases nothing to patch")
        return
    path.write_text(text, encoding="utf-8")
    print("[aurora-lunaris-popup] patched values-v34 system color aliases")


def patch_homescreen_theme_solid_colors(launcher: Path) -> None:
    """API 37 TextView crashes on ?attr/ theme colors (ComplexColor type=0x2)."""
    styles = launcher / "res/values/styles.xml"
    text = styles.read_text(encoding="utf-8")
    marker = "AuroraOS: solid HomeScreenElementTheme"
    if marker in text:
        print("[aurora-lunaris-popup] HomeScreenElementTheme already solid")
    else:
        old = """    <style name="HomeScreenElementTheme">
        <item name="android:colorEdgeEffect">?attr/workspaceTextColor</item>
        <item name="android:textColorPrimary">?attr/workspaceTextColor</item>
        <item name="android:textColorSecondary">?attr/workspaceTextColor</item>
    </style>"""
        new = f"""    <!-- {marker} -->
    <style name="HomeScreenElementTheme">
        <item name="android:colorEdgeEffect">@color/workspace_text_color_light</item>
        <item name="android:textColorPrimary">@color/workspace_text_color_light</item>
        <item name="android:textColorSecondary">@color/workspace_text_color_light</item>
        <item name="android:textColor">@color/workspace_text_color_light</item>
    </style>"""
        if old not in text:
            raise SystemExit("[aurora-lunaris-popup] HomeScreenElementTheme anchor missing")
        text = text.replace(old, new)
        styles.write_text(text, encoding="utf-8")
        print("[aurora-lunaris-popup] patched HomeScreenElementTheme solid colors")

    # Layouts + drawables: replace theme attr color refs that crash inflate.
    replacements = {
        "?attr/workspaceTextColor": "@color/workspace_text_color_light",
        "?workspaceTextColor": "@color/workspace_text_color_light",
        "?attr/workspaceAccentColor": "@color/workspace_accent_color_light",
        "?workspaceAccentColor": "@color/workspace_accent_color_light",
        "?attr/workspaceAmbientShadowColor": "#40000000",
        "?workspaceAmbientShadowColor": "#40000000",
        "?attr/workspaceKeyShadowColor": "#89000000",
        "?workspaceKeyShadowColor": "#89000000",
        "?attr/workspaceShadowColor": "#B0000000",
        "?workspaceShadowColor": "#B0000000",
        "?attr/workspaceSurfaceColor": "@color/workspace_surface_color",
    }
    n_files = 0
    for path in sorted(
        list((launcher / "res/layout").glob("*.xml"))
        + list((launcher / "res/drawable").glob("*.xml"))
        + list((launcher / "res/drawable-v28").glob("*.xml"))
    ):
        body = path.read_text(encoding="utf-8")
        orig = body
        for old, new in replacements.items():
            body = body.replace(old, new)
        if body != orig:
            path.write_text(body, encoding="utf-8")
            n_files += 1
    print(f"[aurora-lunaris-popup] solid-ified workspace colors in {n_files} res files")

    # QuickSpaceText style still uses ?attr/shadow colors.
    styles2 = styles.read_text(encoding="utf-8")
    qs_marker = "AuroraOS: solid QuickSpaceText shadows"
    if qs_marker not in styles2 and "?attr/workspaceAmbientShadowColor" in styles2:
        styles2 = styles2.replace(
            '<item name="android:shadowColor">?attr/workspaceShadowColor</item>',
            f'<item name="android:shadowColor">#B0000000</item> <!-- {qs_marker} -->',
        )
        styles2 = styles2.replace(
            '<item name="ambientShadowColor">?attr/workspaceAmbientShadowColor</item>',
            '<item name="ambientShadowColor">#40000000</item>',
        )
        styles2 = styles2.replace(
            '<item name="keyShadowColor">?attr/workspaceKeyShadowColor</item>',
            '<item name="keyShadowColor">#89000000</item>',
        )
        styles.write_text(styles2, encoding="utf-8")
        print("[aurora-lunaris-popup] patched QuickSpaceText shadow colors")

    reserved = launcher / "res/layout/reserved_container_workspace.xml"
    if reserved.is_file():
        body = reserved.read_text(encoding="utf-8")
        bmarker = "AuroraOS: BubbleTextView solid textColor"
        if bmarker not in body and "dummyBubbleTextView" in body:
            body = body.replace(
                """        <com.android.launcher3.BubbleTextView
            android:layout_gravity="center"
            android:id="@+id/dummyBubbleTextView"
            android:visibility="invisible"
            android:layout_width="0dp"
            android:layout_height="36dp"
            android:contentDescription="" />""",
                f"""        <!-- {bmarker} -->
        <com.android.launcher3.BubbleTextView
            android:layout_gravity="center"
            android:id="@+id/dummyBubbleTextView"
            android:visibility="invisible"
            android:layout_width="0dp"
            android:layout_height="36dp"
            android:textColor="@color/workspace_text_color_light"
            android:contentDescription="" />""",
            )
            reserved.write_text(body, encoding="utf-8")
            print("[aurora-lunaris-popup] patched reserved_container BubbleTextView")


def patch_drop_target_style(launcher: Path) -> None:
    """Avoid TextAppearance.DeviceDefault + HomeScreenElementTheme attr resolution crash."""
    styles = launcher / "res/values/styles.xml"
    text = styles.read_text(encoding="utf-8")
    marker = "AuroraOS: DropTarget solid style"
    if marker in text:
        print("[aurora-lunaris-popup] DropTarget style already patched")
    else:
        old = """    <style name="DropTargetButtonBase" parent="@android:style/TextAppearance.DeviceDefault.Medium">
        <item name="android:drawablePadding">@dimen/drop_target_button_drawable_padding</item>
        <item name="android:padding">14dp</item>
        <item name="android:includeFontPadding">false</item>
        <item name="android:textColor">@color/drop_target_text</item>
        <item name="android:textSize">@dimen/drop_target_text_size</item>
        <item name="android:singleLine">true</item>
        <item name="android:ellipsize">end</item>
        <item name="android:background">@drawable/drop_target_background</item>
    </style>"""
        new = f"""    <!-- {marker}: do not parent TextAppearance (theme attr ComplexColor crash on API 37) -->
    <style name="DropTargetButtonBase" parent="@android:style/Widget">
        <item name="android:drawablePadding">@dimen/drop_target_button_drawable_padding</item>
        <item name="android:padding">14dp</item>
        <item name="android:includeFontPadding">false</item>
        <item name="android:textColor">@color/drop_target_text</item>
        <item name="android:textSize">@dimen/drop_target_text_size</item>
        <item name="android:singleLine">true</item>
        <item name="android:ellipsize">end</item>
        <item name="android:background">@drawable/drop_target_background</item>
    </style>"""
        if old not in text:
            raise SystemExit("[aurora-lunaris-popup] DropTargetButtonBase anchor missing")
        styles.write_text(text.replace(old, new), encoding="utf-8")
        print("[aurora-lunaris-popup] patched DropTargetButtonBase style")

    bar = launcher / "res/layout/drop_target_bar.xml"
    bar_text = bar.read_text(encoding="utf-8")
    bar_marker = "AuroraOS: no HomeScreenElementTheme on DropTargetBar"
    if bar_marker in bar_text and 'android:theme="@style/HomeScreenElementTheme"' not in bar_text:
        print("[aurora-lunaris-popup] drop_target_bar theme already patched")
        return
    if 'android:theme="@style/HomeScreenElementTheme"' not in bar_text:
        print("[aurora-lunaris-popup] drop_target_bar has no HomeScreenElementTheme (ok)")
        return
    # Comment must NOT sit inside the opening tag attribute list (invalid XML).
    bar_text = bar_text.replace(
        '    android:theme="@style/HomeScreenElementTheme"\n',
        "",
        1,
    )
    if bar_marker not in bar_text:
        bar_text = bar_text.replace(
            "    android:visibility=\"invisible\">\n",
            f"    android:visibility=\"invisible\">\n"
            f"    <!-- {bar_marker} -->\n",
            1,
        )
    bar.write_text(bar_text, encoding="utf-8")
    print("[aurora-lunaris-popup] removed HomeScreenElementTheme from drop_target_bar")


def patch_item_info_matcher_clone_user(launcher: Path) -> None:
    """Hot-replaced system APK may lack QUERY_USERS grant; dual-app probe must not crash."""
    path = launcher / "src/com/android/launcher3/util/ItemInfoMatcher.java"
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    marker = "AuroraOS: safe getCloneUserId"
    if marker in text:
        print("[aurora-lunaris-popup] ItemInfoMatcher already patched")
        return
    old = """    public static int getCloneUserId(UserManager userManager) {
        for (UserHandle userHandle : userManager.getUserProfiles()) {
            if (userManager.getUserInfo(userHandle.getIdentifier()).isCloneProfile()) {
                return userHandle.getIdentifier();
            }
        }
        return -1;
    }"""
    new = f"""    public static int getCloneUserId(UserManager userManager) {{
        try {{ // {marker}
            for (UserHandle userHandle : userManager.getUserProfiles()) {{
                if (userManager.getUserInfo(userHandle.getIdentifier()).isCloneProfile()) {{
                    return userHandle.getIdentifier();
                }}
            }}
        }} catch (SecurityException ignored) {{
            // Missing QUERY_USERS (e.g. hotpush without full privapp regrant).
        }}
        return -1;
    }}"""
    if old not in text:
        raise SystemExit("[aurora-lunaris-popup] ItemInfoMatcher getCloneUserId anchor missing")
    path.write_text(text.replace(old, new), encoding="utf-8")
    print("[aurora-lunaris-popup] patched ItemInfoMatcher safe getCloneUserId")


def disable_compose_popup(launcher: Path) -> None:
    for rel in COMPOSE_FLAG_FILES:
        path = launcher / rel
        if not path.is_file():
            print(f"[aurora-lunaris-popup] skip missing {rel}")
            continue
        text = path.read_text(encoding="utf-8")
        if LEGACY_MENU in text:
            continue
        text2 = text.replace("Flags.expandableLongPressMenu()", LEGACY_MENU)
        if text2 == text:
            print(f"[aurora-lunaris-popup] no compose flag in {rel}")
            continue
        path.write_text(text2, encoding="utf-8")
        print(f"[aurora-lunaris-popup] legacy menu in {rel}")


def patch_arrow_popup(launcher: Path) -> None:
    path = launcher / "src/com/android/launcher3/popup/ArrowPopup.java"
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        if ARROW_BLUR_HIERARCHY_NEW in text:
            path.write_text(text.replace(ARROW_BLUR_HIERARCHY_NEW, ARROW_BLUR_HIERARCHY_OLD), encoding="utf-8")
            print("[aurora-lunaris-popup] ArrowPopup blur: restore category sheet")
            return
        print("[aurora-lunaris-popup] ArrowPopup already patched")
        return

    if "import com.android.launcher3.util.BlurBackgroundHelper;" not in text:
        text = text.replace(
            "import android.graphics.drawable.GradientDrawable;",
            "import android.graphics.drawable.GradientDrawable;\n"
            "import android.graphics.drawable.LayerDrawable;\n"
            "import com.android.launcher3.util.BlurBackgroundHelper;",
        )

    text = text.replace(
        "    protected final int[] mColors;\n",
        "    protected final int[] mColors;\n" + ARROW_FIELD,
    )
    text = text.replace(
        "        mActivityContext = (T) ActivityContext.lookupContext(context);\n",
        "        mActivityContext = (T) ActivityContext.lookupContext(context);\n" + ARROW_INIT,
    )
    text = text.replace(
        "                if (colors != null && isShortcutContainer(view)) {\n"
        "                    setChildColor(view.getBackground(), colors[0], colorAnimator);\n"
        "                    mArrowColor = colors[0];\n"
        "                }\n",
        "                if (colors != null && isShortcutContainer(view)) {\n"
        "                    setChildColor(view.getBackground(), colors[0], colorAnimator);\n"
        "                    mArrowColor = mBlurBackgroundHelper.getPopupBlurSurfaceColor(colors[0]);\n"
        "                }\n",
    )
    text = text.replace(
        "        colorAnimator.setDuration(0).start();\n"
        "        measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);\n"
        "    }\n",
        "        colorAnimator.setDuration(0).start();\n"
        "        measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);\n"
        f"        if (mBlurBackgroundHelper.isPopupBlurEnabled()) {{ // {MARKER}\n"
        "            post(this::applyPopupBlurToHierarchy);\n"
        "        }\n"
        "    }\n",
    )

    old_set_child = """    protected void setChildColor(Drawable bg, int color, AnimatorSet animatorSetOut) {
        if (bg instanceof GradientDrawable) {
            GradientDrawable gd = (GradientDrawable) bg.mutate();
            int oldColor = ((GradientDrawable) bg).getColor().getDefaultColor();
            animatorSetOut.play(ObjectAnimator.ofArgb(gd, "color", oldColor, color));
        } else if (bg instanceof ColorDrawable) {
            ColorDrawable cd = (ColorDrawable) bg.mutate();
            int oldColor = ((ColorDrawable) bg).getColor();
            animatorSetOut.play(ObjectAnimator.ofArgb(cd, "color", oldColor, color));
        }
    }"""

    new_set_child = f"""    protected void setChildColor(Drawable bg, int color, AnimatorSet animatorSetOut) {{
        color = mBlurBackgroundHelper.getPopupBlurSurfaceColor(color); // {MARKER}
        Drawable surface = getPopupSurfaceDrawable(bg);
        if (surface instanceof GradientDrawable) {{
            GradientDrawable gd = (GradientDrawable) surface.mutate();
            int oldColor = ((GradientDrawable) surface).getColor().getDefaultColor();
            animatorSetOut.play(ObjectAnimator.ofArgb(gd, "color", oldColor, color));
        }} else if (surface instanceof ColorDrawable) {{
            ColorDrawable cd = (ColorDrawable) surface.mutate();
            int oldColor = ((ColorDrawable) surface).getColor();
            animatorSetOut.play(ObjectAnimator.ofArgb(cd, "color", oldColor, color));
        }}
    }}"""

    if old_set_child not in text:
        raise SystemExit("[aurora-lunaris-popup] ArrowPopup setChildColor anchor missing")
    text = text.replace(old_set_child, new_set_child + ARROW_BLUR_METHODS)

    text = text.replace(
        "            setElevation(mElevation);\n"
        "            mArrow.setElevation(mElevation);\n",
        "            float elevation = mBlurBackgroundHelper.isPopupBlurEnabled() ? 0f : mElevation;\n"
        "            setElevation(elevation);\n"
        "            mArrow.setElevation(elevation);\n",
    )
    text = text.replace(
        "    protected boolean shouldAddArrow() {\n        return true;\n    }\n",
        "    protected boolean shouldAddArrow() {\n"
        f"        return !mBlurBackgroundHelper.isPopupBlurEnabled(); // {MARKER}\n"
        "    }\n",
    )
    text = text.replace(
        "        if (Gravity.isVertical(mGravity)) {\n"
        "            setY(dragLayer.getHeight() / 2 - getMeasuredHeight() / 2);\n"
        "        }\n"
        "    }\n",
        "        if (Gravity.isVertical(mGravity)) {\n"
        "            setY(dragLayer.getHeight() / 2 - getMeasuredHeight() / 2);\n"
        "        }\n"
        f"        if (mBlurBackgroundHelper.isPopupBlurEnabled()) {{ // {MARKER}\n"
        "            applyPopupBlurToHierarchy();\n"
        "        }\n"
        "    }\n",
    )

    path.write_text(text, encoding="utf-8")
    print("[aurora-lunaris-popup] patched ArrowPopup.java")


def disable_voltage_launcher_overlay(source: Path) -> None:
    overlay = source / "vendor/voltage/overlay/common/packages/apps/Launcher3"
    disabled = overlay.with_name("Launcher3.voltage-plasma-disabled")
    if overlay.is_dir():
        overlay.rename(disabled)
        print(f"[aurora-lunaris-popup] disabled Voltage Launcher3 overlay -> {disabled.name}")
    elif disabled.is_dir():
        print("[aurora-lunaris-popup] Voltage Launcher3 overlay already disabled")
    else:
        print("[aurora-lunaris-popup] Voltage Launcher3 overlay absent (ok after sync)")


def patch_icon_strip_inset(launcher: Path) -> None:
    """Keep stock icon-strip layout (4 icons / gravity end). Five-icon wrap is code-only."""
    path = launcher / "res/layout/system_shortcut_icons_container.xml"
    text = path.read_text(encoding="utf-8")
    original = """<LinearLayout
    xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@+id/system_shortcuts_container"
    android:tag="@string/popup_container_iterate_children"
    android:layout_width="match_parent"
    android:layout_height="@dimen/system_shortcut_header_height"
    android:orientation="horizontal"
    android:gravity="end|center_vertical"
    android:background="@drawable/popup_background"
    android:elevation="@dimen/deep_shortcuts_elevation"/>"""
    if 'gravity="end|center_vertical"' in text and "paddingStart" not in text:
        print("[aurora-lunaris-popup] icon strip layout stock")
        return
    if original.split("android:id", 1)[0] not in text and "system_shortcuts_container" in text:
        # Restore stock gravity / drop padding if a previous inset patch is present.
        import re
        text2 = re.sub(
            r'android:gravity="center_vertical"\n'
            r'(?:\s+android:paddingStart="[^"]+"\n)?'
            r'(?:\s+android:paddingEnd="[^"]+"\n)?'
            r'(?:\s+android:clipToPadding="false"\n)?',
            'android:gravity="end|center_vertical"\n',
            text,
            count=1,
        )
        text2 = text2.replace(
            "<!-- AuroraOS: horizontal inset so stadium corners (r≈h/2) wrap the first/last icons -->\n",
            "",
        )
        text2 = text2.replace(
            "<!-- AuroraOS: horizontal inset so stadium corners (r≈h/2) wrap the first/last icons -->\n",
            "",
        )
        if text2 != text:
            path.write_text(text2, encoding="utf-8")
            print("[aurora-lunaris-popup] restored stock icon strip layout")
            return
    print("[aurora-lunaris-popup] icon strip layout unchanged")


def patch_app_popup_axion_seams(launcher: Path) -> None:
    """No-op: stay on Lunaris-AOSP sheet layout (no Axion intra-category seams)."""
    path = launcher / "src/com/android/launcher3/popup/PopupContainerWithArrow.kt"
    text = path.read_text(encoding="utf-8")
    if "fun adaptFiveIconStripBackground" in text:
        print("[aurora-lunaris-popup] WARN: leftover five-icon adapter still in tree")
        return
    print("[aurora-lunaris-popup] Lunaris sheet layout (no Axion seams)")


def patch_menu_collapse_style(launcher: Path) -> None:
    """Keep Lunaris-AOSP View popup control flow (threshold sheets / icon-strip widen)."""
    path = launcher / "src/com/android/launcher3/popup/PopupContainerWithArrow.kt"
    text = path.read_text(encoding="utf-8")
    marker = "AuroraOS: Lunaris View popup layout"

    if "import kotlin.math.max" not in text:
        text = text.replace(
            "import java.util.stream.Collectors\n",
            "import java.util.stream.Collectors\nimport kotlin.math.max\n",
            1,
        )

    # Undo Plasma force-strip populate (always addAllShortcuts) -> Lunaris stock.
    forced_populate = """        // AuroraOS: Lunaris View segmented popup — always segment via addAllShortcuts (icon strip).
        if (deepShortcutCount > 0 || systemShortcuts.isNotEmpty()) {
            addAllShortcuts(deepShortcutCount, systemShortcuts)
        }
        show()
        loadAppShortcuts(itemInfo)"""
    lunaris_populate = f"""        // {marker} (same control flow as Lunaris-AOSP Launcher3).
        if (deepShortcutCount > 0) {{
            addAllShortcuts(deepShortcutCount, systemShortcuts)
        }} else if (systemShortcuts.isNotEmpty()) {{
            addSystemShortcuts(
                systemShortcuts,
                R.layout.system_shortcut_rows_container,
                R.layout.system_shortcut,
            )
        }}
        show()
        loadAppShortcuts(itemInfo)"""
    if forced_populate in text:
        text = text.replace(forced_populate, lunaris_populate)
    elif marker not in text:
        stock = """        if (deepShortcutCount > 0) {
            addAllShortcuts(deepShortcutCount, systemShortcuts)
        } else if (systemShortcuts.isNotEmpty()) {
            addSystemShortcuts(
                systemShortcuts,
                R.layout.system_shortcut_rows_container,
                R.layout.system_shortcut,
            )
        }
        show()
        loadAppShortcuts(itemInfo)"""
        if stock in text:
            text = text.replace(stock, lunaris_populate)

    # Undo force-strip / five-icon addAllShortcuts -> Lunaris stock body.
    if "val useLunarisSegmentedPopup" in text or "fun adaptFiveIconStripBackground" in text:
        import re
        lunaris_add = """    private fun addAllShortcuts(deepShortcutCount: Int, systemShortcuts: List<SystemShortcut<*>>) {
        // AuroraOS: Lunaris-AOSP - vertical sheets when total <= threshold; else icon strip.
        if (deepShortcutCount + systemShortcuts.size <= SHORTCUT_COLLAPSE_THRESHOLD) {
            // add all system shortcuts including widgets shortcut to same container
            addSystemShortcuts(
                systemShortcuts,
                R.layout.system_shortcut_rows_container,
                R.layout.system_shortcut,
            )
            val startingHeight = ((shortcutHeight * systemShortcuts.size) + mChildContainerMargin)
            addDeepShortcuts(deepShortcutCount, startingHeight)
            return
        }

        currentHeight = shortcutHeight + mChildContainerMargin

        collapseEligibleSystemShortcutsIfOverThreshold(systemShortcuts)
        addDeepShortcuts(deepShortcutCount, currentHeight)
    }"""
        text2, n = re.subn(
            r"    private fun addAllShortcuts\(deepShortcutCount: Int, systemShortcuts: List<SystemShortcut<\*>>\) \{[\s\S]*?\n    \}\n\n    /\*\*\n     \* If the total amount of shortcuts is over threshold",
            lunaris_add
            + "\n\n    /**\n     * If the total amount of shortcuts is over threshold",
            text,
            count=1,
        )
        if n != 1:
            print("[aurora-lunaris-popup] WARN: could not rewrite addAllShortcuts")
        else:
            text = text2

    forced_width = """        addSystemShortcutsIconsOnly(collapsibleSystemShortcuts)
        containerWidth = resources.getDimensionPixelSize(R.dimen.bg_popup_item_width)
        adaptFiveIconStripBackground(systemShortcutContainer, collapsibleSystemShortcuts.size)"""
    lunaris_width = """        addSystemShortcutsIconsOnly(collapsibleSystemShortcuts)
        // May need to recalculate row width (Lunaris-AOSP)
        containerWidth =
            max(
                    containerWidth.toDouble(),
                    (collapsibleSystemShortcuts.size *
                            resources.getDimensionPixelSize(
                                R.dimen.system_shortcut_header_icon_touch_size
                            ))
                        .toDouble(),
                )
                .toInt()"""
    if forced_width in text:
        text = text.replace(forced_width, lunaris_width)
    elif "system_shortcut_header_icon_touch_size" not in text:
        stock_w = """        addSystemShortcutsIconsOnly(collapsibleSystemShortcuts)
        val nonCollapsibleSystemShortcuts ="""
        lunaris_w = """        addSystemShortcutsIconsOnly(collapsibleSystemShortcuts)
        // May need to recalculate row width (Lunaris-AOSP)
        containerWidth =
            max(
                    containerWidth.toDouble(),
                    (collapsibleSystemShortcuts.size *
                            resources.getDimensionPixelSize(
                                R.dimen.system_shortcut_header_icon_touch_size
                            ))
                        .toDouble(),
                )
                .toInt()
        val nonCollapsibleSystemShortcuts ="""
        if stock_w in text:
            text = text.replace(stock_w, lunaris_w)

    import re as _re
    text3, n3 = _re.subn(
        r"\n    /\*\*\n     \* AuroraOS: Lunaris never shows an icon strip[\s\S]*?\n    \}\n\n    fun configureForLauncher",
        "\n    fun configureForLauncher",
        text,
        count=1,
    )
    if n3:
        text = text3

    text = text.replace("import android.view.Gravity\n", "")
    text = text.replace("import android.widget.LinearLayout\n", "")

    path.write_text(text, encoding="utf-8")
    print("[aurora-lunaris-popup] Lunaris-AOSP View popup control flow")


def disable_expandable_long_press_aconfig(source: Path) -> None:
    """Voltage enables Compose expandable menu via aconfig; force DISABLED for Lunaris View."""
    path = (
        source
        / "vendor/voltage/release/aconfig/cp2a/com.android.launcher3"
        / "expandable_long_press_menu.textproto"
    )
    if not path.is_file():
        print("[aurora-lunaris-popup] expandable_long_press_menu.textproto absent (ok)")
        return
    text = path.read_text(encoding="utf-8")
    marker = "AuroraOS: Lunaris View — disable Compose expandable menu"
    if marker in text or "state: DISABLED" in text:
        print("[aurora-lunaris-popup] expandable_long_press_menu already DISABLED")
        return
    if "state: ENABLED" not in text:
        print("[aurora-lunaris-popup] expandable_long_press_menu unexpected content; skip")
        return
    path.write_text(
        text.replace("state: ENABLED", f"state: DISABLED  # {marker}", 1),
        encoding="utf-8",
    )
    print("[aurora-lunaris-popup] DISABLED expandable_long_press_menu aconfig")


def main() -> None:
    if len(sys.argv) not in (2, 3):
        raise SystemExit(
            f"usage: {sys.argv[0]} <source-tree> [--skip-voltage-overlay]"
        )
    source = Path(sys.argv[1])
    launcher = source / "packages/apps/Launcher3"
    if not launcher.is_dir():
        raise SystemExit(f"missing {launcher}")

    copy_blur_helpers(launcher)
    patch_v31_drop_target_colors(launcher)
    patch_v34_system_color_aliases(launcher)
    patch_homescreen_theme_solid_colors(launcher)
    patch_drop_target_style(launcher)
    patch_search_container_colors(launcher)
    patch_item_info_matcher_clone_user(launcher)
    disable_compose_popup(launcher)
    disable_expandable_long_press_aconfig(source)
    patch_arrow_popup(launcher)
    patch_icon_strip_inset(launcher)
    patch_menu_collapse_style(launcher)
    patch_app_popup_axion_seams(launcher)

    if len(sys.argv) == 2:
        disable_voltage_launcher_overlay(source)


if __name__ == "__main__":
    main()
