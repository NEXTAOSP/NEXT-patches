#!/usr/bin/env python3
"""InfinityX QQ/TIM StrictMode receiver-leak compat (AppCompatUtils)."""
import sys
from pathlib import Path

MARKER = "// PlasmaOS: InfinityX QQ StrictMode receiver-leak compat"
IMPORT = "import com.android.internal.util.infinity.AppCompatUtils;"


def main() -> None:
    path = Path(sys.argv[1])
    text = path.read_text(encoding="utf-8")

    if IMPORT not in text:
        anchor = "import android.app.ActivityThread;\n"
        if anchor not in text:
            sys.exit(f"{path.name}: ActivityThread import anchor not found")
        text = text.replace(anchor, anchor + IMPORT + "\n", 1)

    if MARKER in text:
        print(f"[plasma] {path.name}: QQ StrictMode compat already applied")
        path.write_text(text, encoding="utf-8")
        return

    old_vm = """    public static void onVmPolicyViolation(Violation originStack) {
        boolean forceDeath = originStack instanceof IntentReceiverLeakedViolation 
            || originStack instanceof ServiceConnectionLeakedViolation;
        onVmPolicyViolation(originStack, forceDeath);
    }"""
    new_vm = f"""    public static void onVmPolicyViolation(Violation originStack) {{
        boolean forceDeath = originStack instanceof IntentReceiverLeakedViolation
            || originStack instanceof ServiceConnectionLeakedViolation;
        {MARKER}
        if (AppCompatUtils.shouldRelaxStrictModeLeaks()
                && originStack instanceof IntentReceiverLeakedViolation) {{
            forceDeath = false;
        }}
        onVmPolicyViolation(originStack, forceDeath);
    }}"""
    if old_vm not in text:
        sys.exit(f"{path.name}: onVmPolicyViolation(Violation) anchor not found")
    text = text.replace(old_vm, new_vm, 1)

    old_penalty = """        final boolean penaltyDeath = ((vmPolicy.mask & PENALTY_DEATH) != 0) || forceDeath;"""
    new_penalty = f"""        final boolean penaltyDeath;
        if (AppCompatUtils.shouldRelaxStrictModeLeaks()
                && violation instanceof IntentReceiverLeakedViolation) {{
            {MARKER}
            penaltyDeath = false;
        }} else {{
            penaltyDeath = ((vmPolicy.mask & PENALTY_DEATH) != 0) || forceDeath;
        }}"""
    if old_penalty not in text:
        sys.exit(f"{path.name}: penaltyDeath anchor not found")
    text = text.replace(old_penalty, new_penalty, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[plasma] patched {path.name} (QQ StrictMode receiver-leak compat)")


if __name__ == "__main__":
    main()
