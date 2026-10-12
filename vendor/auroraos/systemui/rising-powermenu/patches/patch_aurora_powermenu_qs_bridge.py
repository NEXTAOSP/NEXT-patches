#!/usr/bin/env python3
"""AuroraOS: inject PlasmaPowerMenuQsBridge into compose power menu wiring."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: rising compose qs bridge"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        # Compose patch may have moved mRestartItems in; keep qsBridge last.
        updated = text
        mid = """                mRestartItems,
                mQsBridge, // AuroraOS: rising compose qs bridge
                action -> {"""
        plain = """                mRestartItems,
                action -> {"""
        if mid in updated:
            updated = updated.replace(mid, plain, 1)
            closing = "                mBlurUtils);"
            closing_qs = f"                mBlurUtils,\n                mQsBridge); // {MARKER}"
            if closing_qs not in updated:
                updated = updated.replace(closing, closing_qs, 1)
        if updated != text:
            path.write_text(updated, encoding="utf-8")
            print(f"[rising-qs-bridge] upgraded qsBridge last-arg {path}")
        else:
            print(f"[rising-qs-bridge] already patched {path}")
        return

    import_anchor = "import com.android.systemui.globalactions.compose.GlobalActionsComposeDialog;"
    if import_anchor not in text:
        print("[rising-qs-bridge] skip: compose import missing")
        return
    text = text.replace(
        import_anchor,
        import_anchor
        + "\nimport com.android.systemui.globalactions.PlasmaPowerMenuQsBridge;",
        1,
    )

    field_anchor = "    private final BlurUtils mBlurUtils;"
    if field_anchor not in text:
        print("[rising-qs-bridge] skip: BlurUtils field missing (run compose dialoglite patch first)")
        return
    text = text.replace(
        field_anchor,
        field_anchor
        + f"\n    @NonNull\n    private final PlasmaPowerMenuQsBridge mQsBridge;",
        1,
    )

    ctor_anchor = "            @NonNull BlurUtils blurUtils,\n            @NonNull ActionsDialogLiteDelegate.Factory delegateFactory) {"
    if ctor_anchor not in text:
        print("[rising-qs-bridge] skip: constructor anchor missing")
        return
    text = text.replace(
        ctor_anchor,
        "            @NonNull BlurUtils blurUtils,\n"
        "            @NonNull PlasmaPowerMenuQsBridge qsBridge,\n"
        "            @NonNull ActionsDialogLiteDelegate.Factory delegateFactory) {",
        1,
    )

    assign_anchor = "        mBlurUtils = blurUtils;\n        mDelegateFactory = delegateFactory;"
    if assign_anchor not in text:
        print("[rising-qs-bridge] skip: blur assign missing")
        return
    text = text.replace(
        assign_anchor,
        "        mBlurUtils = blurUtils;\n        mQsBridge = qsBridge;\n        mDelegateFactory = delegateFactory;",
        1,
    )

    closing = """                mBlurUtils);"""
    if closing not in text:
        print("[rising-qs-bridge] skip: Compose dialog mBlurUtils closing missing")
        return
    text = text.replace(
        closing,
        f"""                mBlurUtils,
                mQsBridge); // {MARKER}""",
        1,
    )

    path.write_text(text, encoding="utf-8")
    print(f"[rising-qs-bridge] patched {path}")


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: patch_aurora_powermenu_qs_bridge.py <GlobalActionsDialogLite.java>")
        return 1
    patch(Path(sys.argv[1]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
