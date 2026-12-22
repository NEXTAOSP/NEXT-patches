#!/usr/bin/env python3
"""NEXTAOSP Boot Animation generator: static keyframes, preview MP4s, and bootanimation.zip."""
from __future__ import annotations

import argparse
import json
import os
import shutil
import subprocess
import sys
import zipfile
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
from typing import Dict, List, Tuple

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from schemes import SCHEMES, _make_subtext_mask, _n_bounds

ROOT = Path(__file__).resolve().parent


def load_config(path: Path) -> Dict:
    return json.loads(path.read_text(encoding="utf-8"))


def _render_job(args: Tuple) -> Tuple[int, str, bytes]:
    scheme, w, h, cfg, part, t, idx, out_png = args
    _, fn = SCHEMES[scheme]
    arr = fn(w, h, cfg, part, t, seed=idx + 1000 * (0 if part == "part0" else 1 if part == "part1" else 2))
    img = Image.fromarray(arr, mode="RGB")
    img.save(out_png, format="PNG", compress_level=3)
    return idx, out_png, b""


def run_static(cfg: Dict, out_dir: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    w, h = int(cfg["width"]), int(cfg["height"])
    thumbs = []
    for key, (label, fn) in SCHEMES.items():
        # 1) Pure symbol + subtext (default)
        arr = fn(w, h, cfg, "static", 0.0, seed=42)
        p = out_dir / f"preview_static_{key}.png"
        Image.fromarray(arr, mode="RGB").save(p, format="PNG")
        # Pure-black verification
        corner_max = int(arr[:20, :20].max())
        print(f"[static] {p.name} ({w}x{h}) corner_max={corner_max}")
        thumbs.append((key, label, arr))

        # 2) Pure symbol (no subtext)
        cfg_no_sub = dict(cfg, enable_subtext=False)
        arr_ns = fn(w, h, cfg_no_sub, "static", 0.0, seed=42)
        p_ns = out_dir / f"preview_static_{key}_nosubtext.png"
        Image.fromarray(arr_ns, mode="RGB").save(p_ns, format="PNG")

    # Side-by-side comparison contact sheet (3 vertical panels with subtle labels)
    tw, th = 540, 1200
    gap = 24
    header = 72
    sheet = Image.new("RGB", (tw * 3 + gap * 4, th + header + gap), (10, 10, 12))
    draw = ImageDraw.Draw(sheet)
    font = ImageFont.truetype(cfg["subtext_font"], 24)
    for i, (key, label, arr) in enumerate(thumbs):
        x = gap + i * (tw + gap)
        im = Image.fromarray(arr, mode="RGB").resize((tw, th), Image.Resampling.LANCZOS)
        sheet.paste(im, (x, header))
        draw.text((x + 12, 22), f"{key.upper()}  {label}", fill=(215, 218, 226), font=font)
    comp = out_dir / "preview_compare_all.png"
    sheet.save(comp, format="PNG")
    print(f"[static] comparison sheet -> {comp}")


def _part_frame_counts(fps: int) -> Dict[str, int]:
    # part0: 1.7s, part1: 2.8s, part2: 0.9s
    return {
        "part0": max(12, int(round(fps * 1.7))),
        "part1": max(20, int(round(fps * 2.8))),
        "part2": max(10, int(round(fps * 0.9))),
    }


def run_preview(cfg: Dict, out_dir: Path, schemes: List[str], workers: int) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    w = int(cfg.get("preview_width", 540))
    h = int(cfg.get("preview_height", 1200))
    fps = int(cfg.get("preview_fps", 30))
    counts = _part_frame_counts(fps)

    for key in schemes:
        tmp_dir = out_dir / f"_tmp_{key}"
        if tmp_dir.exists():
            shutil.rmtree(tmp_dir)
        tmp_dir.mkdir(parents=True)

        # Render part0, part1, part2 once, then concat part0 -> part1 -> part1 -> part2
        jobs = []
        part_files: Dict[str, List[Path]] = {"part0": [], "part1": [], "part2": []}
        for part in ("part0", "part1", "part2"):
            n = counts[part]
            for i in range(n):
                # For part1 seamless loop: t = i / n (never repeats 1.0 == 0.0)
                t = (i / float(n)) if part == "part1" else (i / float(max(1, n - 1)))
                fp = tmp_dir / f"{part}_{i:04d}.png"
                part_files[part].append(fp)
                jobs.append((key, w, h, cfg, part, t, i, str(fp)))

        print(f"[preview:{key}] rendering {len(jobs)} frames ({w}x{h}@{fps}fps) on {workers} workers...")
        with ProcessPoolExecutor(max_workers=workers) as ex:
            for _ in ex.map(_render_job, jobs, chunksize=4):
                pass

        # Build ffmpeg concat list: part0 + part1 + part1 + part2
        seq_dir = tmp_dir / "seq"
        seq_dir.mkdir()
        seq_idx = 0
        for part in ("part0", "part1", "part1", "part2"):
            for fp in part_files[part]:
                os.symlink(fp.resolve(), seq_dir / f"{seq_idx:05d}.png")
                seq_idx += 1

        mp4 = out_dir / f"preview_{key}.mp4"
        subprocess.run(
            [
                "ffmpeg",
                "-y",
                "-loglevel",
                "error",
                "-framerate",
                str(fps),
                "-i",
                str(seq_dir / "%05d.png"),
                "-c:v",
                "libx264",
                "-pix_fmt",
                "yuv420p",
                "-crf",
                "16",
                "-movflags",
                "+faststart",
                str(mp4),
            ],
            check=True,
        )
        shutil.rmtree(tmp_dir)
        print(f"[preview:{key}] -> {mp4} ({mp4.stat().st_size // 1024} KB)")


def _compute_trim_box(arr: np.ndarray, threshold: int) -> Tuple[int, int, int, int]:
    """Return (x, y, bw, bh) non-black bounding box, minimum 4x4."""
    h, w = arr.shape[:2]
    mask = arr.max(axis=2) >= threshold
    if not mask.any():
        return (w // 2 - 2, h // 2 - 2, 4, 4)
    ys = np.where(mask.any(axis=1))[0]
    xs = np.where(mask.any(axis=0))[0]
    y0, y1 = int(ys[0]), int(ys[-1]) + 1
    x0, x1 = int(xs[0]), int(xs[-1]) + 1
    # Even dimensions for cleaner decoding
    x0 = max(0, x0 & ~1)
    y0 = max(0, y0 & ~1)
    x1 = min(w, (x1 + 1) & ~1)
    y1 = min(h, (y1 + 1) & ~1)
    return (x0, y0, max(2, x1 - x0), max(2, y1 - y0))


def _render_and_trim_job(args: Tuple) -> Tuple[int, str]:
    scheme, w, h, cfg, part, t, idx, out_png, thr = args
    _, fn = SCHEMES[scheme]
    arr = fn(w, h, cfg, part, t, seed=idx + 1000 * (0 if part == "part0" else 1 if part == "part1" else 2))
    x0, y0, bw, bh = _compute_trim_box(arr, thr)
    cropped = arr[y0 : y0 + bh, x0 : x0 + bw]
    Image.fromarray(cropped, mode="RGB").save(out_png, format="PNG", compress_level=6)
    return idx, f"{bw}x{bh}+{x0}+{y0}"


def run_package(cfg: Dict, out_dir: Path, scheme: str, width: int, height: int, fps: int, workers: int) -> None:
    pkg_dir = out_dir / f"pkg_{scheme}_{width}x{height}_{fps}fps"
    if pkg_dir.exists():
        shutil.rmtree(pkg_dir)
    pkg_dir.mkdir(parents=True)

    counts = _part_frame_counts(fps)
    thr = int(cfg.get("trim_threshold", 1))
    trim_lines: List[str] = []

    for part in ("part0", "part1", "part2"):
        pdir = pkg_dir / part
        pdir.mkdir()
        n = counts[part]
        jobs = []
        for i in range(n):
            t = (i / float(n)) if part == "part1" else (i / float(max(1, n - 1)))
            fp = pdir / f"{i:04d}.png"
            jobs.append((scheme, width, height, cfg, part, t, i, str(fp), thr))

        print(f"[package:{scheme}] rendering {part} ({n} frames @ {width}x{height})...")
        results: List[Tuple[int, str]] = []
        with ProcessPoolExecutor(max_workers=workers) as ex:
            for r in ex.map(_render_and_trim_job, jobs, chunksize=4):
                results.append(r)
        results.sort(key=lambda r: r[0])
        trim_lines.extend(line for _, line in results)

    # desc.txt with trailing LF
    desc = f"{width} {height} {fps}\np 1 0 part0\np 0 0 part1\nc 1 0 part2\n"
    (pkg_dir / "desc.txt").write_text(desc, encoding="utf-8", newline="\n")
    (pkg_dir / "trim.txt").write_text("\n".join(trim_lines) + "\n", encoding="utf-8", newline="\n")

    zip_path = out_dir / f"bootanimation_{scheme}_{width}x{height}_{fps}fps.zip"
    if zip_path.exists():
        zip_path.unlink()
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_STORED) as zf:
        for fname in ("desc.txt", "trim.txt"):
            zf.write(pkg_dir / fname, arcname=fname)
        for part in ("part0", "part1", "part2"):
            for fp in sorted((pkg_dir / part).glob("*.png")):
                zf.write(fp, arcname=f"{part}/{fp.name}")

    print(f"[package:{scheme}] -> {zip_path} ({zip_path.stat().st_size / (1024 * 1024):.2f} MB, ZIP_STORED)")


def main() -> None:
    ap = argparse.ArgumentParser(description="NEXTAOSP Boot Animation Generator")
    ap.add_argument("--config", type=Path, default=ROOT / "config.json")
    ap.add_argument("--stage", choices=["static", "preview", "package", "all-prototypes"], required=True)
    ap.add_argument("--scheme", choices=list(SCHEMES.keys()), default="v1")
    ap.add_argument("--schemes", nargs="+", choices=list(SCHEMES.keys()), default=["v1", "v2", "v3"])
    ap.add_argument("--width", type=int, default=None)
    ap.add_argument("--height", type=int, default=None)
    ap.add_argument("--fps", type=int, default=None)
    ap.add_argument("--no-subtext", action="store_true")
    ap.add_argument("--subtext-mode", choices=["bottom", "side"], default=None)
    ap.add_argument("--workers", type=int, default=max(1, min(12, (os.cpu_count() or 4) - 2)))
    ap.add_argument("--out", type=Path, default=ROOT / "out")
    args = ap.parse_args()

    cfg = load_config(args.config)
    if args.no_subtext:
        cfg["enable_subtext"] = False
    if args.subtext_mode:
        cfg["subtext_mode"] = args.subtext_mode

    if args.stage in ("static", "all-prototypes"):
        run_static(cfg, args.out)
    if args.stage in ("preview", "all-prototypes"):
        run_preview(cfg, args.out, args.schemes, args.workers)
    if args.stage == "package":
        w = args.width or int(cfg["width"])
        h = args.height or int(cfg["height"])
        fps = args.fps or int(cfg["fps"])
        run_package(cfg, args.out, args.scheme, w, h, fps, args.workers)


if __name__ == "__main__":
    main()
