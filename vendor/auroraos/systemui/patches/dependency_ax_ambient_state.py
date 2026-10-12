#!/usr/bin/env python3
"""Register AxAmbientStateEx in Dependency.java for AxOS notification shade hooks."""
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
marker = "// AuroraOS: AxAmbientStateEx dependency"
if marker in text or "mAxAmbientStateExLazy" in text:
    print(f"[plasma] {path.name} already has AxAmbientStateEx provider")
    sys.exit(0)

imp = "import com.android.systemui.statusbar.notification.stack.AxAmbientStateEx;\n"
if "AxAmbientStateEx" not in text:
    anchor = "import com.android.systemui.statusbar.notification.stack.AmbientState;\n"
    if anchor not in text:
        sys.exit(f"{path.name}: AmbientState import anchor not found")
    text = text.replace(anchor, anchor + imp, 1)

inject = "    @Inject Lazy<AxAmbientStateEx> mAxAmbientStateExLazy;\n"
anchor = "    @Inject Lazy<AmbientState> mAmbientStateLazy;\n"
if anchor not in text:
    sys.exit(f"{path.name}: AmbientState inject anchor not found")
text = text.replace(anchor, anchor + inject, 1)

provider = f"""        {marker}
        mProviders.put(AxAmbientStateEx.class, mAxAmbientStateExLazy::get);
"""
anchor = "        mProviders.put(AmbientState.class, mAmbientStateLazy::get);\n"
if anchor not in text:
    sys.exit(f"{path.name}: AmbientState provider anchor not found")
text = text.replace(anchor, anchor + provider, 1)

path.write_text(text, encoding="utf-8")
print(f"[plasma] patched {path.name} (AxAmbientStateEx provider)")
