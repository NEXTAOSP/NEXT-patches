#!/usr/bin/env python3
"""Sync AviumUI SystemUI sources/resources and patch integration points."""
from __future__ import annotations

import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SNIPPETS = ROOT / "snippets" / "systemui"
AVIUM_UI = ROOT.parents[1] / "aviumui"
AURORA_ORG = ROOT / "systemui" / "src" / "org" / "avium"
AURORA_BLUEPRINTS = ROOT / "systemui" / "blueprints"
SUI_ROOT = "frameworks/base/packages/SystemUI"
MARKER = "AuroraOS: AviumUI"


def sui_path(source: Path, *parts: str) -> Path:
    """Resolve a SystemUI file under src/ or application/src/ (Voltage layout)."""
    rel = Path(*parts)
    for prefix in ("src", "application/src"):
        candidate = source / SUI_ROOT / prefix / rel
        if candidate.is_file():
            return candidate
    return source / SUI_ROOT / "src" / rel


def lockscreen_port_enabled() -> bool:
    import os

    return os.environ.get("AURORA_AVIUM_LOCKSCREEN", "1") == "1"

RES_NAME_PATTERNS = (
    "avium_*",
    "ic_avium_*",
    "keyguard_mistouch*",
    "thin_*",
    "clock_*",
    "runrun_*",
    "bigboom_*",
    "big_boom_*",
    "moremorethin_*",
    "normaltime_*",
    "guoguo_*",
    "default_album_*",
    "media_album_*",
    "eastern_*",
    "classic_*",
    "texttime_*",
    "smallcute_*",
    "status_bar_lyric*",
    "miku_dimens*",
    "miku_styles*",
)

FONT_STUBS = {
    "mingchao.xml": "sans",
    "fly_flower_song.xml": "serif",
}


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-avium-sui] patched {path}")


def sync_tree(src: Path, dst: Path, label: str) -> None:
    if not src.is_dir():
        raise SystemExit(f"missing {label}: {src}")
    if dst.exists():
        shutil.rmtree(dst)
    shutil.copytree(src, dst)
    print(f"[artistos-avium-sui] synced {label} -> {dst}")


def sync_avium_resources(source: Path) -> None:
    avium_res = AVIUM_UI / "android_frameworks_base/packages/SystemUI/res"
    dst_res = source / "frameworks/base/packages/SystemUI/res"
    copied = 0
    for sub in ("drawable", "drawable-night", "layout", "values"):
        src_dir = avium_res / sub
        if not src_dir.is_dir():
            continue
        dst_dir = dst_res / sub
        dst_dir.mkdir(parents=True, exist_ok=True)
        for pattern in RES_NAME_PATTERNS:
            for src_file in src_dir.glob(pattern):
                if src_file.is_file():
                    shutil.copy2(src_file, dst_dir / src_file.name)
                    copied += 1
    for name in ("avium_strings.xml", "avium_styles.xml"):
        src_file = avium_res / "values" / name
        if src_file.is_file():
            shutil.copy2(src_file, dst_res / "values" / name)
            copied += 1
    # Typo in older Avium trees
    legacy = avium_res / "values" / "avium_srting.xml"
    if legacy.is_file() and not (dst_res / "values" / "avium_strings.xml").is_file():
        shutil.copy2(legacy, dst_res / "values" / "avium_strings.xml")
        copied += 1
    print(f"[artistos-avium-sui] copied {copied} Avium SystemUI resources")


def sync_font_stubs(source: Path) -> None:
    dst_dir = source / "frameworks/base/packages/SystemUI/res/font"
    dst_dir.mkdir(parents=True, exist_ok=True)
    for name, typeface in FONT_STUBS.items():
        path = dst_dir / name
        path.write_text(
            '<?xml version="1.0" encoding="utf-8"?>\n'
            f"<!-- {MARKER}: stub font; upstream AviumUI font asset missing -->\n"
            '<font-family xmlns:android="http://schemas.android.com/apk/res/android">\n'
            f'    <font android:typeface="{typeface}"/>\n'
            "</font-family>\n",
            encoding="utf-8",
        )
        print(f"[artistos-avium-sui] wrote font stub {name}")


def patch_status_bar_layout(source: Path) -> None:
    path = source / "frameworks/base/packages/SystemUI/res/layout/status_bar.xml"
    text = read(path)
    if "status_bar_lyric" in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return
    # Voltage 17: heads_up chrome left status_bar.xml; lyrics are AviumLyricBarCore overlay.
    # Keep optional include only when layout resource exists and we have a stable insert point.
    lyric_layout = (
        source / "frameworks/base/packages/SystemUI/res/layout/status_bar_lyric.xml"
    )
    if not lyric_layout.is_file():
        print(
            f"[artistos-avium-sui] skip {path.name} "
            "(Voltage17: no status_bar_lyric.xml; lyric via AviumLyricBarCore)"
        )
        return
    anchors = (
        '                <include layout="@layout/heads_up_status_bar_layout" />',
        '                <include layout="@layout/system_icons"',
    )
    anchor = next((a for a in anchors if a in text), None)
    if anchor is None:
        raise SystemExit(f"{path}: status_bar lyric insert anchor missing")
    block = '                <include layout="@layout/status_bar_lyric" />\n\n' + anchor
    write(path, text.replace(anchor, block, 1))
    print(f"[artistos-avium-sui] patched {path.name} status_bar_lyric include")


def patch_scrim_controller(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/"
        "ScrimController.java"
    )
    text = read(path)
    if MARKER in text and "persist.avium.lockscreendim" in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return
    if "import android.os.SystemProperties;" not in text:
        text = text.replace(
            "import android.os.Handler;\n",
            "import android.os.Handler;\nimport android.os.SystemProperties;\n",
            1,
        )
    anchor = "        mNotificationsAlpha = mState.getNotifAlpha();\n\n        assertAlphasValid();"
    insert = (
        "        mNotificationsAlpha = mState.getNotifAlpha();\n"
        f"        // {MARKER}: lockscreen dim disable\n"
        "        final boolean isViewScrim =\n"
        "                SystemProperties.getBoolean(\"persist.avium.lockscreendim\", false);\n\n"
        "        assertAlphasValid();"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: applyState alpha anchor missing")
    text = text.replace(anchor, insert, 1)

    # Legacy (pre-Voltage17): KEYGUARD_SCRIM_TRANSPARENT branch
    anchor_legacy = (
        "            if (mState == ScrimState.KEYGUARD && Settings.Secure.getInt(\n"
        "                    mContext.getContentResolver(),\n"
        "                    Settings.Secure.KEYGUARD_SCRIM_TRANSPARENT,\n"
        "                    1) != 0) {\n"
    )
    if anchor_legacy in text:
        avium_block = (
            f"            // {MARKER}: remove lockscreen scrim when Avium toggle is on\n"
            "            if (mState == ScrimState.KEYGUARD && isViewScrim) {\n"
            "                behindAlpha = 0.0f;\n"
            "                behindTint = Color.TRANSPARENT;\n"
            "            } else if (mState == ScrimState.KEYGUARD && Settings.Secure.getInt(\n"
            "                    mContext.getContentResolver(),\n"
            "                    Settings.Secure.KEYGUARD_SCRIM_TRANSPARENT,\n"
            "                    1) != 0) {\n"
        )
        write(path, text.replace(anchor_legacy, avium_block, 1))
        print(f"[artistos-avium-sui] patched {path.name} (legacy KEYGUARD_SCRIM)")
        return

    # Voltage 17: inject after behindAlpha from calculateBackStateForState
    anchor_v17 = (
        "            Pair<Integer, Float> result = calculateBackStateForState(mState);\n"
        "            int behindTint = result.first;\n"
        "            float behindAlpha = result.second;\n"
    )
    insert_v17 = (
        anchor_v17
        + f"            // {MARKER}: remove lockscreen scrim when Avium toggle is on\n"
        "            if (mState == ScrimState.KEYGUARD && isViewScrim) {\n"
        "                behindAlpha = 0.0f;\n"
        "                behindTint = Color.TRANSPARENT;\n"
        "            }\n"
    )
    if anchor_v17 not in text:
        raise SystemExit(f"{path}: KEYGUARD scrim Voltage17 anchor missing")
    write(path, text.replace(anchor_v17, insert_v17, 1))
    print(f"[artistos-avium-sui] patched {path.name} (Voltage17 KEYGUARD dim)")


def patch_scrim_controller_property_callback(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/"
        "ScrimController.java"
    )
    text = read(path)
    if "mAviumDimPropertyCallback" in text:
        print(f"[artistos-avium-sui] skip {path.name} dim callback (already patched)")
        return
    if "persist.avium.lockscreendim" not in text:
        print(f"[artistos-avium-sui] skip {path.name} dim callback (base patch missing)")
        return

    anchor = "    private final Handler mHandler;\n"
    block = (
        "    private final Handler mHandler;\n"
        f"    // {MARKER}: refresh scrim when Avium dim toggle changes\n"
        "    private final Runnable mAviumDimPropertyCallback = this::applyState;\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: ScrimController handler anchor missing")
    text = text.replace(anchor, block, 1)

    anchor2 = "        mHandler = handler;\n"
    block2 = (
        "        mHandler = handler;\n"
        "        SystemProperties.addChangeCallback(mAviumDimPropertyCallback);\n"
    )
    if anchor2 not in text:
        raise SystemExit(f"{path}: ScrimController ctor anchor missing")
    write(path, text.replace(anchor2, block2, 1))


def patch_systemui_module(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/dagger/SystemUIModule.java"
    )
    text = read(path)
    if "AviumLockscreenModule" in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return

    imports = (
        "import org.avium.systemui.keyguard.AviumMusicLockscreenController;\n"
        "import org.avium.systemui.lockscreen.di.AviumLockscreenModule;\n"
        "import com.android.systemui.statusbar.phone.StatusBarKeyguardViewManager;\n"
        "import dagger.Lazy;\n"
    )
    anchor = "import com.android.wm.shell.bubbles.Bubbles;\n"
    text = text.replace(anchor, anchor + "\n" + imports, 1)

    text = text.replace(
        "        AuthenticationModule.class,\n",
        "        AuthenticationModule.class,\n        AviumLockscreenModule.class,\n",
        1,
    )

    anchor2 = "}\n"
    provider = f"""
    // {MARKER}
    @Provides
    @SysUISingleton
    static AviumMusicLockscreenController provideAviumMusicLockscreenController(
            Context context,
            Lazy<StatusBarKeyguardViewManager> statusBarKeyguardViewManagerProvider) {{
        return new AviumMusicLockscreenController(context, statusBarKeyguardViewManagerProvider);
    }}
"""
    if "provideAviumMusicLockscreenController" not in text:
        text = text.rstrip()[:-1] + provider + "}\n"
    write(path, text)


def install_aurora_keyguard_blueprints(source: Path) -> None:
    """Install Voltage-safe keyguard blueprints (do not overwrite Alpha sections from upstream Avium)."""
    if not AURORA_BLUEPRINTS.is_dir():
        raise SystemExit(f"missing Plasma blueprints: {AURORA_BLUEPRINTS}")
    rel_dir = Path("com/android/systemui/keyguard/ui/view/layout/blueprints")
    for name in ("DefaultKeyguardBlueprint.kt", "SplitShadeKeyguardBlueprint.kt"):
        src = AURORA_BLUEPRINTS / name
        dst = sui_path(source, rel_dir / name)
        if not src.is_file():
            raise SystemExit(f"missing blueprint truth source: {src}")
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        print(f"[artistos-avium-sui] installed blueprint {name}")


def patch_default_keyguard_blueprint(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/blueprints/DefaultKeyguardBlueprint.kt"
    )
    text = read(path)
    if "notificationIconsSection" in text:
        print(f"[artistos-avium-sui] skip {path.name} (upstream Avium blueprint)")
        return

    imports = (
        "import android.util.Log\n"
        "import org.avium.systemui.lockscreen.CustomLockscreenClockManager\n"
        "import org.avium.systemui.lockscreen.CustomLockscreenRepository\n"
        "import org.avium.systemui.lockscreen.sections.CustomClockSection\n"
    )
    text = text.replace(
        "import kotlin.jvm.optionals.getOrNull\n",
        "import kotlin.jvm.optionals.getOrNull\n" + imports,
        1,
    )

    text = text.replace(
        "    udfpsAccessibilityOverlaySection: DefaultUdfpsAccessibilityOverlaySection,\n"
        ") : KeyguardBlueprint {",
        "    private val udfpsAccessibilityOverlaySection: DefaultUdfpsAccessibilityOverlaySection,\n"
        "    private val customLockscreenClockManager: CustomLockscreenClockManager,\n"
        "    private val customClockSection: CustomClockSection,\n"
        "    private val customLockscreenRepository: CustomLockscreenRepository,\n"
        ") : KeyguardBlueprint {",
        1,
    )
    # Ensure constructor params are properties when converting to getter-based sections.
    for name in (
        "accessibilityActionsSection",
        "defaultIndicationAreaSection",
        "defaultIndicationAreaTopSection",
        "defaultDeviceEntrySection",
        "defaultShortcutsSection",
        "defaultAmbientIndicationAreaSection",
        "defaultSettingsPopupMenuSection",
        "defaultStatusBarSection",
        "defaultNotificationStackScrollLayoutSection",
        "aodPromotedNotificationSection",
        "aodNotificationIconsSection",
        "aodBurnInSection",
        "clockSection",
        "smartspaceSection",
        "keyguardWeatherViewSection",
        "keyguardSliceViewSection",
        "keyguardWidgetViewSection",
        "infoWidgetsSection",
        "keyguardClockStyleSection",
        "aodStyleSection",
        "axDynamicBarKeyguardChipSection",
        "udfpsAccessibilityOverlaySection",
    ):
        text = text.replace(
            f"    {name}:",
            f"    private val {name}:",
        )

    old_sections = """    override val sections =
        listOfNotNull(
            accessibilityActionsSection,
            defaultIndicationAreaSection,
            defaultIndicationAreaTopSection,
            axDynamicBarKeyguardChipSection,
            defaultShortcutsSection,
            defaultAmbientIndicationAreaSection.getOrNull(),
            defaultSettingsPopupMenuSection,
            defaultStatusBarSection,
            defaultNotificationStackScrollLayoutSection,
            aodNotificationIconsSection,
            aodPromotedNotificationSection,
            smartspaceSection,
            aodBurnInSection,
            clockSection,
            keyguardWeatherViewSection,
            keyguardSliceViewSection,
            keyguardWidgetViewSection,
            infoWidgetsSection,
            keyguardClockStyleSection,
	        aodStyleSection,
            keyguardWeatherViewSection,
            defaultDeviceEntrySection,
            udfpsAccessibilityOverlaySection, // Add LAST: Intentionally has z-order above others
        )"""

    new_sections = f"""    override val sections: List<KeyguardSection>
        get() {{
            val allSections = listOfNotNull(
                accessibilityActionsSection,
                defaultIndicationAreaSection,
                defaultIndicationAreaTopSection,
                axDynamicBarKeyguardChipSection,
                defaultShortcutsSection,
                defaultAmbientIndicationAreaSection.getOrNull(),
                defaultSettingsPopupMenuSection,
                defaultStatusBarSection,
                defaultNotificationStackScrollLayoutSection,
                aodNotificationIconsSection,
                aodPromotedNotificationSection,
                smartspaceSection,
                aodBurnInSection,
                clockSection,
                keyguardWeatherViewSection,
                keyguardSliceViewSection,
                keyguardWidgetViewSection,
                infoWidgetsSection,
                keyguardClockStyleSection,
                aodStyleSection,
                defaultDeviceEntrySection,
                udfpsAccessibilityOverlaySection,
            )
            return if (customLockscreenRepository.isEnabled.value) {{
                Log.d("AVIUM_BLUEPRINT", "{MARKER}: custom lockscreen enabled")
                allSections.filterNot {{
                    it is ClockSection
                            || it is SmartspaceSection
                            || it is KeyguardSliceViewSection
                            || it is KeyguardWeatherViewSection
                            || it is KeyguardClockStyleSection
                }} + customClockSection
            }} else {{
                allSections
            }}
        }}"""

    if old_sections not in text:
        raise SystemExit(f"{path}: sections block anchor missing")
    write(path, text.replace(old_sections, new_sections, 1))


def patch_keyguard_blueprint_interactor(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/domain/"
        "interactor/KeyguardBlueprintInteractor.kt"
    )
    text = read(path)
    if MARKER in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return

    imports = (
        "import org.avium.systemui.lockscreen.CustomLockscreenClockManager\n"
        "import org.avium.systemui.lockscreen.CustomLockscreenRepository\n"
    )
    text = text.replace(
        "import kotlinx.coroutines.flow.map\n",
        "import kotlinx.coroutines.flow.map\n" + imports,
        1,
    )

    text = text.replace(
        "    private val smartspaceSection: SmartspaceSection,\n"
        ") : CoreStartable {",
        "    private val smartspaceSection: SmartspaceSection,\n"
        "    private val customLockscreenRepository: CustomLockscreenRepository,\n"
        "    private val customLockscreenClockManager: CustomLockscreenClockManager,\n"
        ") : CoreStartable {",
        1,
    )

    anchor = "        applicationScope.launch {\n            val refreshConfig =\n"
    watcher = f"""        applicationScope.launch("{MARKER}LockscreenWatcher") {{
            var isInitialState = true
            customLockscreenRepository.isEnabled.collect {{ isEnabled ->
                if (isInitialState) {{
                    isInitialState = false
                    return@collect
                }}
                customLockscreenClockManager.restartSystemUI()
            }}
        }}
"""
    if anchor not in text:
        raise SystemExit(f"{path}: blueprint interactor anchor missing")
    write(path, text.replace(anchor, watcher + anchor, 1))


def patch_status_bar_keyguard_view_manager(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/"
        "StatusBarKeyguardViewManager.java"
    )
    text = read(path)
    if MARKER in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return

    imports = """import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.PowerManager;
import android.os.SystemProperties;
import org.avium.systemui.keyguard.AviumMusicLockscreenController;
import com.android.systemui.statusbar.StatusBarState;
"""
    anchor = "import com.android.systemui.util.kotlin.JavaAdapter;\n"
    text = text.replace(anchor, anchor + imports, 1)

    text = text.replace(
        "        KeyguardViewController, FoldAodAnimationController.FoldAodAnimationStatus {",
        "        KeyguardViewController, FoldAodAnimationController.FoldAodAnimationStatus,\n"
        "        AviumMusicLockscreenController.InteractionListener {",
        1,
    )

    fields = f"""
    // {MARKER}
    private final AviumMusicLockscreenController mAviumMusicController;
    private final MediaSessionManager mMediaSessionManager;
    private final PowerManager mPowerManager;
    private MediaController mMediaController;
    private MediaController.Callback mMediaCallback;
    private boolean mIsAviumMusicLockscreenEnabled;
    private boolean mIsAviumMusicLockscreenShowing;
    private boolean mMusicLockscreenDismissed;
    private Runnable mDelayedHideRunnable;
    private PowerManager.WakeLock mStayAwakeWakeLock;
    private boolean mIsStayAwakeEnabled;
"""
    anchor = "    private static final String TAG = \"StatusBarKeyguardViewManager\";\n"
    text = text.replace(anchor, anchor + fields, 1)

    text = text.replace(
        "            Lazy<BouncerInteractor> bouncerInteractor,\n"
        "            CommunalSceneInteractor communalSceneInteractor,\n",
        "            Lazy<BouncerInteractor> bouncerInteractor,\n"
        "            AviumMusicLockscreenController aviumMusicController,\n"
        "            MediaSessionManager mediaSessionManager,\n"
        "            PowerManager powerManager,\n"
        "            CommunalSceneInteractor communalSceneInteractor,\n",
        1,
    )

    ctor_init = f"""
        // {MARKER}
        mAviumMusicController = aviumMusicController;
        mMediaSessionManager = mediaSessionManager;
        mPowerManager = powerManager;
        mAviumMusicController.setInteractionListener(this);
        mStayAwakeWakeLock = mPowerManager.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "AviumMusicLockscreen:StayAwake");
        mStayAwakeWakeLock.setReferenceCounted(false);
"""
    anchor = "    ) {\n        mContext = context;\n"
    text = text.replace(anchor, "    ) {" + ctor_init + "        mContext = context;\n", 1)

    reg_anchor = "        registerListeners();\n    }\n\n\n    /**\n     * Sets the given OccludingAppBiometricUI"
    reg_block = """        registerListeners();
        mMediaCallback = new MediaController.Callback() {
            @Override
            public void onPlaybackStateChanged(PlaybackState state) {
                updateAviumMusicLockscreen();
            }

            @Override
            public void onMetadataChanged(MediaMetadata metadata) {
                updateAviumMusicLockscreen();
            }
        };
        mMediaSessionManager.addOnActiveSessionsChangedListener(
                mActiveSessionsListener, null, mFaceRecognizingHandler);
        updateActiveMediaController();
    }


    /**
     * Sets the given OccludingAppBiometricUI"""
    if reg_anchor not in text:
        raise SystemExit(f"{path}: registerCentralSurfaces anchor missing")
    text = text.replace(reg_anchor, reg_block, 1)

    methods = read(SNIPPETS / "sbkvm_avium_methods.java")
    anchor = "    /**\n     * Sets the given OccludingAppBiometricUI to null if it's the current auth interceptor."
    text = text.replace(anchor, methods + "\n" + anchor, 1)
    write(path, text)


def patch_sbkvm_music_property_callback(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/"
        "StatusBarKeyguardViewManager.java"
    )
    text = read(path)
    if "updateAviumMusicLockscreen));" in text:
        print(f"[artistos-avium-sui] skip {path.name} music prop callback (already patched)")
        return
    if MARKER not in text:
        print(f"[artistos-avium-sui] skip {path.name} music prop callback (base patch missing)")
        return
    anchor = "        mStayAwakeWakeLock.setReferenceCounted(false);\n"
    block = (
        "        mStayAwakeWakeLock.setReferenceCounted(false);\n"
        "        SystemProperties.addChangeCallback(() -> mFaceRecognizingHandler.post(\n"
        "                this::updateAviumMusicLockscreen));\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: SBKVM stay-awake anchor missing")
    write(path, text.replace(anchor, block, 1))


def patch_notification_panel_view_controller(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/shade/"
        "NotificationPanelViewController.java"
    )
    text = read(path)

    def fixup_voltage17(t: str) -> str:
        t = t.replace(
            "public void onHeightChanged(ExpandableView view, boolean needsAnimation) {",
            "public void onHeightChanged(ExpandableView view, boolean needsAnimation,\n"
            "                                    String caller) {",
        )
        ctor_old = (
            "            WindowRootViewBlurInteractor windowRootViewBlurInteractor,\n"
            "            Context context) {\n"
        )
        ctor_new = (
            "            WindowRootViewBlurInteractor windowRootViewBlurInteractor,\n"
            "            CustomLockscreenClockManager customLockscreenClockManager,\n"
            "            Context context) {\n"
        )
        if "CustomLockscreenClockManager customLockscreenClockManager" not in t and ctor_old in t:
            t = t.replace(ctor_old, ctor_new, 1)
        ctor_old2 = (
            "            TunerService tunerService,\n"
            "            Context context) {\n"
        )
        ctor_new2 = (
            "            TunerService tunerService,\n"
            "            CustomLockscreenClockManager customLockscreenClockManager,\n"
            "            Context context) {\n"
        )
        if "CustomLockscreenClockManager customLockscreenClockManager" not in t and ctor_old2 in t:
            t = t.replace(ctor_old2, ctor_new2, 1)
        return t

    if MARKER in text or "mCustomLockscreenClockManager" in text:
        fixed = fixup_voltage17(text)
        if fixed != text:
            write(path, fixed)
            print(f"[artistos-avium-sui] fixed Voltage17 NPVC clock manager ctor/listener")
        else:
            print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return

    imports = (
        "import android.util.Log;\n"
        "import org.avium.systemui.lockscreen.CustomLockscreenClockManager;\n"
        "import com.android.systemui.statusbar.notification.row.ExpandableView;\n"
    )
    text = text.replace(
        "import javax.inject.Provider;\n",
        imports + "import javax.inject.Provider;\n",
        1,
    )

    text = text.replace(
        "    public static final String TAG = NotificationPanelView.class.getSimpleName();\n",
        "    public static final String TAG = NotificationPanelView.class.getSimpleName();\n"
        f"    private static final String AVIUM_TAG = \"{MARKER}\";\n",
        1,
    )

    text = text.replace(
        "    private final AmbientState mAmbientState;\n",
        "    private final AmbientState mAmbientState;\n"
        "    private final CustomLockscreenClockManager mCustomLockscreenClockManager;\n",
        1,
    )

    text = fixup_voltage17(text)

    text = text.replace(
        "        mAmbientState = ambientState;\n",
        "        mAmbientState = ambientState;\n"
        "        mCustomLockscreenClockManager = customLockscreenClockManager;\n",
        1,
    )

    anchor = "            mKeyguardIndicationController.init();\n        }\n\n        @Override\n        public void onViewDetachedFromWindow(View v) {"
    block = f"""            mKeyguardIndicationController.init();

            // {MARKER}
            if (mCustomLockscreenClockManager != null && mCustomLockscreenClockManager.isEnabled()) {{
                mNotificationStackScrollLayoutController.setOnHeightChangedListener(
                        new ExpandableView.OnHeightChangedListener() {{
                            @Override
                            public void onHeightChanged(ExpandableView view, boolean needsAnimation,
                                    String caller) {{
                                mCustomLockscreenClockManager.onNotificationStateChanged(
                                        hasVisibleNotifications());
                            }}

                            @Override
                            public void onReset(ExpandableView view) {{
                                mCustomLockscreenClockManager.onNotificationStateChanged(
                                        hasVisibleNotifications());
                            }}
                        }});
                mCustomLockscreenClockManager.onNotificationStateChanged(
                        hasVisibleNotifications());
            }}
        }}

        @Override
        public void onViewDetachedFromWindow(View v) {{"""
    if anchor not in text:
        raise SystemExit(f"{path}: NPVC attach anchor missing")
    write(path, text.replace(anchor, block, 1))
    print(f"[artistos-avium-sui] patched {path.name}")


def patch_heads_up_appearance_controller(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/"
        "HeadsUpAppearanceController.java"
    )
    text = read(path)
    # Voltage 17 HeadsUpAppearanceController no longer owns status-bar lyric chrome.
    if "private LyricViewController mLyricViewController" in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return
    # Strip orphaned setter left by a previous half-apply (setter without field).
    orphan = (
        "\n\n    public void setLyricViewController(LyricViewController controller) {\n"
        "        mLyricViewController = controller;\n"
        "    }\n"
    )
    if orphan in text:
        write(path, text.replace(orphan, "\n", 1))
        print(f"[artistos-avium-sui] removed orphan LyricViewController setter from {path.name}")
        return
    print(f"[artistos-avium-sui] skip {path.name} (Voltage17: lyric via AviumLyricBarCore)")


def patch_collapsed_status_bar_fragment(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/fragment/"
        "CollapsedStatusBarFragment.java"
    )
    if not path.is_file():
        print(
            f"[artistos-avium-sui] skip CollapsedStatusBarFragment "
            "(Voltage17 removed; lyric via AviumLyricBarCore)"
        )
        return
    text = read(path)
    if f"{MARKER} lyric imports" not in text:
        text = text.replace(
            "import android.app.Fragment;\n",
            "import android.app.Fragment;\nimport android.content.Context;\n",
            1,
        )
        text = text.replace(
            "import com.android.systemui.Dumpable;\n",
            "import com.android.systemui.Dumpable;\nimport com.android.systemui.Dependency;\n",
            1,
        )
        text = text.replace(
            "import com.android.systemui.statusbar.phone.PhoneStatusBarView;\n",
            "import com.android.systemui.statusbar.phone.PhoneStatusBarView;\n"
            "import com.android.systemui.statusbar.phone.LyricViewController;\n",
            1,
        )
        text = text.replace(
            "import com.android.systemui.util.CarrierConfigTracker;\n",
            f"import com.android.systemui.tuner.TunerService;\n"
            f"// {MARKER} lyric imports\n"
            "import com.android.systemui.util.CarrierConfigTracker;\n",
            1,
        )

    if "mLyricController" in text:
        if f"{MARKER} lyric imports" in text:
            print(f"[artistos-avium-sui] skip {path.name} (already patched)")
            return
    else:
        if "TunerService.Tunable" not in text.split("{", 1)[0]:
            text = text.replace(
                "public class CollapsedStatusBarFragment extends Fragment implements CommandQueue.Callbacks,\n",
                "public class CollapsedStatusBarFragment extends Fragment implements CommandQueue.Callbacks,\n"
                "        TunerService.Tunable,\n",
                1,
            )

        text = text.replace(
            "    private HomeStatusBarViewModel mHomeStatusBarViewModel;\n",
            "    private HomeStatusBarViewModel mHomeStatusBarViewModel;\n"
            "    private LyricController mLyricController;\n",
            1,
        )

        anchor = "        initNotificationIconArea();\n"
        insert = anchor + """        mLyricController = new LyricController(getContext(), mStatusBar);
        mHomeStatusBarComponent.getHeadsUpAppearanceController().setLyricViewController(mLyricController);
        Dependency.get(TunerService.class).addTunable(this, Settings.Secure.STATUS_BAR_SHOW_LYRIC);
"""
        text = text.replace(anchor, insert, 1)

        anchor2 = "    public void initNotificationIconArea() {"
        tuning = """
    @Override
    public void onTuningChanged(String key, String newValue) {
        if (Settings.Secure.STATUS_BAR_SHOW_LYRIC.equals(key) && mLyricController != null) {
            mLyricController.setEnabled(TunerService.parseIntegerSwitch(newValue, false));
        }
    }

"""
        text = text.replace(anchor2, tuning + anchor2, 1)

        anchor3 = "            hideNotificationIconArea(animate && !hasOngoingActivity);\n"
        block3 = anchor3 + """            if (mLyricController != null) {
                mLyricController.hideLyricView(animate);
            }
"""
        text = text.replace(anchor3, block3, 1)

        anchor4 = "            showNotificationIconArea(animate);\n"
        block4 = anchor4 + """            if (mLyricController != null) {
                mLyricController.showLyricView(animate);
            }
"""
        text = text.replace(anchor4, block4, 1)

        lyric_class = read(SNIPPETS / "collapsed_status_bar_lyric_controller.java")
        text = text.rstrip()[:-1] + lyric_class + "\n}\n"

    write(path, text)


def copy_standalone_sources(source: Path) -> None:
    avium_sui = AVIUM_UI / "android_frameworks_base/packages/SystemUI"
    phone_dst = source / "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone"
    util_dst = source / "frameworks/base/packages/SystemUI/src/com/android/systemui/util"
    phone_dst.mkdir(parents=True, exist_ok=True)
    util_dst.mkdir(parents=True, exist_ok=True)

    lyric_src = avium_sui / "src/com/android/systemui/statusbar/phone/LyricViewController.java"
    lyric_dst = phone_dst / "LyricViewController.java"
    if lyric_src.is_file():
        shutil.copy2(lyric_src, lyric_dst)
    else:
        shutil.copy2(SNIPPETS / "LyricViewController.java", lyric_dst)
        print("[artistos-avium-sui] installed stub LyricViewController.java")

    text_src = avium_sui / "src/com/android/systemui/util/LyricTextView.java"
    text_dst = util_dst / "LyricTextView.java"
    if text_src.is_file():
        shutil.copy2(text_src, text_dst)
    else:
        shutil.copy2(SNIPPETS / "LyricTextView.java", text_dst)
        print("[artistos-avium-sui] installed stub LyricTextView.java")

    print("[artistos-avium-sui] copied LyricViewController.java + LyricTextView.java")

def patch_lyric_view_controller(source: Path) -> None:
    path = (
        source
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/"
        "LyricViewController.java"
    )
    text = read(path)
    if "private static final int FLAG_ALWAYS_SHOW_TICKER" in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return
    # Plasma stub / Voltage17: full in-SystemUI lyric controller not present;
    # AviumLyricBarCore owns the user-visible lyric bar.
    if "EXTRA_TICKER_ICON_SWITCH" not in text or "AuroraOS stub" in text:
        print(
            f"[artistos-avium-sui] skip {path.name} "
            "(stub/Voltage17; lyric via AviumLyricBarCore)"
        )
        return

    anchor = (
        "    private static final String EXTRA_TICKER_ICON_SWITCH = "
        "\"ticker_icon_switch\";\n\n"
        "    private static final int HIDE_LYRIC_DELAY = 1200;\n"
    )
    block = (
        "    private static final String EXTRA_TICKER_ICON_SWITCH = "
        "\"ticker_icon_switch\";\n\n"
        f"    // {MARKER}: ticker flags removed from public Notification API\n"
        "    private static final int FLAG_ALWAYS_SHOW_TICKER = 0x00000008;\n"
        "    private static final int FLAG_ONLY_UPDATE_TICKER = 0x00000010;\n\n"
        "    private static final int HIDE_LYRIC_DELAY = 1200;\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: LyricViewController anchor missing")
    text = text.replace(anchor, block, 1)
    text = text.replace("Notification.FLAG_ALWAYS_SHOW_TICKER", "FLAG_ALWAYS_SHOW_TICKER")
    text = text.replace("Notification.FLAG_ONLY_UPDATE_TICKER", "FLAG_ONLY_UPDATE_TICKER")

    old_icon = (
        "                Drawable icon = iconId == -1 ? notification.getSmallIcon().loadDrawable(mContext) :\n"
        "                        statusBarIconView.getIcon(mContext, sbn.getPackageContext(mContext),\n"
        "                                new StatusBarIcon(sbn.getPackageName(), sbn.getUser(),\n"
        "                                        iconId, notification.iconLevel, 0, null, StatusBarIcon.Type.NotifSmallIcon));\n"
    )
    new_icon = (
        "                Drawable icon = iconId == -1 ? notification.getSmallIcon().loadDrawable(mContext) :\n"
        "                        sbn.getPackageContext(mContext).getDrawable(iconId);\n"
    )
    if old_icon not in text:
        raise SystemExit(f"{path}: LyricViewController getIcon anchor missing")
    text = text.replace(old_icon, new_icon, 1)

    if "StatusBarIconView statusBarIconView = new StatusBarIconView" in text:
        text = text.replace(
            "                StatusBarIconView statusBarIconView = new StatusBarIconView(mContext, slot, sbn);\n",
            "",
        )
        text = text.replace('                String slot = sbn.getPackageName() + "/0x" + Integer.toHexString(sbn.getId());\n', "")

    for unused in (
        "import com.android.internal.statusbar.StatusBarIcon;\n",
        "import com.android.systemui.statusbar.StatusBarIconView;\n",
    ):
        text = text.replace(unused, "")

    write(path, text)


def fix_custom_lockscreen_notification_sections(source: Path) -> None:
    """Drop native NSSL/AOD sections when custom lockscreen is on (missing smartspace barriers)."""
    for rel in (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/blueprints/DefaultKeyguardBlueprint.kt",
        "frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/"
        "layout/blueprints/SplitShadeKeyguardBlueprint.kt",
    ):
        path = source / rel
        if not path.is_file():
            continue
        text = read(path)
        marker = f"// {MARKER}: hide native lockscreen notifications when custom clock is on"
        if marker in text:
            print(f"[artistos-avium-sui] skip {path.name} notification section fix")
            continue
        old_default = (
            "                allSections.filterNot {\n"
            "                    it is ClockSection || it is SmartspaceSection || it is KeyguardSliceViewSection\n"
            "                } + customClockSection + notificationIconsSection"
        )
        new_default = (
            f"                // {MARKER}: hide native lockscreen notifications when custom clock is on\n"
            "                allSections.filterNot {\n"
            "                    it is ClockSection ||\n"
            "                        it is SmartspaceSection ||\n"
            "                        it is KeyguardSliceViewSection ||\n"
            "                        it is DefaultNotificationStackScrollLayoutSection ||\n"
            "                        it is AodNotificationIconsSection ||\n"
            "                        it is AodPromotedNotificationSection\n"
            "                } + customClockSection + notificationIconsSection"
        )
        old_split = (
            "            allSections.filterNot {\n"
            "                it is ClockSection || it is SmartspaceSection || it is KeyguardSliceViewSection || it is SplitShadeMediaSection\n"
            "            } + customClockSection + notificationIconsSection"
        )
        new_split = (
            f"            // {MARKER}: hide native lockscreen notifications when custom clock is on\n"
            "            allSections.filterNot {\n"
            "                it is ClockSection ||\n"
            "                    it is SmartspaceSection ||\n"
            "                    it is KeyguardSliceViewSection ||\n"
            "                    it is SplitShadeMediaSection ||\n"
            "                    it is SplitShadeNotificationStackScrollLayoutSection ||\n"
            "                    it is AodNotificationIconsSection ||\n"
            "                    it is AodPromotedNotificationSection\n"
            "            } + customClockSection + notificationIconsSection"
        )
        if old_default in text:
            write(path, text.replace(old_default, new_default, 1))
        elif old_split in text:
            write(path, text.replace(old_split, new_split, 1))
        elif (
            "it is AodNotificationIconsSection" in text
            and marker not in text
        ):
            print(f"[artistos-avium-sui] {path.name} already has custom notification filter")


def fix_avium_lockscreen_module(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/org/avium/systemui/lockscreen/di/"
        "AviumLockscreenModule.java"
    )
    if not path.is_file():
        return
    text = read(path)
    icons_old = (
        "    public NotificationIconsSection provideNotificationIconsSection(\n"
        "            Context context,\n"
        "            NotifPipeline notifPipeline,\n"
        "            ShadeController shadeController) {\n"
        "        return new NotificationIconsSection(context, notifPipeline, shadeController);\n"
        "    }"
    )
    icons_new = (
        "    public NotificationIconsSection provideNotificationIconsSection(\n"
        "            Context context,\n"
        "            NotifPipeline notifPipeline,\n"
        "            ShadeController shadeController,\n"
        "            CustomLockscreenClockManager customLockscreenClockManager) {\n"
        "        return new NotificationIconsSection(\n"
        "                context, notifPipeline, shadeController, customLockscreenClockManager);\n"
        "    }"
    )
    icons_wrong = (
        "    public NotificationIconsSection provideNotificationIconsSection(\n"
        "            Context context,\n"
        "            NotifPipeline notifPipeline,\n"
        "            CustomLockscreenClockManager customLockscreenClockManager) {\n"
        "        return new NotificationIconsSection(\n"
        "                context, notifPipeline, customLockscreenClockManager);\n"
        "    }"
    )
    icons_old4 = (
        "    public NotificationIconsSection provideNotificationIconsSection(\n"
        "            Context context,\n"
        "            NotifPipeline notifPipeline,\n"
        "            ShadeController shadeController,\n"
        "            CustomLockscreenClockManager customLockscreenClockManager) {\n"
        "        return new NotificationIconsSection(\n"
        "                context, notifPipeline, shadeController, customLockscreenClockManager);\n"
        "    }"
    )
    if icons_old in text:
        text = text.replace(icons_old, icons_new, 1)
        write(path, text)
        print(f"[artistos-avium-sui] fixed NotificationIconsSection DI in {path.name}")
    elif icons_wrong in text:
        text = text.replace(icons_wrong, icons_new, 1)
        write(path, text)
        print(f"[artistos-avium-sui] fixed NotificationIconsSection DI (restore ShadeController) in {path.name}")
    elif icons_old4 in text:
        pass

    if "ShadeController" in text and "import com.android.systemui.shade.ShadeController;" not in text:
        text = read(path)
        if "import com.android.systemui.shade.ShadeController;" not in text:
            text = text.replace(
                "import com.android.systemui.statusbar.notification.collection.NotifPipeline;\n",
                "import com.android.systemui.shade.ShadeController;\n"
                "import com.android.systemui.statusbar.notification.collection.NotifPipeline;\n",
                1,
            )
            write(path, text)
            print(f"[artistos-avium-sui] added ShadeController import in {path.name}")


def patch_shared_notification_hide_cards(source: Path) -> None:
    """Hide NSSL cards on collapsed custom lockscreen; read CustomLockscreenSettings live."""
    import os

    if os.environ.get("AURORA_AVIUM_HIDE_LOCKSCREEN_NOTIFICATIONS", "1") == "0":
        print("[artistos-avium-sui] skip shared notification hide cards (disabled)")
        return
    vm_path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/notification/"
        "stack/ui/viewmodel/SharedNotificationContainerViewModel.kt"
    )
    if not vm_path.is_file():
        return
    text = read(vm_path)
    marker = "// AuroraOS: AviumUI: hide card notifications on collapsed custom lockscreen."
    if marker in text:
        print(f"[artistos-avium-sui] skip {vm_path.name} hide cards (already patched)")
        return
    if "import org.avium.systemui.lockscreen.util.CustomLockscreenSettings" not in text:
        text = text.replace(
            "import kotlinx.coroutines.isActive\n",
            "import kotlinx.coroutines.isActive\n"
            "import org.avium.systemui.lockscreen.util.CustomLockscreenSettings\n",
            1,
        )
    old_emit = (
        "                if (!isUserInteracting) {\n"
        "                    if (showLimitedNotifications) {\n"
        "                        emit(calculateSpace(availableHeight, useExtraShelfSpace))\n"
    )
    new_emit = (
        f"                {marker}\n"
        "                if (showLimitedNotifications && CustomLockscreenSettings.isEnabled()) {\n"
        "                    emit(0)\n"
        "                } else if (!isUserInteracting) {\n"
        "                    if (showLimitedNotifications) {\n"
        "                        emit(calculateSpace(availableHeight, useExtraShelfSpace))\n"
    )
    if old_emit not in text:
        raise SystemExit(f"{vm_path}: getMaxNotifications emit anchor missing")
    write(vm_path, text.replace(old_emit, new_emit, 1))
    print(f"[artistos-avium-sui] patched {vm_path.name} hide cards")


def revert_shared_notification_hide_cards_patch(source: Path) -> None:
    """Remove legacy ViewModel hide-cards patch; NPVC owns lockscreen notification hide."""
    vm_path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/notification/"
        "stack/ui/viewmodel/SharedNotificationContainerViewModel.kt"
    )
    if not vm_path.is_file():
        return
    text = read(vm_path)
    marker = f"// {MARKER}: hide lockscreen notification cards for custom clock"
    if marker not in text:
        return
    text = text.replace(
        "import kotlinx.coroutines.isActive\n"
        "import org.avium.systemui.lockscreen.CustomLockscreenRepository\n",
        "import kotlinx.coroutines.isActive\n",
        1,
    )
    text = text.replace(
        "    private val mediaDataManager: MediaDataManager,\n"
        "    private val customLockscreenRepository: CustomLockscreenRepository,\n"
        ") : FlowDumperImpl(dumpManager) {",
        "    private val mediaDataManager: MediaDataManager,\n"
        ") : FlowDumperImpl(dumpManager) {",
        1,
    )
    old_fn = text[text.find("fun getMaxNotifications"):text.find(".distinctUntilChanged()", text.find("fun getMaxNotifications"))]
    stock_fn = (
        "fun getMaxNotifications(calculateSpace: (Float, Boolean) -> Int): Flow<Int> {\n"
        "        val showLimitedNotifications = isOnLockscreenWithoutShade\n"
        "        val showUnlimitedNotifications =\n"
        "            combine(\n"
        "                    isOnLockscreen,\n"
        "                    keyguardInteractor.statusBarState,\n"
        "                    merge(\n"
        "                            primaryBouncerToGoneTransitionViewModel.showAllNotifications,\n"
        "                            alternateBouncerToGoneTransitionViewModel.showAllNotifications,\n"
        "                        )\n"
        "                        .onStart { emit(false) },\n"
        "                ) { isOnLockscreen, statusBarState, showAllNotifications ->\n"
        "                    statusBarState == SHADE_LOCKED || !isOnLockscreen || showAllNotifications\n"
        "                }\n"
        "                .dumpWhileCollecting(\"showUnlimitedNotifications\")\n\n"
        "        @Suppress(\"UNCHECKED_CAST\")\n"
        "        return combineTransform(\n"
        "                showLimitedNotifications,\n"
        "                showUnlimitedNotifications,\n"
        "                shadeInteractor.isUserInteracting.dumpWhileCollecting(\"isUserInteracting\"),\n"
        "                availableHeight,\n"
        "                interactor.useExtraShelfSpace,\n"
        "                interactor.notificationStackChanged,\n"
        "            ) { flows ->\n"
        "                val showLimitedNotifications = flows[0] as Boolean\n"
        "                val showUnlimitedNotifications = flows[1] as Boolean\n"
        "                val isUserInteracting = flows[2] as Boolean\n"
        "                val availableHeight = flows[3] as Float\n"
        "                val useExtraShelfSpace = flows[4] as Boolean\n\n"
        "                if (!isUserInteracting) {\n"
        "                    if (showLimitedNotifications) {\n"
        "                        emit(calculateSpace(availableHeight, useExtraShelfSpace))\n"
        "                    } else if (showUnlimitedNotifications) {\n"
        "                        // -1 means no limit\n"
        "                        emit(-1)\n"
        "                    }\n"
        "                }\n"
        "            }\n"
    )
    import re
    text = re.sub(
        r"fun getMaxNotifications\(calculateSpace: \(Float, Boolean\) -> Int\): Flow<Int> \{[\s\S]*?\n            \}\n",
        stock_fn,
        text,
        count=1,
    )
    write(vm_path, text)
    print(f"[artistos-avium-sui] reverted legacy hide-cards patch in {vm_path.name}")


def patch_avium_lockscreen_notification_state(source: Path) -> None:
    """Single NPVC path: hide collapsed lockscreen cards; restore on shade pull."""
    import os

    if os.environ.get("AURORA_AVIUM_HIDE_LOCKSCREEN_NOTIFICATIONS", "1") == "0":
        print("[artistos-avium-sui] skip NPVC lockscreen notification hide (disabled)")
        return
    npvc_path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/shade/"
        "NotificationPanelViewController.java"
    )
    if not npvc_path.is_file() or "mCustomLockscreenClockManager" not in read(npvc_path):
        print("[artistos-avium-sui] skip NPVC lockscreen notification state (no Avium NPVC)")
        return
    text = read(npvc_path)
    if "applyAviumLockscreenNotificationState" in text:
        print(f"[artistos-avium-sui] skip {npvc_path.name} lockscreen notification state")
        return

    # Remove superseded collapsed-only helper if present from older patches.
    for old_name in (
        "updateAviumCollapsedNotificationVisibility",
        "shouldHideAviumCollapsedNotificationStack",
    ):
        if old_name in text:
            print(f"[artistos-avium-sui] note: replace legacy {old_name} via fresh NPVC edit")

    anchor = (
        "        updateVisibility();\n"
        "    }\n\n"
        "    @Override\n"
        "    public boolean isExpanded() {"
    )
    block = (
        "        updateVisibility();\n"
        "        applyAviumLockscreenNotificationState();\n"
        "    }\n\n"
        f"    // {MARKER}: hide native notification cards on collapsed custom lockscreen\n"
        "    private boolean isAviumLockscreenShadeCollapsed() {\n"
        "        if (!isKeyguardShowing() || isTracking()) {\n"
        "            return false;\n"
        "        }\n"
        "        final float lockscreenShadeExpansion =\n"
        "                mShadeRepository.getLockscreenShadeExpansion().getValue();\n"
        "        return lockscreenShadeExpansion <= 0f\n"
        "                && !mQsController.getExpanded()\n"
        "                && mQsController.getLockscreenShadeDragProgress() <= 0f;\n"
        "    }\n\n"
        "    private boolean shouldHideAviumLockscreenNotifications() {\n"
        "        return mCustomLockscreenClockManager != null\n"
        "                && mCustomLockscreenClockManager.isEnabled()\n"
        "                && isAviumLockscreenShadeCollapsed();\n"
        "    }\n\n"
        "    private void applyAviumLockscreenNotificationState() {\n"
        "        if (mCustomLockscreenClockManager == null\n"
        "                || !mCustomLockscreenClockManager.isEnabled()) {\n"
        "            return;\n"
        "        }\n"
        "        final View nssl = mNotificationStackScrollLayoutController.getView();\n"
        "        if (nssl == null) {\n"
        "            return;\n"
        "        }\n"
        "        if (shouldHideAviumLockscreenNotifications()) {\n"
        "            mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                    0f, \"Avium custom lockscreen collapsed\");\n"
        "            nssl.setVisibility(View.INVISIBLE);\n"
        "            nssl.setAlpha(0f);\n"
        "        } else {\n"
        "            // Always restore when not hiding — including unlocked SHADE. The previous\n"
        "            // KEYGUARD/SHADE_LOCKED-only branch left mMaxAlphaForKeyguard=0 after unlock,\n"
        "            // so landscape split shade showed an empty right panel (NSSL alpha stayed 0).\n"
        "            mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                    1f, \"Avium custom lockscreen shade open\");\n"
        "            nssl.setVisibility(View.VISIBLE);\n"
        "            if (nssl.getAlpha() == 0f) {\n"
        "                nssl.setAlpha(1f);\n"
        "            }\n"
        "            if (mSplitShadeEnabled) {\n"
        "                mQsController.setClippingBounds();\n"
        "            }\n"
        "        }\n"
        "    }\n\n"
        "    @Override\n"
        "    public boolean isExpanded() {"
    )
    if anchor not in text:
        raise SystemExit(f"{npvc_path}: updateExpansionAndVisibility anchor missing")
    text = text.replace(anchor, block, 1)

    pos_anchor = (
        "        mAnimateNextPositionUpdate = false;\n"
        "    }\n\n"
        "    private void updateClockAppearance() {"
    )
    pos_block = (
        "        mAnimateNextPositionUpdate = false;\n"
        "        applyAviumLockscreenNotificationState();\n"
        "    }\n\n"
        "    private void updateClockAppearance() {"
    )
    if pos_anchor not in text:
        raise SystemExit(f"{npvc_path}: positionClockAndNotifications anchor missing")
    text = text.replace(pos_anchor, pos_block, 1)

    alpha_old = (
        "        if (mQsController.isExpandImmediate() && !mQsController.getFullyExpanded()) {\n"
        "            mNotificationStackScrollLayoutController.getView().setAlpha(0f);\n"
        "        } else {\n"
        "            mNotificationStackScrollLayoutController.getView().setAlpha(1f);\n"
        "        }"
    )
    alpha_new = (
        "        if (mQsController.isExpandImmediate() && !mQsController.getFullyExpanded()) {\n"
        "            mNotificationStackScrollLayoutController.getView().setAlpha(0f);\n"
        "        } else if (!shouldHideAviumLockscreenNotifications()) {\n"
        "            mNotificationStackScrollLayoutController.getView().setAlpha(1f);\n"
        "        }\n"
        "        applyAviumLockscreenNotificationState();"
    )
    if alpha_old in text:
        text = text.replace(alpha_old, alpha_new, 1)
    else:
        print(f"[artistos-avium-sui] note: {npvc_path.name} onHeightUpdated alpha hook absent (Voltage)")
    write(npvc_path, text)
    print(f"[artistos-avium-sui] patched {npvc_path.name} lockscreen notification state")


def fix_avium_lockscreen_notification_state_v2(source: Path) -> None:
    """Correct collapsed-shade detection and remove NPVC maxDisplayed override."""
    npvc_path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/shade/"
        "NotificationPanelViewController.java"
    )
    if not npvc_path.is_file() or "applyAviumLockscreenNotificationState" not in read(npvc_path):
        return
    text = read(npvc_path)

    old_should_hide = (
        "    private boolean shouldHideAviumLockscreenNotifications() {\n"
        "        return mCustomLockscreenClockManager != null\n"
        "                && mCustomLockscreenClockManager.isEnabled()\n"
        "                && isKeyguardShowing()\n"
        "                && mExpandedFraction <= 0f\n"
        "                && !isTracking();\n"
        "    }"
    )
    new_should_hide = (
        "    private boolean isAviumLockscreenShadeCollapsed() {\n"
        "        if (!isKeyguardShowing() || isTracking()) {\n"
        "            return false;\n"
        "        }\n"
        "        // On keyguard mExpandedFraction is often 1.0 while the shade is visually collapsed.\n"
        "        // Match SharedNotificationContainerViewModel.isOnLockscreenWithoutShade instead.\n"
        "        final float lockscreenShadeExpansion =\n"
        "                mShadeRepository.getLockscreenShadeExpansion().getValue();\n"
        "        return lockscreenShadeExpansion <= 0f\n"
        "                && !mQsController.getExpanded()\n"
        "                && mQsController.getLockscreenShadeDragProgress() <= 0f;\n"
        "    }\n\n"
        "    private boolean shouldHideAviumLockscreenNotifications() {\n"
        "        return mCustomLockscreenClockManager != null\n"
        "                && mCustomLockscreenClockManager.isEnabled()\n"
        "                && isAviumLockscreenShadeCollapsed();\n"
        "    }"
    )
    if old_should_hide in text:
        text = text.replace(old_should_hide, new_should_hide, 1)

    old_apply = (
        "        if (shouldHideAviumLockscreenNotifications()) {\n"
        "            mNotificationStackScrollLayoutController.setMaxDisplayedNotifications(0);\n"
        "            mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                    0f, \"Avium custom lockscreen collapsed\");\n"
        "            nssl.setVisibility(View.INVISIBLE);\n"
        "            nssl.setAlpha(0f);\n"
        "        } else if (isKeyguardShowing() || mBarState == StatusBarState.SHADE_LOCKED) {\n"
        "            mNotificationStackScrollLayoutController.setMaxDisplayedNotifications(-1);\n"
        "            if (mExpandedFraction > 0f || isTracking()\n"
        "                    || mQsController.getLockscreenShadeDragProgress() > 0f) {\n"
        "                mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                        1f, \"Avium custom lockscreen shade open\");\n"
        "            }\n"
        "            nssl.setVisibility(View.VISIBLE);\n"
        "            if (mSplitShadeEnabled) {\n"
        "                mQsController.setClippingBounds();\n"
        "            }\n"
        "        }"
    )
    new_apply = (
        "        if (shouldHideAviumLockscreenNotifications()) {\n"
        "            mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                    0f, \"Avium custom lockscreen collapsed\");\n"
        "            nssl.setVisibility(View.INVISIBLE);\n"
        "            nssl.setAlpha(0f);\n"
        "        } else {\n"
        "            // Always restore when not hiding — including unlocked SHADE. The previous\n"
        "            // KEYGUARD/SHADE_LOCKED-only branch left mMaxAlphaForKeyguard=0 after unlock,\n"
        "            // so landscape split shade showed an empty right panel (NSSL alpha stayed 0).\n"
        "            mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                    1f, \"Avium custom lockscreen shade open\");\n"
        "            nssl.setVisibility(View.VISIBLE);\n"
        "            if (nssl.getAlpha() == 0f) {\n"
        "                nssl.setAlpha(1f);\n"
        "            }\n"
        "            if (mSplitShadeEnabled) {\n"
        "                mQsController.setClippingBounds();\n"
        "            }\n"
        "        }"
    )
    if old_apply in text:
        text = text.replace(old_apply, new_apply, 1)

    # Idempotent upgrade if v2 body already applied with the buggy KEYGUARD-only restore.
    buggy_restore = (
        "        } else if (isKeyguardShowing() || mBarState == StatusBarState.SHADE_LOCKED) {\n"
        "            if (!isAviumLockscreenShadeCollapsed()) {\n"
        "                mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                        1f, \"Avium custom lockscreen shade open\");\n"
        "            }\n"
        "            nssl.setVisibility(View.VISIBLE);\n"
        "            if (mSplitShadeEnabled) {\n"
        "                mQsController.setClippingBounds();\n"
        "            }\n"
        "        }"
    )
    fixed_restore = (
        "        } else {\n"
        "            // Always restore when not hiding — including unlocked SHADE. The previous\n"
        "            // KEYGUARD/SHADE_LOCKED-only branch left mMaxAlphaForKeyguard=0 after unlock,\n"
        "            // so landscape split shade showed an empty right panel (NSSL alpha stayed 0).\n"
        "            mNotificationStackScrollLayoutController.setMaxAlphaForKeyguard(\n"
        "                    1f, \"Avium custom lockscreen shade open\");\n"
        "            nssl.setVisibility(View.VISIBLE);\n"
        "            if (nssl.getAlpha() == 0f) {\n"
        "                nssl.setAlpha(1f);\n"
        "            }\n"
        "            if (mSplitShadeEnabled) {\n"
        "                mQsController.setClippingBounds();\n"
        "            }\n"
        "        }"
    )
    if buggy_restore in text:
        text = text.replace(buggy_restore, fixed_restore, 1)
        print(f"[artistos-avium-sui] upgraded {npvc_path.name} Avium NSSL alpha restore for unlocked SHADE")

    clip_old = (
        "            nssl.setVisibility(View.VISIBLE);\n"
        "        }\n"
        "    }\n\n"
        "    @Override\n"
        "    public boolean isExpanded() {"
    )
    clip_new = (
        "            nssl.setVisibility(View.VISIBLE);\n"
        "            if (mSplitShadeEnabled) {\n"
        "                mQsController.setClippingBounds();\n"
        "            }\n"
        "        }\n"
        "    }\n\n"
        "    @Override\n"
        "    public boolean isExpanded() {"
    )
    if clip_old in text and "setClippingBounds" not in text.split("applyAviumLockscreenNotificationState", 1)[-1][:800]:
        text = text.replace(clip_old, clip_new, 1)

    touch_anchor = (
        "            if (mAlternateBouncerInteractor.isVisibleState()) {\n"
        "                mShadeLog.d(\"onTouch: alternate bouncer visible; ignoring touch\");\n"
        "                // never send touches to shade if the alternate bouncer is showing\n"
        "                return false;\n"
        "            }\n\n"
        "            if (event.getAction() == MotionEvent.ACTION_DOWN) {"
    )
    touch_block = (
        "            if (mAlternateBouncerInteractor.isVisibleState()) {\n"
        "                mShadeLog.d(\"onTouch: alternate bouncer visible; ignoring touch\");\n"
        "                // never send touches to shade if the alternate bouncer is showing\n"
        "                return false;\n"
        "            }\n\n"
        "            if (mCustomLockscreenClockManager != null\n"
        "                    && mCustomLockscreenClockManager.handleCapsuleTouch(\n"
        "                            event, () -> mCustomLockscreenClockManager.expandLockscreenShade())) {\n"
        "                return true;\n"
        "            }\n\n"
        "            if (event.getAction() == MotionEvent.ACTION_DOWN) {"
    )
    if touch_anchor in text and "handleCapsuleTouch" not in text:
        text = text.replace(touch_anchor, touch_block, 1)

    runnable_anchor = (
        "        mLockscreenShadeTransitionController = lockscreenShadeTransitionController;\n"
        "        dynamicPrivacyController.addListener(this::onDynamicPrivacyChanged);"
    )
    runnable_block = (
        "        mLockscreenShadeTransitionController = lockscreenShadeTransitionController;\n"
        "        if (mCustomLockscreenClockManager != null) {\n"
        "            mCustomLockscreenClockManager.setExpandLockscreenShadeRunnable(() -> {\n"
        "                if (isKeyguardShowing()) {\n"
        "                    mLockscreenShadeTransitionController.goToLockedShade(\n"
        "                            /* expandedView= */ null, /* needsQSAnimation= */ true);\n"
        "                } else {\n"
        "                    expandToNotifications();\n"
        "                }\n"
        "            });\n"
        "        }\n"
        "        dynamicPrivacyController.addListener(this::onDynamicPrivacyChanged);"
    )
    if runnable_anchor in text and "setExpandLockscreenShadeRunnable" not in text:
        text = text.replace(runnable_anchor, runnable_block, 1)

    if text != read(npvc_path):
        write(npvc_path, text)
        print(f"[artistos-avium-sui] fixed {npvc_path.name} lockscreen notification state v2")


def install_notification_icons_section(source: Path) -> None:
    snippet = SNIPPETS / "NotificationIconsSection.kt"
    dst = source / (
        "frameworks/base/packages/SystemUI/src/org/avium/systemui/lockscreen/sections/"
        "NotificationIconsSection.kt"
    )
    if snippet.is_file():
        shutil.copy2(snippet, dst)
        print(f"[artistos-avium-sui] installed {dst.name} from snippet")


def patch_reference_sysui_component(source: Path) -> None:
    path = sui_path(source, "com/android/systemui/dagger/ReferenceSysUIComponent.java")
    if not path.is_file():
        print("[artistos-avium-sui] skip ReferenceSysUIComponent (missing)")
        return
    text = read(path)
    if "AviumSystemUIModule" in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return
    if "import org.avium.systemui.di.AviumSystemUIModule;\n" not in text:
        anchor = "import dagger.Subcomponent;\n"
        text = text.replace(
            anchor,
            anchor + "import org.avium.systemui.di.AviumSystemUIModule;\n",
            1,
        )
    anchor = "        DependencyProvider.class,\n"
    block = (
        "        DependencyProvider.class,\n"
        f"        AviumSystemUIModule.class, // {MARKER}\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: ReferenceSysUIComponent modules anchor missing")
    write(path, text.replace(anchor, block, 1))


def patch_doze_module_avium(source: Path) -> None:
    path = sui_path(source, "com/android/systemui/doze/dagger/DozeModule.java")
    if not path.is_file():
        print("[artistos-avium-sui] skip DozeModule (missing)")
        return
    text = read(path)
    if "AviumAodDozePart" in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return
    if "import org.avium.systemui.aod.AviumAodDozePart;\n" not in text:
        anchor = "import com.android.systemui.statusbar.phone.DozeParameters;\n"
        text = text.replace(
            anchor,
            anchor + "import org.avium.systemui.aod.AviumAodDozePart;\n",
            1,
        )
    for anchor, block in (
        (
            "            DozeSuppressor dozeSuppressor, DozeTransitionListener dozeTransitionListener) {\n",
            "            DozeSuppressor dozeSuppressor, DozeTransitionListener dozeTransitionListener,\n"
            "            AviumAodDozePart aviumAodDozePart) {\n",
        ),
        (
            "            DozeSuppressor dozeSuppressor, DozeTransitionListener dozeTransitionListener,\n"
            "            AviumAodDozePart aviumAodDozePart) {\n",
            None,
        ),
    ):
        if block is None:
            continue
        if anchor in text:
            text = text.replace(anchor, block, 1)
            break
    else:
        raise SystemExit(f"{path}: DozeModule parts signature anchor missing")
    insert_anchor = "        parts.add(dozeTransitionListener);\n\n        if (Flags.enableMinmode()) {"
    insert = (
        "        parts.add(dozeTransitionListener);\n"
        f"        parts.add(aviumAodDozePart); // {MARKER}\n\n"
        "        if (Flags.enableMinmode()) {"
    )
    if insert_anchor not in text:
        raise SystemExit(f"{path}: DozeModule parts list anchor missing")
    write(path, text.replace(insert_anchor, insert, 1))


def patch_doze_parameters_avium(source: Path) -> None:
    path = sui_path(source, "com/android/systemui/statusbar/phone/DozeParameters.java")
    if not path.is_file():
        print("[artistos-avium-sui] skip DozeParameters (missing)")
        return
    text = read(path)
    if "mAviumAodController" in text:
        print(f"[artistos-avium-sui] skip {path.name} (already patched)")
        return
    if "import org.avium.systemui.aod.AviumAodController;\n" not in text:
        anchor = "import com.android.systemui.util.settings.SecureSettings;\n"
        text = text.replace(
            anchor,
            anchor + "import org.avium.systemui.aod.AviumAodController;\n",
            1,
        )
    text = text.replace(
        "    private final Optional<MinModeManager> mMinModeManager;\n",
        "    private final Optional<MinModeManager> mMinModeManager;\n"
        "    private final AviumAodController mAviumAodController;\n",
        1,
    )
    ctor_anchor = "            Optional<MinModeManager> minModeManager) {\n"
    ctor_block = (
        "            Optional<MinModeManager> minModeManager,\n"
        "            AviumAodController aviumAodController) {\n"
    )
    if ctor_anchor not in text:
        raise SystemExit(f"{path}: DozeParameters ctor anchor missing")
    text = text.replace(ctor_anchor, ctor_block, 1)
    init_anchors = (
        (
            "        mMinModeManager = minModeManager;\n\n"
            "        if (DisplayComponentRepositoryFlag.INSTANCE.isEagerInitializationEnabled()) {",
            "        mMinModeManager = minModeManager;\n"
            "        mAviumAodController = aviumAodController;\n\n"
            "        if (DisplayComponentRepositoryFlag.INSTANCE.isEagerInitializationEnabled()) {",
        ),
        (
            "        mMinModeManager = minModeManager;\n\n        keyguardUpdateMonitor.registerCallback",
            "        mMinModeManager = minModeManager;\n"
            "        mAviumAodController = aviumAodController;\n\n"
            "        keyguardUpdateMonitor.registerCallback",
        ),
    )
    for init_anchor, init_block in init_anchors:
        if init_anchor in text:
            text = text.replace(init_anchor, init_block, 1)
            break
    else:
        raise SystemExit(f"{path}: DozeParameters init anchor missing")

    old_always_on = """    public boolean getAlwaysOn() {
        return ((mAmbientDisplayConfiguration.alwaysOnEnabled(mUserTracker.getUserId())
                || mScreenOffPeekActive)
                && !mBatteryController.isAodPowerSave())
                || isMinModeActive();
    }"""
    new_always_on = f"""    public boolean getAlwaysOn() {{
        return isAviumAodAllowed(
                ((mAmbientDisplayConfiguration.alwaysOnEnabled(mUserTracker.getUserId())
                        || mScreenOffPeekActive)
                        && !mBatteryController.isAodPowerSave())
                        || isMinModeActive());
    }}

    private boolean isAviumAodAllowed(boolean baseAlwaysOn) {{
        return mAviumAodController == null || mAviumAodController.isAodAllowed(baseAlwaysOn);
    }}"""
    if old_always_on not in text:
        raise SystemExit(f"{path}: getAlwaysOn anchor missing")
    write(path, text.replace(old_always_on, new_always_on, 1))


def patch_custom_lockscreen_repository_init(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/org/avium/systemui/lockscreen/"
        "CustomLockscreenRepository.kt"
    )
    if not path.is_file():
        return
    text = read(path)
    if "updateState()" in text.split("init {", 1)[-1][:200]:
        return
    text = text.replace(
        "        context.registerReceiver(settingsChangedReceiver, filter, Context.RECEIVER_EXPORTED)\n"
        "    }",
        "        context.registerReceiver(settingsChangedReceiver, filter, Context.RECEIVER_EXPORTED)\n"
        "        updateState()\n"
        "    }",
        1,
    )
    write(path, text)
    print(f"[artistos-avium-sui] patched {path.name} init updateState")


def _run_step(name: str, fn, source: Path) -> None:
    try:
        fn(source)
    except SystemExit as exc:
        print(f"[artistos-avium-sui] WARN {name}: {exc}")
    except Exception as exc:  # noqa: BLE001 — keep apply going on Voltage drift
        print(f"[artistos-avium-sui] WARN {name}: {exc}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")

    if not lockscreen_port_enabled():
        print(
            "[artistos-avium-sui] skip Avium lockscreen/AOD port "
            "(set AURORA_AVIUM_LOCKSCREEN=1 to enable)"
        )
        return

    org_src = AURORA_ORG if AURORA_ORG.is_dir() else (
        AVIUM_UI / "android_frameworks_base/packages/SystemUI/src/org/avium"
    )
    org_dst = source / "frameworks/base/packages/SystemUI/src/org/avium"
    _run_step("sync org/avium", lambda s: sync_tree(org_src, org_dst, "org/avium"), source)
    _run_step("lockscreen module", fix_avium_lockscreen_module, source)
    _run_step("notification icons", install_notification_icons_section, source)
    _run_step("lockscreen repository", patch_custom_lockscreen_repository_init, source)
    _run_step("keyguard blueprints", install_aurora_keyguard_blueprints, source)
    _run_step("notification sections", fix_custom_lockscreen_notification_sections, source)
    _run_step("hide cards", patch_shared_notification_hide_cards, source)
    _run_step("avium resources", sync_avium_resources, source)
    _run_step("font stubs", sync_font_stubs, source)
    _run_step("lyric sources", copy_standalone_sources, source)
    _run_step("lyric controller", patch_lyric_view_controller, source)

    _run_step("status bar layout", patch_status_bar_layout, source)
    _run_step("scrim", patch_scrim_controller, source)
    _run_step("scrim callback", patch_scrim_controller_property_callback, source)
    _run_step("reference sysui", patch_reference_sysui_component, source)
    _run_step("doze module", patch_doze_module_avium, source)
    _run_step("doze parameters", patch_doze_parameters_avium, source)
    _run_step("blueprint interactor", patch_keyguard_blueprint_interactor, source)
    _run_step("SBKVM", patch_status_bar_keyguard_view_manager, source)
    _run_step("SBKVM music", patch_sbkvm_music_property_callback, source)
    _run_step("NPVC", patch_notification_panel_view_controller, source)
    _run_step("lockscreen notif state", patch_avium_lockscreen_notification_state, source)
    _run_step("lockscreen notif v2", fix_avium_lockscreen_notification_state_v2, source)
    _run_step("heads up", patch_heads_up_appearance_controller, source)
    _run_step("collapsed status bar", patch_collapsed_status_bar_fragment, source)
    print("[artistos-avium-sui] apply_avium_systemui.py done")


if __name__ == "__main__":
    main()
