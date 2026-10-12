#!/usr/bin/env python3
"""AuroraOS: Axion geometry + Lunaris frosted glass for workspace long-press.

Axion OptionsPopupView (reference: vendor/.../axion-tree/.../OptionsPopupView.java):
  - show() inflates items as direct children (not PopupContainer sheet)
  - assignMarginsAndBackgrounds(viewGroup, mColors[0]) then 2dp bottomMargin
    → ArrowPopup paints top/middle/bottom = ONE segmented pill with thin seams
  - Do NOT force single_item_primary (separate capsules)
  - KEEP Lunaris per-row blur + 60% surface tint (frosted glass on each segment)

App icon long-press stays Lunaris (icon strip + segments) via apply_*_lunaris_popup.py.

Idempotent. MARKER: AuroraOS: Axion workspace options popup
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: Axion workspace options popup"

SHOW_OLD = """\
    public void showDefaultOptions(float x, float y) {
        Rect pos = new Rect();
        pos.offsetTo((int) x, (int) y);
        pos.inset(-20, -20);
        PopupContainer.Companion.showForMenuItems(
                this,
                getRootView(),
                WorkspaceLongPressOptions.getAll(this),
                pos
        );
    }
"""

SHOW_NEW = f"""\
    public void showDefaultOptions(float x, float y) {{
        // {MARKER}: OptionsPopupView path (Axion segmented pill, not PopupContainer sheet)
        OptionsPopupView.show(
                this,
                getPopupTarget(x, y),
                WorkspaceLongPressOptions.getAllAsOptionItems(this),
                false /* shouldAddArrow */);
    }}
"""

OPTIONS_AXION = f"""\
    @Override
    public void assignMarginsAndBackgrounds(ViewGroup viewGroup) {{
        // {MARKER}: same color + top/middle/bottom + 2dp seam
        assignMarginsAndBackgrounds(viewGroup, mColors[0]);
        // last shortcut doesn't need bottom margin
        final int count = viewGroup.getChildCount() - 1;
        for (int i = 0; i < count; i++) {{
            // These are shortcuts and not shortcut containers, but they still need bottom margin
            MarginLayoutParams mlp = (MarginLayoutParams) viewGroup.getChildAt(i).getLayoutParams();
            mlp.bottomMargin = mChildContainerMargin;
        }}
    }}
"""

# Any public+protected assignMargins pair (stock or wrong capsule)
OPTIONS_ANY_RE = re.compile(
    r"    @Override\n"
    r"    public void assignMarginsAndBackgrounds\(ViewGroup viewGroup\) \{.*?\n"
    r"    \}\n"
    r"(?:\n    @Override\n"
    r"    protected void assignMarginsAndBackgrounds\(ViewGroup viewGroup, int backgroundColor\) \{.*?\n"
    r"    \}\n)?",
    re.DOTALL,
)

BLUR_ENABLED = """\
    private void applyPopupBlurToHierarchy() { // PlasmaOS: Lunaris popup blur
        applyPopupBlurToHierarchy(this, null);
    }
"""

def ensure_import(text: str, import_line: str) -> str:
    if import_line in text:
        return text
    m = re.search(r"(import com\.android\.launcher3\.popup\.WorkspaceLongPressOptions;\n)", text)
    if m:
        return text[: m.end()] + import_line + "\n" + text[m.end() :]
    m = re.search(r"(import com\.android\.launcher3\.views\.[^;]+;\n)", text)
    if m:
        return text[: m.end()] + import_line + "\n" + text[m.end() :]
    raise SystemExit("could not find import anchor for OptionsPopupView")


def patch_launcher(launcher: Path) -> bool:
    path = launcher / "src/com/android/launcher3/Launcher.java"
    text = path.read_text(encoding="utf-8")
    if "getAllAsOptionItems" in text and "OptionsPopupView.show" in text:
        print("[axion-workspace-popup] Launcher.java already uses OptionsPopupView")
        return False
    if SHOW_OLD not in text:
        raise SystemExit(f"showDefaultOptions block not found in {path}")
    text = text.replace(SHOW_OLD, SHOW_NEW, 1)
    text = ensure_import(text, "import com.android.launcher3.views.OptionsPopupView;")
    path.write_text(text, encoding="utf-8")
    print("[axion-workspace-popup] patched Launcher.java")
    return True


def patch_options_popup(launcher: Path) -> bool:
    path = launcher / "src/com/android/launcher3/views/OptionsPopupView.java"
    text = path.read_text(encoding="utf-8")
    if "same color + top/middle/bottom + 2dp seam" in text and "single_item_primary" not in text:
        print("[axion-workspace-popup] OptionsPopupView already Axion-faithful")
        return False
    text2, n = OPTIONS_ANY_RE.subn(OPTIONS_AXION, text, count=1)
    if n == 0:
        raise SystemExit(f"assignMarginsAndBackgrounds block not found in {path}")
    path.write_text(text2, encoding="utf-8")
    print("[axion-workspace-popup] OptionsPopupView → Axion assignMargins (top/middle/bottom)")
    return True


def restore_popup_margin(launcher: Path) -> bool:
    path = launcher / "res/values/dimens.xml"
    text = path.read_text(encoding="utf-8")
    target = f'<dimen name="popup_margin">2dp</dimen> <!-- {MARKER}: Axion seam -->'
    if target in text:
        print("[axion-workspace-popup] popup_margin already 2dp")
        return False
    for old in (
        f'<dimen name="popup_margin">6dp</dimen> <!-- {MARKER} -->',
        f'<dimen name="popup_margin">6dp</dimen> <!-- AuroraOS: Axion workspace options popup -->',
        '<dimen name="popup_margin">6dp</dimen>',
        '<dimen name="popup_margin">2dp</dimen>',
    ):
        if old in text:
            path.write_text(text.replace(old, target, 1), encoding="utf-8")
            print(f"[axion-workspace-popup] popup_margin → 2dp Axion seam")
            return True
    print("[axion-workspace-popup] WARN: popup_margin not found")
    return False


SET_CHILD_COLOR_SOLID = f"""\
    protected void setChildColor(Drawable bg, int color, AnimatorSet animatorSetOut) {{
        // {MARKER}: keep solid colors (no 60% blur surface tint)
        if (!isOfType(TYPE_OPTIONS_POPUP)) {{
            color = mBlurBackgroundHelper.getPopupBlurSurfaceColor(color); // PlasmaOS: Lunaris popup blur
        }}
        Drawable surface = getPopupSurfaceDrawable(bg);
"""

SET_CHILD_COLOR_BLUR = """\
    protected void setChildColor(Drawable bg, int color, AnimatorSet animatorSetOut) {
        color = mBlurBackgroundHelper.getPopupBlurSurfaceColor(color); // PlasmaOS: Lunaris popup blur
        Drawable surface = getPopupSurfaceDrawable(bg);
"""

BLUR_SKIP_BODY = f"""\
    private void applyPopupBlurToHierarchy() {{ // PlasmaOS: Lunaris popup blur
        // {MARKER}: solid segmented pill — do not blur each row
        if (isOfType(TYPE_OPTIONS_POPUP)) {{
            return;
        }}
        applyPopupBlurToHierarchy(this, null);
    }}
"""


def patch_restore_options_blur(launcher: Path) -> bool:
    """Re-enable Lunaris frosted glass on Axion-segmented workspace options."""
    path = launcher / "src/com/android/launcher3/popup/ArrowPopup.java"
    text = path.read_text(encoding="utf-8")
    changed = False

    if "solid segmented pill — do not blur each row" in text:
        text = text.replace(BLUR_SKIP_BODY, BLUR_ENABLED, 1)
        # Also match AuroraOS comment variant if PlasmaOS body differed
        if "solid segmented pill — do not blur each row" in text:
            text = re.sub(
                r"    private void applyPopupBlurToHierarchy\(\) \{ // (?:PlasmaOS|AuroraOS): Lunaris popup blur\n"
                r"        // [^\n]*solid segmented pill[^\n]*\n"
                r"        if \(isOfType\(TYPE_OPTIONS_POPUP\)\) \{\n"
                r"            return;\n"
                r"        \}\n"
                r"        applyPopupBlurToHierarchy\(this, null\);\n"
                r"    \}\n",
                BLUR_ENABLED,
                text,
                count=1,
            )
        changed = True
        print("[axion-workspace-popup] restored Lunaris blur for TYPE_OPTIONS_POPUP")
    elif BLUR_ENABLED.strip() in text or (
        "applyPopupBlurToHierarchy(this, null);" in text
        and "solid segmented pill" not in text
    ):
        print("[axion-workspace-popup] Lunaris blur already enabled for options")
    else:
        raise SystemExit(f"cannot restore options blur in {path}")

    if "keep solid colors (no 60% blur surface tint)" in text:
        if SET_CHILD_COLOR_SOLID in text:
            text = text.replace(SET_CHILD_COLOR_SOLID, SET_CHILD_COLOR_BLUR, 1)
        else:
            text = re.sub(
                r"    protected void setChildColor\(Drawable bg, int color, AnimatorSet animatorSetOut\) \{\n"
                r"        // [^\n]*keep solid colors[^\n]*\n"
                r"        if \(!isOfType\(TYPE_OPTIONS_POPUP\)\) \{\n"
                r"            color = mBlurBackgroundHelper\.getPopupBlurSurfaceColor\(color\);[^\n]*\n"
                r"        \}\n"
                r"        Drawable surface = getPopupSurfaceDrawable\(bg\);\n",
                SET_CHILD_COLOR_BLUR,
                text,
                count=1,
            )
        changed = True
        print("[axion-workspace-popup] restored blur surface tint for TYPE_OPTIONS_POPUP")
    else:
        print("[axion-workspace-popup] blur surface tint already on")

    if changed:
        path.write_text(text, encoding="utf-8")
    return changed


def main(argv: list[str]) -> int:
    if len(argv) < 2:
        print(f"usage: {argv[0]} <SOURCE_DIR|Launcher3 path>", file=sys.stderr)
        return 2
    root = Path(argv[1]).resolve()
    launcher = root / "packages/apps/Launcher3" if (root / "packages/apps/Launcher3").is_dir() else root
    if not (launcher / "src/com/android/launcher3/Launcher.java").is_file():
        print(f"error: Launcher3 not found under {root}", file=sys.stderr)
        return 1
    changed = False
    changed |= patch_launcher(launcher)
    changed |= patch_options_popup(launcher)
    changed |= restore_popup_margin(launcher)
    changed |= patch_restore_options_blur(launcher)
    print(f"[axion-workspace-popup] {'updated' if changed else 'noop'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
