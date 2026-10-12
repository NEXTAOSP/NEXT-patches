#!/usr/bin/env python3
"""Verify landscape split-shade notification fixes are present and not regressed.

Usage:
  python3 verify_qs_shade_landscape_fix.py <SystemUI-src-root>
Exit 0 when all invariants pass; exit 1 with a summary otherwise.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: qs shade visibility fixes"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def check(name: str, ok: bool, detail: str, errors: list[str]) -> None:
    if ok:
        print(f"[qs-landscape-ok] {name}: {detail}")
    else:
        print(f"[qs-landscape-FAIL] {name}: {detail}")
        errors.append(f"{name}: {detail}")


def verify_systemui(root: Path) -> list[str]:
    errors: list[str] = []

    nssl = root / "src/com/android/systemui/shade/NotificationsQSContainerController.kt"
    qsc = root / "src/com/android/systemui/shade/QuickSettingsControllerImpl.java"
    npvc = root / "src/com/android/systemui/shade/NotificationPanelViewController.java"
    qs_vm = (
        root
        / "src/com/android/systemui/qs/composefragment/viewmodel/QSFragmentComposeViewModel.kt"
    )
    snc_vm = (
        root
        / "src/com/android/systemui/statusbar/notification/stack/ui/viewmodel/"
        "SharedNotificationContainerViewModel.kt"
    )
    bools = root / "res/values/bools.xml"

    for path in (nssl, qsc, npvc, qs_vm, snc_vm, bools):
        if not path.is_file():
            check(path.name, False, f"missing file {path}", errors)
            return errors

    nssl_text = read(nssl)
    check(
        "NSSL constraints",
        f"{MARKER}: NSSL constraints" in nssl_text
        and "setNotificationsConstraints(constraintSet)" in nssl_text,
        "setNotificationsConstraints wired in updateConstraints",
        errors,
    )
    check(
        "NSSL topMargin",
        "setMargin(nsslId, TOP, topMargin)" in nssl_text
        and "if (splitShadeEnabled) 0 else topMargin" not in nssl_text,
        "split shade keeps topMargin aligned with QS (not 0)",
        errors,
    )

    qsc_text = read(qsc)
    check(
        "scrim top",
        "setNotificationsBounds(left, top, right, notificationsScrimBottom)" in qsc_text
        and "top - radius" not in qsc_text
        and "split_shade_notifications_scrim_top_inset" not in qsc_text,
        "scrim top stays at `top`",
        errors,
    )
    check(
        "left clip",
        "mQsFrame.getRight()" in qsc_text,
        "split shade left clip at QS edge",
        errors,
    )
    check(
        "nubia rounded corners",
        "mNubiaSplitShadeRoundedCorners" in qsc_text
        and "mSplitShadeEnabled && mNubiaSplitShadeRoundedCorners" in qsc_text,
        "Nubia-only bottom radius hook present",
        errors,
    )
    check(
        "nssl clip top",
        "nsslTop = radius" not in qsc_text,
        "no nsslTop=radius card override",
        errors,
    )

    npvc_text = read(npvc)
    check(
        "split shade full width",
        "if (mSplitShadeEnabled)" in npvc_text
        and "isFullWidth = false" in npvc_text,
        "setIsFullWidth forced false in split shade",
        errors,
    )
    check(
        "NSSL top padding sync",
        f"{MARKER}: sync NSSL top padding" in npvc_text,
        "requestScrollerTopPaddingUpdate syncs NSSL padding",
        errors,
    )

    qs_text = read(qs_vm)
    check(
        "compose QS visibility",
        "anyShadeExpanded && isQsVisible" in qs_text,
        "Compose QS uses anyShadeExpanded",
        errors,
    )

    snc_text = read(snc_vm)
    check(
        "topPosition combine",
        f"{MARKER}: topPosition combine" in snc_text
        or "Triple(top, isInTransitionToAnyState, qsExpansion)" in snc_text,
        "SharedNotificationContainer topPosition uses combine",
        errors,
    )

    bools_text = read(bools)
    check(
        "default nubia bool",
        'name="config_nubia_split_shade_notification_rounded_corners">false<' in bools_text,
        "default overlay bool is false",
        errors,
    )

    return errors


def verify_patch_script(patch_py: Path) -> list[str]:
    errors: list[str] = []
    if not patch_py.is_file():
        check("patch script", False, f"missing {patch_py}", errors)
        return errors

    text = read(patch_py)
    check(
        "restore topMargin patch",
        "patch_notifications_qs_container_nssl_top_margin_restore" in text,
        "topMargin restore helper present",
        errors,
    )
    check(
        "forbidden topMargin=0 patch",
        "patch_notifications_qs_container_split_shade_top_margin(" not in text,
        "broken split-shade topMargin=0 patch not in script",
        errors,
    )
    check(
        "forbidden rounded_corners in main",
        "patch_qsc_split_shade_rounded_corners(" not in text.split("def main")[1],
        "patch_qsc_split_shade_rounded_corners not called from main()",
        errors,
    )
    return errors


def verify_cerro_overlay(cerro_bools: Path) -> list[str]:
    errors: list[str] = []
    if not cerro_bools.is_file():
        check("cerro overlay", False, f"missing {cerro_bools}", errors)
        return errors
    text = read(cerro_bools)
    check(
        "cerro nubia bool",
        'name="config_nubia_split_shade_notification_rounded_corners">true<' in text,
        "cerro overlay enables rounded corners",
        errors,
    )
    return errors


def main() -> None:
    if len(sys.argv) not in (2, 3):
        raise SystemExit(
            f"usage: {sys.argv[0]} <SystemUI-src-root> [repo-root-for-overlay]"
        )

    root = Path(sys.argv[1])
    repo = Path(sys.argv[2]) if len(sys.argv) == 3 else root.parents[4]

    errors: list[str] = []
    errors.extend(verify_systemui(root))
    errors.extend(
        verify_patch_script(
            repo / "vendor/auroraos/systemui/patches/qs_shade_visibility_fixes.py"
        )
    )
    errors.extend(
        verify_cerro_overlay(
            repo
            / "devices/nubia/cerro/overlay/SystemUIResCerro/res/values/bools.xml"
        )
    )

    if errors:
        print(f"\n[qs-landscape-verify] FAILED ({len(errors)} issue(s))")
        for err in errors:
            print(f"  - {err}")
        raise SystemExit(1)

    print("\n[qs-landscape-verify] all invariants OK")


if __name__ == "__main__":
    main()
