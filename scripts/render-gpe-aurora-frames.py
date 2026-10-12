#!/usr/bin/env python3
"""Offline frame exporter for Graphical-Python-Effects 'linear 2 with fade.py' (Aurora).

Upstream: https://github.com/PycraftDeveloper/Graphical-Python-Effects
Video mapping: src/linear 2 with fade.py → YouTube '[1 hour version] Aurora'
License: MIT (Tom Jebbo / PycraftDeveloper)

The original uses pmma.Display + pmma.Perlin in a realtime pygame loop with a
near-opaque fade layer (alpha=1). This script reimplements that look headlessly
with numpy value-noise (same structure: Perlin-displaced horizontal ribbons +
additive trail fade) and writes PNG frames for bootanimation packaging.
"""

from __future__ import annotations

import argparse
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

# ---------------------------------------------------------------------------
# Lightweight 2D value noise (smooth enough for GPE-style ribbons; no pmma)
# ---------------------------------------------------------------------------


def _fade(t: np.ndarray) -> np.ndarray:
    return t * t * t * (t * (t * 6.0 - 15.0) + 10.0)


def _hash_lattice(ix: np.ndarray, iy: np.ndarray, seed: int) -> np.ndarray:
    # Deterministic hash → [0,1)
    x = ix.astype(np.float64) + seed * 17.0
    y = iy.astype(np.float64) - seed * 31.0
    n = np.sin(x * 127.1 + y * 311.7) * 43758.5453
    return n - np.floor(n)


def value_noise2d(x: np.ndarray, y: np.ndarray, seed: int = 1) -> np.ndarray:
    x0 = np.floor(x)
    y0 = np.floor(y)
    fx = _fade(x - x0)
    fy = _fade(y - y0)
    ix0 = x0.astype(np.int64)
    iy0 = y0.astype(np.int64)
    n00 = _hash_lattice(ix0, iy0, seed)
    n10 = _hash_lattice(ix0 + 1, iy0, seed)
    n01 = _hash_lattice(ix0, iy0 + 1, seed)
    n11 = _hash_lattice(ix0 + 1, iy0 + 1, seed)
    nx0 = n00 * (1 - fx) + n10 * fx
    nx1 = n01 * (1 - fx) + n11 * fx
    return nx0 * (1 - fy) + nx1 * fy


def noise_range(x, y, seed: int, lo: float, hi: float) -> np.ndarray:
    n = value_noise2d(np.asarray(x, dtype=np.float64), np.asarray(y, dtype=np.float64), seed)
    return lo + n * (hi - lo)


def sample_color(t: float, seed: int = 7) -> tuple[int, int, int]:
    # Matches GPE: independent perlin channels for R/G/B over time
    r = int(noise_range(0.0, t / 10.0, seed + 1, 0, 255))
    g = int(noise_range(0.0, -t / 10.0, seed + 2, 0, 255))
    b = int(noise_range(t / 10.0, 0.0, seed + 3, 0, 255))
    # Boost saturation a bit so dark fades still read as aurora ribbons
    arr = np.array([r, g, b], dtype=np.float32)
    if arr.max() < 40:
        arr = arr + 40
    arr = np.clip(arr * 1.35, 0, 255)
    return int(arr[0]), int(arr[1]), int(arr[2])


def ribbon_halves(
    width: int,
    height: int,
    t: float,
    seed: int = 11,
    *,
    vertical: bool = False,
) -> tuple[list[tuple[int, int]], list[tuple[int, int]]]:
    """GPE geometry: two polylines from center outward.

    Original script is landscape horizontal ribbons. For phone bootanim,
    ``vertical=True`` swaps axes (iterate Y, displace X) so trails read as
    curtains on a tall screen — same math, rotated.
    """
    cx, cy = width // 2, height // 2

    if not vertical:
        amp = float(cy)

        def half_h(xs: range) -> list[tuple[int, int]]:
            pts: list[tuple[int, int]] = []
            for x in xs:
                y_disp = float(noise_range(x / 100.0, t / 10.0, seed, -amp, amp))
                y = int(round(cy + y_disp))
                y = max(0, min(height - 1, y))
                pts.append((x, y))
            return pts

        return half_h(range(cx, -1, -1)), half_h(range(cx, width))

    amp = float(cx)

    def half_v(ys: range) -> list[tuple[int, int]]:
        pts: list[tuple[int, int]] = []
        for y in ys:
            x_disp = float(noise_range(y / 100.0, t / 10.0, seed, -amp, amp))
            x = int(round(cx + x_disp))
            x = max(0, min(width - 1, x))
            pts.append((x, y))
        return pts

    return half_v(range(cy, -1, -1)), half_v(range(cy, height))


def render_loop(
    width: int,
    height: int,
    frames: int,
    fps: int,
    out_pattern: str,
    fade_alpha: int,
    line_width: int,
    warmup: int,
    time_scale: float,
    seed: int,
    vertical: bool,
) -> int:
    # Canvas accumulates trails like the original Surface2 fade + blit
    canvas = np.zeros((height, width, 3), dtype=np.float32)
    # fade_alpha in original is Surface2.set_alpha(1) on black — extremely slow fade.
    # Per frame: canvas = canvas * (1 - a/255) + ribbon
    # alpha=1 → multiply ≈ 254/255. We expose fade_alpha for useful bootanim loops.
    keep = 1.0 - (fade_alpha / 255.0)

    out_dir = Path(out_pattern).resolve().parent
    out_dir.mkdir(parents=True, exist_ok=True)

    # Warm up trails so first exported frame isn't empty
    t = 0.0
    dt = time_scale / float(fps)
    total = warmup + frames
    print(
        f"[gpe-aurora] {width}x{height} frames={frames} fps={fps} "
        f"fade_alpha={fade_alpha} warmup={warmup} line_width={line_width} "
        f"vertical={vertical}"
    )

    export_i = 0
    for i in range(total):
        canvas *= keep
        color = sample_color(t, seed=seed)
        left, right = ribbon_halves(width, height, t, seed=seed + 40, vertical=vertical)
        layer = Image.new("RGB", (width, height), (0, 0, 0))
        draw = ImageDraw.Draw(layer)
        dim = tuple(max(0, c // 3) for c in color)
        for pts in (left, right):
            if len(pts) < 2:
                continue
            if line_width >= 2:
                draw.line(pts, fill=dim, width=line_width * 3, joint="curve")
            draw.line(pts, fill=color, width=max(1, line_width), joint="curve")
        arr = np.asarray(layer, dtype=np.float32)
        canvas = np.clip(canvas + arr, 0, 255)

        if i >= warmup:
            img = Image.fromarray(canvas.astype(np.uint8), mode="RGB")
            path = out_pattern % export_i
            img.save(path, format="PNG", optimize=True)
            export_i += 1
            if export_i % max(1, frames // 10) == 0 or export_i == frames:
                print(f"  frame {export_i}/{frames}")

        t += dt

    print("[gpe-aurora] done")
    return 0


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("-o", "--output", default="./gpe_%05d.png")
    p.add_argument("-W", "--width", type=int, default=540)
    p.add_argument("-H", "--height", type=int, default=1200)
    p.add_argument("--frames", type=int, default=48)
    p.add_argument("--fps", type=int, default=24)
    p.add_argument(
        "--fade-alpha",
        type=int,
        default=8,
        help="black overlay alpha per frame (original GPE uses 1; too slow for short loops — default 8)",
    )
    p.add_argument("--line-width", type=int, default=3)
    p.add_argument("--warmup", type=int, default=90, help="frames to paint trails before export")
    p.add_argument("--time-scale", type=float, default=1.0, help="seconds advanced per real second")
    p.add_argument("--seed", type=int, default=11)
    p.add_argument(
        "--vertical",
        action="store_true",
        help="rotate GPE ribbons for portrait (recommended on phone aspect)",
    )
    args = p.parse_args(argv)
    if "%" not in args.output:
        print("output must be a printf pattern like out%%05d.png", file=sys.stderr)
        return 2
    return render_loop(
        args.width,
        args.height,
        args.frames,
        args.fps,
        args.output,
        args.fade_alpha,
        args.line_width,
        args.warmup,
        args.time_scale,
        args.seed,
        args.vertical,
    )


if __name__ == "__main__":
    raise SystemExit(main())
