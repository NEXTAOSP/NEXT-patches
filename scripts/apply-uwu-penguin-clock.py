#!/usr/bin/env python3
"""Install the PenguinOS A17 clock-style library into SystemUI.

This replaces the planned Axion A16 AxClock port with the ready-made A17 implementation:
ClockStyle + TallStack + KeyguardClockStyleSection + 94 clock layouts and their fonts/drawables.
The clock picker itself is intentionally left to the Prism/Settings layer.
"""
from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "source"
SYSTEMUI = SOURCE / "frameworks/base/packages/SystemUI"
TRUTH = ROOT / "vendor/auroraos/penguin-lockscreen"


def copy_tree():
    clocks = SYSTEMUI / "src/com/android/systemui/clocks"
    clocks.mkdir(parents=True, exist_ok=True)
    for pattern in ("*.kt", "*.java"):
        for file in (TRUTH / "systemui/clocks").glob(pattern):
            shutil.copy2(file, clocks / file.name)
    if (TRUTH / "systemui/media/MediaSessionManager.kt").exists():
        media = SYSTEMUI / "src/com/android/systemui/media"
        media.mkdir(parents=True, exist_ok=True)
        shutil.copy2(TRUTH / "systemui/media/MediaSessionManager.kt", media / "MediaSessionManager.kt")
    weather = SYSTEMUI / "src/com/android/systemui/weather"
    weather.mkdir(parents=True, exist_ok=True)
    shutil.copy2(TRUTH / "systemui/weather/WeatherViews.kt", weather / "WeatherViews.kt")
    if (TRUTH / "systemui/util/WeakListenerManager.kt").exists():
        util = SYSTEMUI / "src/com/android/systemui/util"
        util.mkdir(parents=True, exist_ok=True)
        shutil.copy2(TRUTH / "systemui/util/WeakListenerManager.kt", util / "WeakListenerManager.kt")
    sections = SYSTEMUI / "src/com/android/systemui/keyguard/ui/view/layout/sections"
    sections.mkdir(parents=True, exist_ok=True)
    shutil.copy2(
        TRUTH / "systemui/keyguard/ui/view/layout/sections/KeyguardClockStyleSection.kt",
        sections / "KeyguardClockStyleSection.kt",
    )
    target = SYSTEMUI / "res-keyguard-clock"
    if target.exists():
        shutil.rmtree(target)
    shutil.copytree(TRUTH / "res-keyguard-clock", target)


def patch_android_bp():
    path = SYSTEMUI / "Android.bp"
    text = path.read_text()
    if '"res-keyguard-clock"' in text:
        return
    text = text.replace(
        '        "res-keyguard",\n        "res",\n',
        '        "res-keyguard",\n        "res-keyguard-clock",\n        "res",\n',
        1,
    )
    path.write_text(text)


def patch_blueprint(path, split: bool):
    text = path.read_text()
    if "KeyguardClockStyleSection" in text:
        return
    text = text.replace(
        "import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardSliceViewSection\n",
        "import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardClockStyleSection\n"
        "import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardSliceViewSection\n",
    )
    text = text.replace(
        "    keyguardSliceViewSection: KeyguardSliceViewSection,\n",
        "    keyguardSliceViewSection: KeyguardSliceViewSection,\n"
        "    keyguardClockStyleSection: KeyguardClockStyleSection,\n",
    )
    text = text.replace(
        "            keyguardSliceViewSection,\n",
        "            keyguardSliceViewSection,\n"
        "            keyguardClockStyleSection,\n",
    )
    path.write_text(text)


copy_tree()
patch_android_bp()
scene = SYSTEMUI / "compose/features/src/com/android/systemui/keyguard/ui/composable/elements/ClockRegionElementProvider.kt"
if "PrismClockStyle" not in scene.read_text():
    import subprocess
    subprocess.run(
        ["git", "-C", str(SOURCE / "frameworks/base"), "apply",
         str(ROOT / "patches/uwu/penguin-clock/scene-clock-host.patch")],
        check=True,
    )
patch_blueprint(SYSTEMUI / "src/com/android/systemui/keyguard/ui/view/layout/blueprints/DefaultKeyguardBlueprint.kt", False)
patch_blueprint(SYSTEMUI / "src/com/android/systemui/keyguard/ui/view/layout/blueprints/SplitShadeKeyguardBlueprint.kt", True)
print("Penguin A17 clock style library installed")
