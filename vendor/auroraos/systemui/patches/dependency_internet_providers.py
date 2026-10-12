#!/usr/bin/env python3
"""Register InternetDialogManager + AccessPointController in Dependency.java.

MARKER: AuroraOS: Infinity QS network tile dependencies
HyperOS / OxygenOS Infinity connectivity capsules call Dependency.get() for these.
"""
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
marker = "// AuroraOS: Infinity QS network tile dependencies"
if marker in text:
    print(f"[plasma] {path.name} already has network dependency providers")
    sys.exit(0)

imports = [
    "import com.android.systemui.qs.tiles.dialog.InternetDialogManager;\n",
    "import com.android.systemui.statusbar.connectivity.AccessPointController;\n",
]
for imp in imports:
    if imp.strip() not in text:
        anchor = "import com.android.systemui.statusbar.CommandQueue;\n"
        if anchor not in text:
            sys.exit(f"{path.name}: import anchor not found for {imp.strip()}")
        text = text.replace(anchor, anchor + imp, 1)

inject_block = (
    "    @Inject Lazy<AccessPointController> mAccessPointController;\n"
    "    @Inject Lazy<InternetDialogManager> mInternetDialogManager;\n"
)
inject_anchor = (
    "    @Inject Lazy<SysUIStateDisplaysInteractor> mSysUIStateDisplaysInteractor;\n"
)
if inject_anchor not in text:
    sys.exit(f"{path.name}: inject anchor not found")
text = text.replace(inject_anchor, inject_anchor + inject_block, 1)

provider_anchor = (
    "        mProviders.put(\n"
    "                StatusBarWindowControllerStore.class, mStatusBarWindowControllerStoreLazy::get);\n"
)
if provider_anchor not in text:
    sys.exit(f"{path.name}: provider anchor not found")
provider_block = (
    f"        {marker}\n"
    "        mProviders.put(AccessPointController.class, mAccessPointController::get);\n"
    "        mProviders.put(InternetDialogManager.class, mInternetDialogManager::get);\n"
)
text = text.replace(provider_anchor, provider_anchor + provider_block, 1)

path.write_text(text, encoding="utf-8")
print(f"[plasma] patched {path.name} (InternetDialogManager providers)")
