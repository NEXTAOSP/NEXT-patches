#!/usr/bin/env python3
"""Apply OP12-aligned SurfaceFlinger / display / perf props to sm8650-common vendor.prop."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER_SF = "# PlasmaOS: CERRO_OP12_SF"
MARKER_PERF = "# PlasmaOS: CERRO_OP12_PERF"

REPLACEMENTS = [
    (r"(?m)^vendor\.display\.use_smooth_motion=.*$", "vendor.display.use_smooth_motion=1"),
    (r"(?m)^debug\.sf\.auto_latch_unsignaled=.*$", "debug.sf.auto_latch_unsignaled=1"),
    (r"(?m)^debug\.sf\.enable_gl_backpressure=.*$", "debug.sf.enable_gl_backpressure=1"),
]

# Voltage sm8650-common no longer ships set_touch_timer_ms; insert the full timer
# block after a stable Display SF line when the old touch_timer anchor is absent.
SF_TIMER_BLOCK = (
    "ro.surface_flinger.set_touch_timer_ms=200\n"
    "ro.surface_flinger.set_idle_timer_ms=80\n"
    "ro.surface_flinger.set_display_power_timer_ms=1000\n"
    "ro.surface_flinger.has_HDR_display=true\n"
    "ro.surface_flinger.game_default_frame_rate_override?=120\n"
)
INSERT_AFTER_TOUCH = (
    "ro.surface_flinger.set_idle_timer_ms=80\n"
    "ro.surface_flinger.set_display_power_timer_ms=1000\n"
    "ro.surface_flinger.has_HDR_display=true\n"
    "ro.surface_flinger.game_default_frame_rate_override?=120\n"
)
SF_ANCHOR = "ro.surface_flinger.use_content_detection_for_refresh_rate=true\n"

PERF_BLOCK = (
    "# Perf\n"
    "ro.vendor.extension_library=libqti-perfd-client.so\n"
    "ro.vendor.perf-hal.ver=3.0\n"
    "ro.vendor.perf.scroll_opt=1\n"
    "vendor.perf.framepacing.enable=1\n"
    "vendor.perf.framepacing.window_apis=0x04\n"
)


def apply_sf(text: str) -> str:
    if MARKER_SF in text and "ro.surface_flinger.set_idle_timer_ms=80" in text:
        return text
    for pattern, repl in REPLACEMENTS:
        text, n = re.subn(pattern, repl, text, count=1)
        if n != 1:
            raise SystemExit(f"failed to replace {pattern!r}")
    if "ro.surface_flinger.set_idle_timer_ms=" not in text:
        if "ro.surface_flinger.set_touch_timer_ms=200\n" in text:
            text = text.replace(
                "ro.surface_flinger.set_touch_timer_ms=200\n",
                "ro.surface_flinger.set_touch_timer_ms=200\n" + INSERT_AFTER_TOUCH,
                1,
            )
        elif SF_ANCHOR in text:
            text = text.replace(SF_ANCHOR, SF_ANCHOR + SF_TIMER_BLOCK, 1)
        else:
            raise SystemExit(
                "missing SF timer anchor "
                "(set_touch_timer_ms=200 or use_content_detection_for_refresh_rate)"
            )
    if MARKER_SF not in text:
        text = text.rstrip() + "\n" + MARKER_SF + "\n"
    return text


def apply_perf(text: str) -> str:
    if MARKER_PERF in text and "ro.vendor.perf.scroll_opt=1" in text:
        return text
    if "ro.vendor.perf.scroll_opt=" in text and MARKER_PERF in text:
        return text
    if re.search(
        r"(?m)^# Perf\nro\.vendor\.extension_library=libqti-perfd-client\.so\n(?!ro\.vendor\.perf)",
        text,
    ):
        text = re.sub(
            r"(?m)^# Perf\nro\.vendor\.extension_library=libqti-perfd-client\.so\n",
            PERF_BLOCK,
            text,
            count=1,
        )
    elif "ro.vendor.perf.scroll_opt=" not in text:
        if re.search(r"(?m)^# Perf\n", text):
            text = re.sub(r"(?m)^# Perf\n", PERF_BLOCK, text, count=1)
        else:
            text = text.rstrip() + "\n\n" + PERF_BLOCK
    if MARKER_PERF not in text:
        text = text.rstrip() + "\n" + MARKER_PERF + "\n"
    return text


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit(f"usage: {sys.argv[0]} <vendor.prop> [--sf] [--perf]")
    path = Path(sys.argv[1])
    args = set(sys.argv[2:])
    do_sf = "--sf" in args or "--sf-only" in args
    do_perf = "--perf" in args or "--perf-only" in args
    if not do_sf and not do_perf:
        do_sf = do_perf = True

    text = path.read_text(encoding="utf-8")
    if do_sf:
        text = apply_sf(text)
        print(f"[cerro-opt] SF props OK: {path}")
    if do_perf:
        text = apply_perf(text)
        print(f"[cerro-opt] Perf props OK: {path}")
    path.write_text(text, encoding="utf-8")


if __name__ == "__main__":
    main()
