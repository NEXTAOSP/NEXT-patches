#!/usr/bin/env python3
"""Build the Nekoha Shizuku (猫羽雫) Prism theme pack from the reference Xiaomi themes.

Outputs:
  1. Source directory: vendor/auroraos/prism-studio/prism-studio/themes/nekoha-shizuku/
  2. Standalone pack:  nekoha-shizuku.prism
  3. Bundled asset:    vendor/auroraos/prism-studio/bundled-themes/nekoha-shizuku.prism
"""

from __future__ import annotations

import hashlib
import io
import json
import re
import shutil
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
HYPEROS_MTZ = ROOT / "猫羽雫 澎湃 300 以上系统使用.exe"
THEME_DIR = ROOT / "vendor/auroraos/prism-studio/prism-studio/themes/nekoha-shizuku"
BUNDLED_PRISM = ROOT / "vendor/auroraos/prism-studio/bundled-themes/nekoha-shizuku.prism"
ROOT_PRISM = ROOT / "nekoha-shizuku.prism"

PKG_RE = re.compile(r"^[a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z][a-zA-Z0-9_]*)+$")

# Map MIUI/HyperOS app icon package names to additional AOSP / AuroraAOSP / Google package aliases
AOSP_LAUNCHER_ALIASES: dict[str, list[str]] = {
    "com.android.contacts.activities.TwelveKeyDialer": [
        "com.android.dialer",
        "com.google.android.dialer",
    ],
    "com.android.mms": [
        "com.android.messaging",
        "com.google.android.apps.messaging",
    ],
    "com.android.thememanager": [
        "org.prismengine.studio",
    ],
    "com.android.fileexplorer": [
        "com.android.documentsui",
        "com.google.android.documentsui",
    ],
    "com.android.browser": [
        "org.chromium.chrome",
        "org.mozilla.firefox",
    ],
    "com.android.calendar": [
        "com.google.android.calendar",
    ],
    "com.android.deskclock": [
        "com.google.android.deskclock",
    ],
    "com.android.camera": [
        "org.lineageos.aperture",
        "com.google.android.GoogleCamera",
    ],
    "com.miui.gallery": [
        "com.android.gallery3d",
        "com.google.android.apps.photos",
    ],
    "com.miui.calculator": [
        "com.android.calculator2",
        "com.google.android.calculator",
    ],
    "com.miui.notes": [
        "com.google.android.keep",
    ],
    "com.miui.weather2": [
        "org.omnirom.omnijaws",
    ],
    "com.android.soundrecorder": [
        "com.google.android.apps.recorder",
    ],
}

# Map HyperOS com.android.systemui / miui.systemui.plugin drawables -> real AOSP SystemUI drawables
SYSTEMUI_ICON_MAP: list[tuple[str, str, str]] = [
    # (module, source_basename, aosp_key)
    ("com.android.systemui", "ic_sysbar_back.png", "com.android.systemui/ic_sysbar_back"),
    ("com.android.systemui", "ic_sysbar_home.png", "com.android.systemui/ic_sysbar_home"),
    ("com.android.systemui", "ic_sysbar_home.png", "com.android.systemui/ic_sysbar_home_quick_step"),
    ("com.android.systemui", "ic_sysbar_recent.png", "com.android.systemui/ic_sysbar_recent"),
    ("com.android.systemui", "ic_brightness_high.png", "com.android.systemui/ic_brightness_full"),
    ("com.android.systemui", "ic_brightness_high.png", "com.android.systemui/ic_brightness"),
    ("com.android.systemui", "ic_brightness_low.png", "com.android.systemui/ic_brightness_low"),
    ("com.android.systemui", "ic_brightness_low.png", "com.android.systemui/ic_brightness_medium"),
    ("com.android.systemui", "ic_cc_qs_auto_brightness_on.png", "com.android.systemui/ic_qs_autobrightness"),
    ("com.android.systemui", "ic_cc_qs_settings.png", "com.android.systemui/ic_qs_footer_settings"),
    ("com.android.systemui", "ic_cc_qs_quiet_on.png", "com.android.systemui/ic_qs_dnd_on"),
    ("com.android.systemui", "ic_cc_qs_wifi_off.png", "com.android.systemui/ic_qs_wifi_disconnected"),
    ("com.android.systemui", "stat_sys_nfc.png", "com.android.systemui/ic_qs_nfc"),
    ("com.android.systemui", "stat_sys_no_sim.png", "com.android.systemui/ic_qs_no_sim"),
    ("com.android.systemui", "ic_cc_qs_airplane_on.png", "com.android.systemui/stat_sys_airplane_mode"),
    ("com.android.systemui", "stat_sys_quiet_mode.png", "com.android.systemui/stat_sys_dnd"),
    ("com.android.systemui", "stat_sys_headset.png", "com.android.systemui/stat_sys_headset"),
    ("com.android.systemui", "stat_sys_headset.png", "com.android.systemui/stat_sys_headset_mic"),
    ("com.android.systemui", "stat_sys_hotspot_signal_5.png", "com.android.systemui/stat_sys_hotspot"),
    ("com.android.systemui", "stat_sys_ringer_silent.png", "com.android.systemui/stat_sys_ringer_silent"),
    ("com.android.systemui", "ic_cc_qs_bluetooth_on.png", "com.android.systemui/stat_sys_data_bluetooth_connected"),
    ("miui.systemui.plugin", "ic_miui_volume_media.png", "com.android.systemui/ic_volume_media"),
    ("miui.systemui.plugin", "ic_miui_volume_media_mute.png", "com.android.systemui/ic_volume_media_mute"),
    ("com.android.systemui", "stat_sys_ringer_silent.png", "com.android.systemui/ic_volume_ringer_mute"),
]


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def to_webp(raw: bytes, max_dim: int | None = None, quality: int = 88) -> bytes:
    with Image.open(io.BytesIO(raw)) as im:
        im = im.convert("RGBA")
        if max_dim and max(im.size) > max_dim:
            im.thumbnail((max_dim, max_dim), Image.Resampling.LANCZOS)
        buf = io.BytesIO()
        im.save(buf, format="WEBP", quality=quality, method=4)
        return buf.getvalue()


def make_qs_header_from_wallpaper(raw_jpg: bytes) -> bytes:
    """Crop the top/character-upper region of the Nekoha Shizuku wallpaper into a 1080x420 QS header."""
    with Image.open(io.BytesIO(raw_jpg)) as im:
        im = im.convert("RGB")
        w, h = im.size
        # Character face/ears sit around 32%-60% height of the 1080x2400 wallpaper
        crop_h = int(w * 420 / 1080)
        top = max(0, min(h - crop_h, int(h * 0.30)))
        cropped = im.crop((0, top, w, top + crop_h)).resize((1080, 420), Image.Resampling.LANCZOS)
        buf = io.BytesIO()
        cropped.save(buf, format="WEBP", quality=88, method=4)
        return buf.getvalue()


def add_resource(resources: dict[str, bytes], data: bytes, ext: str) -> str:
    path = f"resources/{sha256_hex(data)}.{ext}"
    resources[path] = data
    return path


def read_inner_zip(outer: ZipFile, name: str) -> ZipFile:
    return ZipFile(io.BytesIO(outer.read(name)))


def find_by_basename(inner: ZipFile, basename: str) -> bytes | None:
    # Prefer xxhdpi / nxhdpi
    candidates = [n for n in inner.namelist() if n.endswith("/" + basename) or n == basename]
    if not candidates:
        return None
    candidates.sort(key=lambda p: (0 if "xxhdpi" in p else (1 if "nxhdpi" in p else 2), len(p)))
    return inner.read(candidates[0])


def write_json(path: Path, obj: object) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def main() -> None:
    if not HYPEROS_MTZ.is_file():
        raise SystemExit(f"Missing reference theme: {HYPEROS_MTZ}")

    resources: dict[str, bytes] = {}
    launcher_icons: dict[str, str] = {}
    system_icons: dict[str, str] = {}
    clock_widget_digits: dict[str, str] = {}
    lockscreen_digits: dict[str, str] = {}
    aod_frames: list[str] = []
    aod_digits: dict[str, str] = {}
    udfps_frames: list[str] = []

    with ZipFile(HYPEROS_MTZ) as mtz:
        # 1. Wallpapers (home + lockscreen; Xiaomi sometimes names PNG files as .jpg, so encode to genuine WebP)
        home_wp_raw = mtz.read("wallpaper/default_wallpaper.jpg")
        lock_wp_raw = mtz.read("wallpaper/default_lock_wallpaper.jpg")
        home_wp_path = add_resource(resources, to_webp(home_wp_raw, quality=94), "webp")
        lock_wp_path = add_resource(resources, to_webp(lock_wp_raw, quality=94), "webp")

        # Also extract secondary lockscreen art bg_1.jpg if distinct for QS header / lockscreen
        qs_header_path = add_resource(resources, make_qs_header_from_wallpaper(home_wp_raw), "webp")

        # 2. Boot animation (48 frames, 1080x2400 @ 24fps)
        bootanim_raw = mtz.read("boots/bootanimation.zip")
        bootanim_path = add_resource(resources, bootanim_raw, "zip")

        # 3. App icons (all 142 icons -> 256px WebP + AOSP package aliases)
        with read_inner_zip(mtz, "icons") as iz:
            for entry_name in sorted(iz.namelist()):
                if not entry_name.endswith(".png"):
                    continue
                bn = Path(entry_name).name
                pkg = bn[:-4]
                if not PKG_RE.match(pkg):
                    continue
                webp_bytes = to_webp(iz.read(entry_name), max_dim=256, quality=86)
                res_path = add_resource(resources, webp_bytes, "webp")
                launcher_icons[pkg] = res_path
                for alias in AOSP_LAUNCHER_ALIASES.get(pkg, ()):
                    launcher_icons.setdefault(alias, res_path)

        # 4. SystemUI + Control Center icons & UDFPS fingerprint icon
        with read_inner_zip(mtz, "com.android.systemui") as sysui_z, read_inner_zip(
            mtz, "miui.systemui.plugin"
        ) as plugin_z:
            mod_map = {
                "com.android.systemui": sysui_z,
                "miui.systemui.plugin": plugin_z,
            }
            for mod_name, src_bn, aosp_key in SYSTEMUI_ICON_MAP:
                raw = find_by_basename(mod_map[mod_name], src_bn)
                if raw is None:
                    continue
                webp_bytes = to_webp(raw, max_dim=192, quality=90)
                system_icons[aosp_key] = add_resource(resources, webp_bytes, "webp")

            # UDFPS icon + circle glow frames
            finger_main = find_by_basename(sysui_z, "finger_image_normal.png")
            udfps_icon_path = add_resource(resources, to_webp(finger_main, max_dim=256, quality=92), "webp") if finger_main else None
            for fn in ("finger_image_normal.png", "finger_image_light.png", "finger_circle_image_normal.png", "finger_circle_image_light.png"):
                raw = find_by_basename(sysui_z, fn)
                if raw is not None:
                    udfps_frames.append(add_resource(resources, to_webp(raw, max_dim=256, quality=90), "webp"))

        # 5. Desktop 4x2 clock widget (clock_2x4)
        with read_inner_zip(mtz, "clock_2x4") as cz:
            cw_bg_raw = cz.read("1.png")
            cw_bg_path = add_resource(resources, to_webp(cw_bg_raw, max_dim=1027, quality=90), "webp")
            for d in range(10):
                raw = cz.read(f"time/time_{d}.png")
                clock_widget_digits[str(d)] = add_resource(resources, to_webp(raw, max_dim=180, quality=92), "webp")
            clock_widget_digits["colon"] = add_resource(
                resources, to_webp(cz.read("time/time_dot.png"), max_dim=180, quality=92), "webp"
            )

        # 6. Lockscreen custom digits + accent sticker (lockscreen/advance/)
        with read_inner_zip(mtz, "lockscreen") as lz:
            for d in range(10):
                p = f"advance/time_{d}.png"
                if p in lz.namelist():
                    lockscreen_digits[str(d)] = add_resource(resources, to_webp(lz.read(p), max_dim=220, quality=92), "webp")
            if "advance/time_dot.png" in lz.namelist():
                lockscreen_digits["colon"] = add_resource(
                    resources, to_webp(lz.read("advance/time_dot.png"), max_dim=220, quality=92), "webp"
                )
            lockscreen_accent_path = (
                add_resource(resources, to_webp(lz.read("advance/zz.png"), max_dim=512, quality=88), "webp")
                if "advance/zz.png" in lz.namelist()
                else None
            )

        # 7. AOD animated WebP frames (sample 36 smooth frames out of 120) + AOD digits
        with read_inner_zip(mtz, "aod") as az:
            for d in range(10):
                p = f"content/d_{d}.png"
                if p in az.namelist():
                    aod_digits[str(d)] = add_resource(resources, to_webp(az.read(p), max_dim=160, quality=90), "webp")
            if "content/d_dot.png" in az.namelist():
                aod_digits["colon"] = add_resource(
                    resources, to_webp(az.read("content/d_dot.png"), max_dim=160, quality=90), "webp"
                )
            frame_entries = []
            for n in az.namelist():
                m = re.match(r"content/img/bg_(\d+)\.webp$", n)
                if m:
                    frame_entries.append((int(m.group(1)), n))
            frame_entries.sort(key=lambda x: x[0])
            target_frames = 36
            if frame_entries:
                for i in range(target_frames):
                    idx = round(i * (len(frame_entries) - 1) / max(1, target_frames - 1))
                    _, entry_name = frame_entries[idx]
                    aod_frames.append(add_resource(resources, to_webp(az.read(entry_name), max_dim=480, quality=82), "webp"))

    # Clean and write theme source directory
    if THEME_DIR.exists():
        shutil.rmtree(THEME_DIR)
    THEME_DIR.mkdir(parents=True, exist_ok=True)

    # manifest.json
    manifest = {
        "id": "nekoha-shizuku",
        "name": "猫羽雫 · Nekoha Shizuku",
        "version": 1,
        "engineMinVersion": 1,
        "formatVersion": 1,
        "capabilities": [
            "archetype.layout.v1",
            "motion.vm.v1",
            "editor.properties.v1",
            "system.icons.v1",
            "system.qs_header.v1",
            "system.udfps.v1",
            "system.wallpaper.v1",
            "system.lockscreen.v1",
            "system.glass.v1",
            "system.motion.v1",
            "system.volume_panel.v1",
            "system.power_menu.v1",
            "system.battery_bar.v1",
            "system.cutout_ring.v1",
            "system.dynamic_bar.v1",
            "system.bootanimation.v1",
            "system.aod.v1",
            "system.clock_widget.v1",
        ],
        "author": "AuroraAOSP (ref: 轻雨陌落)",
        "license": "Personal-Reference-Theme",
    }
    write_json(THEME_DIR / "manifest.json", manifest)

    # tokens.json (Nekoha Shizuku signature pastel ice-blue palette)
    tokens = {
        "palette": "Exact",
        "seed": "#82C0F9",
        "roles": {
            "primary": "#4E8FED",
            "onPrimary": "#FFFFFF",
            "background": "#EDF6FF",
            "onBackground": "#142235",
            "surface": "#F7FBFF",
            "onSurface": "#16263A",
            "surfaceVariant": "#DCEEFF",
            "onSurfaceVariant": "#456484",
        },
        "darkRoles": {
            "primary": "#82C0F9",
            "onPrimary": "#0A1F36",
            "background": "#0C1520",
            "onBackground": "#E6F2FF",
            "surface": "#132030",
            "onSurface": "#E6F2FF",
            "surfaceVariant": "#1D3148",
            "onSurfaceVariant": "#9FC6EC",
        },
        "corner": 22,
        "gap": 6,
        "outerPadding": 14,
        "pivotTitleSize": 44,
        "headingWeight": 600,
        "tileTrackHeight": 64,
        "tilePressedCorner": 18,
        "showSectionHeading": True,
        "label": "Nyano",
    }
    write_json(THEME_DIR / "tokens.json", tokens)

    # archetype.json (smooth rounded cards + HyperSmooth controls + custom nekoha_sheen shader)
    hyperos_arch = json.loads(
        (ROOT / "vendor/auroraos/prism-studio/prism-studio/themes/hyperos-miuix/archetype.json").read_text(encoding="utf-8")
    )
    hyperos_arch["shaders"] = {
        "surface": "nekoha_sheen",
        "capsule": "nekoha_sheen",
    }
    write_json(THEME_DIR / "archetype.json", hyperos_arch)

    # motion.json
    motion = {
        "channels": {
            "ScaleX": "1 - .022 * press",
            "ScaleY": "1 - .022 * press",
        }
    }
    write_json(THEME_DIR / "motion.json", motion)

    # properties.json (user-customizable parameters inside Prism Studio)
    properties = [
        {
            "id": "palette",
            "label": "配色模式",
            "target": "tokens.palette",
            "type": "Choice",
            "default": "Exact",
            "options": ["Exact", "Seed", "Dynamic", "Oled"],
            "group": "配色",
        },
        {
            "id": "seed",
            "label": "猫羽雫冰蓝强调色",
            "target": "tokens.seed",
            "type": "Color",
            "default": "#82C0F9",
            "group": "配色",
        },
        {
            "id": "corner",
            "label": "卡片圆角",
            "target": "tokens.corner",
            "type": "Integer",
            "default": 22,
            "min": 8,
            "max": 32,
            "step": 2,
            "unit": "dp",
            "group": "形状",
        },
        {
            "id": "gap",
            "label": "卡片间距",
            "target": "tokens.gap",
            "type": "Integer",
            "default": 6,
            "min": 0,
            "max": 16,
            "step": 1,
            "unit": "dp",
            "group": "间距",
        },
        {
            "id": "section_heading",
            "label": "显示分组标题",
            "target": "tokens.showSectionHeading",
            "type": "Toggle",
            "default": True,
            "group": "外观",
        },
    ]
    write_json(THEME_DIR / "properties.json", properties)

    # shaders/nekoha_sheen.agsl (pastel ice-blue pearl rim sheen)
    shader_path = THEME_DIR / "shaders/nekoha_sheen.agsl"
    shader_path.parent.mkdir(parents=True, exist_ok=True)
    shader_path.write_text(
        """// SPDX-License-Identifier: Apache-2.0
// Nekoha Shizuku pastel ice-blue pearl sheen shader for Prism Engine.
uniform shader content;
uniform float2 resolution;
uniform float press;
uniform float4 accentColor;

half4 main(float2 fragCoord) {
    half4 base = content.eval(fragCoord);
    if (base.a <= 0.001) return base;
    float2 uv = fragCoord / max(resolution, float2(1.0));
    float topRim = smoothstep(0.22, 0.0, uv.y) * 0.10;
    float pearl = exp(-length((uv - float2(0.82, 0.14)) * float2(1.6, 2.4)) * 2.2) * 0.06;
    float pressGlow = press * 0.06;
    half3 iceTint = mix(half3(0.86, 0.95, 1.0), half3(accentColor.rgb), half(0.45));
    half3 rgb = clamp(base.rgb + iceTint * half(topRim + pearl + pressGlow) * base.a, half3(0.0), half3(1.0));
    return half4(rgb, base.a);
}
""",
        encoding="utf-8",
    )

    # Per-app overrides (matching Xiaomi com.android.settings, contacts/dialer, mms/messaging, systemui, launcher3)
    app_overrides = {
        "com.android.settings": {
            "palette": "Exact",
            "seed": "#82C0F9",
            "roles": {
                "primary": "#4E8FED",
                "onPrimary": "#FFFFFF",
                "background": "#EFF7FF",
                "onBackground": "#142235",
                "surface": "#FFFFFF",
                "onSurface": "#142235",
                "surfaceVariant": "#DFF0FF",
                "onSurfaceVariant": "#456484",
            },
            "darkRoles": {
                "primary": "#82C0F9",
                "onPrimary": "#0B2038",
                "background": "#0C1520",
                "onBackground": "#E6F2FF",
                "surface": "#142232",
                "onSurface": "#E6F2FF",
                "surfaceVariant": "#1E334B",
                "onSurfaceVariant": "#9FC6EC",
            },
            "corner": 22,
        },
        "com.android.contacts": {
            "palette": "Seed",
            "seed": "#34BDE2",
            "corner": 20,
        },
        "com.android.dialer": {
            "palette": "Seed",
            "seed": "#34BDE2",
            "corner": 20,
        },
        "com.android.mms": {
            "palette": "Seed",
            "seed": "#34BDE2",
            "roles": {
                "primary": "#34BDE2",
                "surfaceVariant": "#BEE8FB",
            },
            "corner": 20,
        },
        "com.android.messaging": {
            "palette": "Seed",
            "seed": "#34BDE2",
            "roles": {
                "primary": "#34BDE2",
                "surfaceVariant": "#BEE8FB",
            },
            "corner": 20,
        },
        "com.android.systemui": {
            "palette": "Seed",
            "seed": "#82C0F9",
            "corner": 24,
        },
        "com.android.launcher3": {
            "palette": "Seed",
            "seed": "#82C0F9",
            "corner": 22,
        },
        "org.prismengine.studio": {
            "palette": "Exact",
            "seed": "#82C0F9",
            "corner": 22,
        },
    }
    for pkg, obj in app_overrides.items():
        write_json(THEME_DIR / "apps" / pkg / "tokens.json", obj)

    # System channel documents
    write_json(
        THEME_DIR / "system/wallpaper.json",
        {
            "home": home_wp_path,
            "lock": lock_wp_path,
        },
    )
    write_json(
        THEME_DIR / "system/icons.json",
        {
            "system": system_icons,
            "launcher": launcher_icons,
            "iconScale": 0.94,
            "iconBackgroundColor": "#EBF6FF",
        },
    )
    write_json(
        THEME_DIR / "system/qs_header.json",
        {
            "image": qs_header_path,
            "heightDp": 164,
            "scrimAlpha": 0.22,
            "blurRadiusDp": 0.0,
        },
    )
    write_json(
        THEME_DIR / "system/udfps.json",
        {
            "icon": udfps_icon_path,
            "animationFrames": udfps_frames,
            "frameDurationMs": 90,
            "sizeDp": 68,
        },
    )
    write_json(
        THEME_DIR / "system/lockscreen.json",
        {
            "widgets": {
                "enabled": True,
                "gridColumns": 4,
                "maxRows": 2,
                "cellGapDp": 8,
                "sidePaddingDp": 16,
                "cornerRadiusDp": 22,
                "maxHeightDp": 210,
                "alignment": "center",
            },
            "clock": {
                "seedColor": "#82C0F9",
                "style": 0,
                "digitImages": lockscreen_digits,
                **({"accentImage": lockscreen_accent_path} if lockscreen_accent_path else {}),
            },
        },
    )
    write_json(
        THEME_DIR / "system/glass.json",
        {
            "enabled": True,
            "style": "hyperlight",
            "refraction": 0.42,
            "refractionHeightDp": 22.0,
            "depthEffect": 0.78,
            "blurRadiusDp": 8.0,
            "edgeHighlight": 0.58,
            "chromatic": 0.09,
            "saturation": 1.32,
            "lightAngleDeg": 45.0,
            "cornerRadiusDp": 24.0,
            "tint": "#3382C0F9",
            "softGlow": 0.44,
            "brightness": 1.08,
            "reflection": 0.36,
            "directionalLight": 0.48,
            "innerTint": "#24BEE8FB",
            "burn": 0.14,
            "borderThicknessDp": 0.9,
            "dynamicBorder": True,
            "qs": True,
            "lock": True,
            "launcherSearch": True,
            "recentsDock": True,
            "prismUi": True,
            "volumePanel": True,
            "powerMenu": True,
            "dynamicBar": True,
        },
    )
    write_json(
        THEME_DIR / "system/motion.json",
        {
            "preset": "pixel_a10",
            "ambientAod": {
                "enabled": True,
                "timeoutMs": 12000,
                "scrimAlpha": 0.86,
                "brightnessFloor": 0.03,
                "pickupToAod": True,
            },
            "splashLayers": {
                "enabled": True,
                "backgroundMode": "custom",
                "customBackgroundColor": "#EDF6FF",
                "foregroundScale": 1.0,
                "lifetimeMs": 1100,
            },
        },
    )
    write_json(
        THEME_DIR / "system/volume_panel.json",
        {
            "style": 4,
            "useGlass": True,
            "cornerRadiusDp": 22,
            "cosSlimAnimation": True,
            "cosTouchWiden": True,
            "activeColor": "#FF82C0F9",
            "inactiveColor": "#554E8FED",
        },
    )
    write_json(
        THEME_DIR / "system/power_menu.json",
        {
            "useComposeDialog": True,
            "visualStyle": 0,
            "columns": 4,
            "slideToConfirm": True,
            "showEditButton": True,
            "useGlass": True,
            "cornerRadiusDp": 24,
            "dimAlpha": 0.38,
            "accentColor": "#FF82C0F9",
        },
    )
    write_json(
        THEME_DIR / "system/battery_bar.json",
        {
            "enabled": True,
            "thicknessDp": 2,
            "style": 1,
            "useGradient": True,
            "animate": True,
            "color": "#FF82C0F9",
            "chargingColor": "#FF34BDE2",
            "lowColor": "#FFFF7AA2",
            "highColor": "#FFBEE8FB",
        },
    )
    write_json(
        THEME_DIR / "system/cutout_ring.json",
        {
            "enabled": True,
            "colorMode": 0,
            "ringColor": "#FF82C0F9",
            "bgRingColor": "#33BEE8FB",
            "opacity": 92,
            "strokeWidthDp10": 18,
            "glowEnabled": True,
            "glowRadiusDp10": 32,
            "batteryRingEnabled": True,
            "musicRingEnabled": True,
        },
    )
    write_json(
        THEME_DIR / "system/dynamic_bar.json",
        {
            "enabled": True,
            "cardStyle": 0,
            "useGlass": True,
            "haptics": True,
            "chipMorph": True,
            "centerIsland": True,
            "accentColor": "#FF82C0F9",
        },
    )
    write_json(
        THEME_DIR / "system/bootanimation.json",
        {
            "archive": bootanim_path,
        },
    )
    write_json(
        THEME_DIR / "system/aod.json",
        {
            "image": aod_frames[-1] if aod_frames else None,
            "animationFrames": aod_frames,
            "frameDurationMs": 85,
            "loop": False,
            "clockDigits": aod_digits,
            "accentColor": "#FF82C0F9",
            "imageSizeDp": 250,
            "positionYFraction": 0.44,
            "showBattery": True,
            "showDate": True,
        },
    )
    write_json(
        THEME_DIR / "system/clock_widget.json",
        {
            "background": cw_bg_path,
            "digitImages": clock_widget_digits,
            "textColor": "#FF82C0F9",
            "accentColor": "#FF4E8FED",
            "clockCenterXFraction": 0.256,
            "clockCenterYFraction": 0.491,
            "digitHeightFraction": 0.260,
            "label": "Nekohashizuku",
        },
    )

    # Write content-addressed resources
    for rel_path, payload in sorted(resources.items()):
        dest = THEME_DIR / rel_path
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(payload)

    # Pack into deterministic .prism archive (no directory entries, time=0)
    def pack_prism(out_file: Path) -> tuple[int, int]:
        out_file.parent.mkdir(parents=True, exist_ok=True)
        members = sorted(p for p in THEME_DIR.rglob("*") if p.is_file())
        with ZipFile(out_file, "w") as zf:
            for member in members:
                arcname = member.relative_to(THEME_DIR).as_posix()
                info = ZipInfo(arcname)
                info.date_time = (1980, 1, 1, 0, 0, 0)
                zf.writestr(info, member.read_bytes(), ZIP_DEFLATED)
        return len(members), out_file.stat().st_size

    count, size = pack_prism(ROOT_PRISM)
    shutil.copy2(ROOT_PRISM, BUNDLED_PRISM)

    print(f"Built Nekoha Shizuku Prism theme:")
    print(f"  Source dir:      {THEME_DIR}")
    print(f"  Standalone pack: {ROOT_PRISM} ({size / (1024*1024):.2f} MiB, {count} entries)")
    print(f"  Bundled pack:    {BUNDLED_PRISM}")
    print(f"  Launcher icons:  {len(launcher_icons)}")
    print(f"  SystemUI icons:  {len(system_icons)}")
    print(f"  AOD frames:      {len(aod_frames)} (+ {len(aod_digits)} digits)")
    print(f"  Clock widget:    1 card + {len(clock_widget_digits)} digits")
    print(f"  Lockscreen:      {len(lockscreen_digits)} digits + accent")
    print(f"  UDFPS frames:    {len(udfps_frames)}")
    print(f"  Bootanimation:   {len(bootanim_raw) / (1024*1024):.2f} MiB")
    assert count <= 1024, f"Entry count {count} exceeds MAX_ENTRIES 1024"
    assert size <= 96 * 1024 * 1024, f"Pack size {size} exceeds MAX_PACK 96 MiB"


if __name__ == "__main__":
    main()
