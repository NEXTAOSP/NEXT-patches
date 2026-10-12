#!/usr/bin/env python3
"""Generate layered PNG assets for the Aurora scene wallpaper (mountain pack)."""
from __future__ import annotations

import json
import math
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "vendor/auroraos/wallpapers/scene-mountain"
W, H = 1080, 1920


def chunk(tag: bytes, data: bytes) -> bytes:
    crc = zlib.crc32(tag + data) & 0xFFFFFFFF
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)


def write_png(path: Path, rgba: bytearray) -> None:
    raw = bytearray()
    stride = W * 4
    for y in range(H):
        raw.append(0)
        raw.extend(rgba[y * stride : (y + 1) * stride])
    ihdr = struct.pack(">IIBBBBB", W, H, 8, 6, 0, 0, 0)
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n")
        f.write(chunk(b"IHDR", ihdr))
        f.write(chunk(b"IDAT", zlib.compress(bytes(raw), 9)))
        f.write(chunk(b"IEND", b""))


def lerp(a: float, b: float, t: float) -> float:
    return a + (b - a) * t


def ridge(x: float, seed: float, amp: float, base: float) -> float:
    n = (
        math.sin(x * 0.0042 + seed) * 0.55
        + math.sin(x * 0.011 + seed * 1.7) * 0.28
        + math.sin(x * 0.023 + seed * 0.4) * 0.17
    )
    return base + n * amp


def fill_sky(rgba: bytearray) -> None:
    for y in range(H):
        t = y / (H - 1)
        r = int(lerp(28, 210, t * 0.35 + 0.15))
        g = int(lerp(42, 170, t * 0.45))
        b = int(lerp(88, 210, 1.0 - t * 0.35))
        for x in range(W):
            i = (y * W + x) * 4
            rgba[i] = r
            rgba[i + 1] = g
            rgba[i + 2] = b
            rgba[i + 3] = 255
        if y < H * 0.45:
            for x in range(0, W, 17):
                tw = int((math.sin(x * 12.9898 + y * 78.233) * 43758.5453) % 1 * 1000)
                if tw > 992:
                    i = (y * W + (x + (y * 3) % 13) % W) * 4
                    rgba[i : i + 3] = b"\xff\xff\xf4"


def fill_mountains(
    rgba: bytearray, base: float, amp: float, seed: float, color: tuple[int, int, int], haze: int
) -> None:
    for x in range(W):
        peak = ridge(float(x), seed, amp, base)
        for y in range(H):
            if y < peak:
                continue
            dist = (y - peak) / max(1.0, H - peak)
            shade = 1.0 - min(0.45, dist * 0.5)
            i = (y * W + x) * 4
            rgba[i] = int(color[0] * shade)
            rgba[i + 1] = int(color[1] * shade)
            rgba[i + 2] = int(color[2] * shade)
            rgba[i + 3] = 255 - int(haze * (1.0 - dist))


def fill_near(rgba: bytearray) -> None:
    tree_line = H * 0.78
    for x in range(W):
        ground = ridge(float(x), 9.1, 40, tree_line)
        for y in range(H):
            i = (y * W + x) * 4
            if y < ground:
                # sparse pine tips
                if y > ground - 180:
                    px = (x + int(y * 0.3)) % 48
                    if px < 6 and y > ground - 40 - (px * 12):
                        rgba[i] = 18
                        rgba[i + 1] = 32
                        rgba[i + 2] = 28
                        rgba[i + 3] = 200
                continue
            dist = (y - ground) / max(1.0, H - ground)
            rgba[i] = int(lerp(22, 12, dist))
            rgba[i + 1] = int(lerp(38, 18, dist))
            rgba[i + 2] = int(lerp(32, 16, dist))
            rgba[i + 3] = int(lerp(160, 230, dist))


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    sky = bytearray(W * H * 4)
    fill_sky(sky)
    write_png(OUT / "sky.png", sky)

    far = bytearray(W * H * 4)
    fill_mountains(far, H * 0.42, 90, 1.2, (70, 88, 118), 40)
    write_png(OUT / "far.png", far)

    mid = bytearray(W * H * 4)
    fill_mountains(mid, H * 0.52, 120, 3.8, (48, 58, 72), 10)
    write_png(OUT / "mid.png", mid)

    near = bytearray(W * H * 4)
    fill_near(near)
    write_png(OUT / "near.png", near)

    manifest = {
        "id": "mountain",
        "width": W,
        "height": H,
        "layers": {
            "sky": "sky.png",
            "far": "far.png",
            "mid": "mid.png",
            "near": "near.png",
        },
        "grades": [
            {"elev": -18, "mul": [0.28, 0.32, 0.55], "add": [4, 6, 28]},
            {"elev": -6, "mul": [0.55, 0.42, 0.48], "add": [40, 18, 20]},
            {"elev": 0, "mul": [1.05, 0.72, 0.48], "add": [48, 22, 8]},
            {"elev": 8, "mul": [1.0, 0.95, 0.92], "add": [8, 10, 18]},
            {"elev": 40, "mul": [1.05, 1.02, 0.98], "add": [6, 10, 16]},
        ],
        "default_lat": 31.1,
        "default_lon": 102.9,
    }
    (OUT / "manifest.json").write_text(
        json.dumps(manifest, indent=2) + "\n", encoding="utf-8"
    )
    print(f"[scene-mountain] wrote {OUT}")


if __name__ == "__main__":
    main()
