#!/usr/bin/env python3
"""Revert qs_shade_visibility_fixes.py effects applied in the 2026-09-28 blank-tile chat."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: qs shade visibility fixes"


def read(p: Path) -> str:
    return p.read_text(encoding="utf-8")


def write(p: Path, text: str) -> None:
    p.write_text(text, encoding="utf-8")
    print(f"[unapply] wrote {p}")


def revert_view_model(path: Path) -> None:
    if not path.is_file():
        return
    text = read(path)
    changed = False
    if "import com.android.systemui.shade.domain.interactor.ShadeInteractor\n" in text:
        text = text.replace(
            "import com.android.systemui.shade.domain.interactor.ShadeInteractor\n", ""
        )
        changed = True
    if "    shadeInteractor: ShadeInteractor,\n" in text:
        text = text.replace("    shadeInteractor: ShadeInteractor,\n", "")
        changed = True
    if "get() = anyShadeExpanded && isQsVisible" in text:
        text = text.replace(
            "get() = anyShadeExpanded && isQsVisible",
            "get() = isPanelExpanded && isQsVisible",
        )
        changed = True
    block = (
        f"    // {MARKER}: use shadeInteractor.isAnyExpanded for Compose QS visibility\n"
        "    private val anyShadeExpanded by\n"
        "        hydrator.hydratedStateOf(\n"
        '            traceName = "anyShadeExpanded",\n'
        "            source = shadeInteractor.isAnyExpanded,\n"
        "        )\n\n"
    )
    if block in text:
        text = text.replace(block, "")
        changed = True
    if '                println("anyShadeExpanded", anyShadeExpanded)\n' in text:
        text = text.replace(
            '                println("anyShadeExpanded", anyShadeExpanded)\n', ""
        )
        changed = True
    if changed:
        write(path, text)
    else:
        print(f"[unapply] skip {path.name} (no VM markers)")


def revert_shared_notification_vm(path: Path) -> None:
    if not path.is_file():
        return
    text = read(path)
    old = (
        f"                // {MARKER}: topPosition combine\n"
        "                combine(\n"
        "                    interactor.topPosition,\n"
        "                    keyguardTransitionInteractor.isInTransition,\n"
        "                    shadeInteractor.qsExpansion,\n"
        "                ) { top, isInTransitionToAnyState, qsExpansion ->\n"
        "                    Triple(top, isInTransitionToAnyState, qsExpansion)\n"
        "                },"
    )
    new = (
        "                interactor.topPosition\n"
        "                    .sampleCombine(\n"
        "                        keyguardTransitionInteractor.isInTransition,\n"
        "                        shadeInteractor.qsExpansion,\n"
        "                    )\n"
        "                    .onStart { emit(Triple(0f, false, 0f)) },"
    )
    if old not in text:
        print(f"[unapply] skip {path.name} (combine block missing)")
        return
    write(path, text.replace(old, new, 1))


def revert_npvc(path: Path) -> None:
    if not path.is_file():
        return
    text = read(path)
    changed = False
    pad = (
        f"            // {MARKER}: sync NSSL top padding\n"
        "            mNotificationStackScrollLayoutController.updateTopPadding(\n"
        "                    padding, mIsExpandingOrCollapsing);\n"
    )
    if pad in text:
        text = text.replace(pad, "")
        changed = True
    full = (
        f"        // {MARKER}: split shade is never full width\n"
        "        if (mSplitShadeEnabled) {\n"
        "            isFullWidth = false;\n"
        "        }\n"
    )
    if full in text:
        text = text.replace(full, "")
        changed = True
    if changed:
        write(path, text)
    else:
        print(f"[unapply] skip {path.name} (no NPVC markers)")


def revert_nssl_constraints(path: Path) -> None:
    if not path.is_file():
        return
    text = read(path)
    changed = False
    if "        setNotificationsConstraints(constraintSet)\n" in text:
        text = text.replace("        setNotificationsConstraints(constraintSet)\n", "")
        changed = True
    # Remove method block
    start = text.find(f"    // {MARKER}: NSSL constraints\n")
    if start < 0:
        start = text.find("    private fun setNotificationsConstraints(constraintSet: ConstraintSet) {")
    if start >= 0:
        end = text.find("\n    private fun ensureAllViewsHaveIds", start)
        if end > start:
            text = text[:start] + text[end + 1 :]  # keep leading newline of ensure
            changed = True
    if "import androidx.constraintlayout.widget.ConstraintSet.BOTTOM\n" in text:
        # only used by setNotificationsConstraints
        if "ConstraintSet.BOTTOM" not in text.replace(
            "import androidx.constraintlayout.widget.ConstraintSet.BOTTOM\n", ""
        ):
            text = text.replace(
                "import androidx.constraintlayout.widget.ConstraintSet.BOTTOM\n", ""
            )
            changed = True
    if changed:
        write(path, text)
    else:
        print(f"[unapply] skip {path.name} (no NSSL constraint markers)")


def revert_ax_mixed_grid(path: Path) -> None:
    if not path.is_file():
        return
    text = read(path)
    old = (
        "                    // AuroraOS: don't drive entrance from QQS squish alone (goes 0 when QS open)\n"
        "                    entranceProgress = {\n"
        "                        maxOf(\n"
        "                            viewModel.quickQuickSettingsViewModel.squishinessViewModel.squishiness.value,\n"
        "                            viewModel.expansionState.progress,\n"
        "                        )\n"
        "                    },"
    )
    new = (
        "                    entranceProgress = {\n"
        "                        viewModel.quickQuickSettingsViewModel.squishinessViewModel.squishiness.value\n"
        "                    },"
    )
    if old not in text:
        print(f"[unapply] skip {path.name} (entrance block missing)")
        return
    write(path, text.replace(old, new, 1))


def revert_bools(path: Path) -> None:
    if not path.is_file():
        return
    text = read(path)
    old = (
        "    <!-- Split-shade notification panel rounded-corner tweaks (Nubia overlay sets true). -->\n"
        '    <bool name="config_nubia_split_shade_notification_rounded_corners">false</bool>\n'
    )
    if old not in text:
        print(f"[unapply] skip {path.name} (nubia bool missing)")
        return
    write(path, text.replace(old, ""))


def main() -> None:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
    sysui = root / "source/frameworks/base/packages/SystemUI"
    vendor = root / "vendor/auroraos/systemui/frameworks/base/packages/SystemUI"
    alpha = root / "vendor/auroraos/alphadroid/frameworks/base/packages/SystemUI"

    for base in (sysui, vendor):
        revert_view_model(
            base
            / "src/com/android/systemui/qs/composefragment/viewmodel/QSFragmentComposeViewModel.kt"
        )
        revert_shared_notification_vm(
            base
            / "src/com/android/systemui/statusbar/notification/stack/ui/viewmodel/"
            "SharedNotificationContainerViewModel.kt"
        )
        revert_npvc(
            base / "src/com/android/systemui/shade/NotificationPanelViewController.java"
        )
        revert_nssl_constraints(
            base / "src/com/android/systemui/shade/NotificationsQSContainerController.kt"
        )

    revert_ax_mixed_grid(
        sysui / "src/com/android/systemui/qs/ax/ui/compose/AxQsMixedGrid.kt"
    )
    revert_ax_mixed_grid(
        alpha / "src/com/android/systemui/qs/ax/ui/compose/AxQsMixedGrid.kt"
    )
    revert_bools(sysui / "res/values/bools.xml")
    print("[unapply] done")


if __name__ == "__main__":
    main()
