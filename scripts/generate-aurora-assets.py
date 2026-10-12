#!/usr/bin/env python3
"""Generate AuroraAOSP aurora logos + bootanimation.zip from Shadertoy XtGGRt.

Default visual source:
  https://www.shadertoy.com/view/XtGGRt  (Auroras by nimitz, 2017)

Pipeline:
  1. ModernGL renders vendor/auroraos/bootanimation/shaders/XtGGRt_auroras.frag
  2. Optional brand text overlay (Pillow)
  3. Pack STORE bootanimation.zip + logo stills

Requires: venv with moderngl/glcontext/numpy/pillow
  (scripts/generate-aurora-assets.sh creates .venv-plasma-assets)
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_OUT = ROOT / "vendor/auroraos/bootanimation/generated"
PREBUILTS = ROOT / "vendor/auroraos/bootanimation/prebuilts"
SHADER = ROOT / "vendor/auroraos/bootanimation/shaders/XtGGRt_auroras.frag"
RENDER_PY = ROOT / "scripts/render-shadertoy-frames.py"
VENV_PY = ROOT / ".venv-plasma-assets/bin/python"

CERRO_W = 1116
CERRO_H = 2480


def _python() -> str:
    if VENV_PY.is_file():
        return str(VENV_PY)
    return sys.executable


def _find_font(size: int) -> ImageFont.ImageFont:
    candidates = [
        "/usr/share/fonts/TTF/DejaVuSans-Bold.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
        "/usr/share/fonts/noto/NotoSans-Bold.ttf",
        "/usr/share/fonts/TTF/DejaVuSans.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
    ]
    for path in candidates:
        if Path(path).is_file():
            return ImageFont.truetype(path, size=size)
    return ImageFont.load_default()


def draw_brand_text(
    img: Image.Image,
    title: str,
    subtitle: str | None,
    *,
    glow: bool = True,
) -> Image.Image:
    w, h = img.size
    base = img.convert("RGBA")
    overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(overlay)

    title_size = max(28, int(min(w, h) * 0.052))
    sub_size = max(16, int(title_size * 0.40))
    title_font = _find_font(title_size)
    sub_font = _find_font(sub_size)

    def text_size(text: str, font: ImageFont.ImageFont) -> tuple[int, int]:
        box = draw.textbbox((0, 0), text, font=font)
        return box[2] - box[0], box[3] - box[1]

    tw, th = text_size(title, title_font)
    tx = (w - tw) // 2
    ty = int(h * 0.68)

    pad_x, pad_y = int(tw * 0.12), int(th * 0.55)
    scrim = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sdraw = ImageDraw.Draw(scrim)
    sdraw.rounded_rectangle(
        (
            tx - pad_x,
            ty - pad_y,
            tx + tw + pad_x,
            ty + th + pad_y + (sub_size + 16 if subtitle else 0),
        ),
        radius=max(12, title_size // 3),
        fill=(0, 0, 0, 70),
    )
    scrim = scrim.filter(ImageFilter.GaussianBlur(radius=max(4, title_size // 8)))
    base = Image.alpha_composite(base, scrim)

    if glow:
        glow_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        gdraw = ImageDraw.Draw(glow_layer)
        gdraw.text((tx, ty), title, font=title_font, fill=(140, 255, 220, 160))
        glow_layer = glow_layer.filter(ImageFilter.GaussianBlur(radius=max(4, title_size // 8)))
        overlay = Image.alpha_composite(overlay, glow_layer)

    draw = ImageDraw.Draw(overlay)
    draw.text((tx, ty), title, font=title_font, fill=(240, 252, 255, 250))
    if subtitle:
        sw, _ = text_size(subtitle, sub_font)
        draw.text(
            ((w - sw) // 2, ty + th + max(8, title_size // 5)),
            subtitle,
            font=sub_font,
            fill=(190, 220, 230, 200),
        )
    return Image.alpha_composite(base, overlay).convert("RGB")


def make_circular_logo(src: Image.Image, size: int) -> Image.Image:
    # Center-crop square from portrait frame, then circular mask
    w, h = src.size
    side = min(w, h)
    left = (w - side) // 2
    top = max(0, int(h * 0.18))
    if top + side > h:
        top = (h - side) // 2
    crop = src.crop((left, top, left + side, top + side)).resize(
        (size, size), Image.Resampling.LANCZOS
    )
    rgba = crop.convert("RGBA")
    mask = Image.new("L", (size, size), 0)
    mdraw = ImageDraw.Draw(mask)
    inset = max(2, size // 64)
    mdraw.ellipse((inset, inset, size - 1 - inset, size - 1 - inset), fill=255)
    mask = mask.filter(ImageFilter.GaussianBlur(radius=max(1, size // 160)))
    rgba.putalpha(mask)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.paste(rgba, (0, 0), rgba)
    return out


def write_desc(path: Path, width: int, height: int, fps: int) -> None:
    path.write_text(f"{width} {height} {fps}\np 0 0 part0\n", encoding="utf-8")


def pack_bootanimation(staging: Path, zip_path: Path) -> None:
    zip_path.parent.mkdir(parents=True, exist_ok=True)
    if zip_path.exists():
        zip_path.unlink()
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_STORED) as zf:
        zf.write(staging / "desc.txt", arcname="desc.txt")
        for png in sorted((staging / "part0").glob("*.png")):
            zf.write(png, arcname=f"part0/{png.name}")


def ensure_moderngl(py: str) -> None:
    r = subprocess.run(
        [py, "-c", "import moderngl, glcontext, PIL, numpy"],
        capture_output=True,
        text=True,
    )
    if r.returncode != 0:
        raise SystemExit(
            "缺少依赖。请先运行:\n"
            "  bash scripts/generate-aurora-assets.sh setup\n"
            "或: python3 -m venv .venv-plasma-assets && "
            ".venv-plasma-assets/bin/pip install moderngl glcontext numpy pillow"
        )


def generate(args: argparse.Namespace) -> int:
    ensure_moderngl(_python())
    if not SHADER.is_file():
        print(f"ERROR: missing shader {SHADER}", file=sys.stderr)
        return 1

    out = Path(args.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    boot_staging = out / "bootanimation"
    part0 = boot_staging / "part0"
    if part0.exists():
        shutil.rmtree(part0)
    part0.mkdir(parents=True)
    logos = out / "logos"
    logos.mkdir(parents=True, exist_ok=True)

    width, height, fps, frames = args.width, args.height, args.fps, args.frames
    duration = frames / float(fps)
    pattern = str(part0 / "%05d.png")

    print(
        f"[plasma-assets] XtGGRt Auroras → {width}x{height} "
        f"{frames}f @ {fps}fps ({duration:.2f}s) ss={args.supersample}"
    )
    cmd = [
        _python(),
        str(RENDER_PY),
        "-i",
        str(SHADER),
        "-o",
        pattern,
        "--fps",
        str(fps),
        "-t0",
        str(args.start_time),
        "-t1",
        str(args.start_time + duration),
        "-W",
        str(width),
        "-H",
        str(height),
        "--supersample",
        str(args.supersample),
    ]
    r = subprocess.run(cmd)
    if r.returncode != 0:
        return r.returncode

    pngs = sorted(part0.glob("*.png"))
    if not pngs:
        print("ERROR: no frames rendered", file=sys.stderr)
        return 1

    if args.text:
        print(f"[plasma-assets] overlay text: {args.text!r}")
        for png in pngs:
            img = Image.open(png).convert("RGB")
            img = draw_brand_text(img, args.text, args.subtitle, glow=not args.no_glow)
            img.save(png, format="PNG", optimize=True)

    write_desc(boot_staging / "desc.txt", width, height, fps)
    zip_path = out / "bootanimation_plasma.zip"
    pack_bootanimation(boot_staging, zip_path)
    print(f"[plasma-assets] wrote {zip_path} ({zip_path.stat().st_size / (1024 * 1024):.1f} MiB)")

    still = Image.open(pngs[len(pngs) // 3]).convert("RGB")
    still.save(logos / "aurora_boot_still.png", format="PNG", optimize=True)
    # logo without text if possible: re-read mid frame before overlay is hard;
    # use current still (may include text) and also a crop orb from it.
    for size in args.logo_sizes:
        orb = make_circular_logo(still, size)
        orb.save(logos / f"aurora_orb_{size}.png", format="PNG", optimize=True)
        badge = still.resize((size, size), Image.Resampling.LANCZOS)
        if args.text:
            badge = draw_brand_text(badge, args.text, None, glow=not args.no_glow)
        badge.save(logos / f"aurora_logo_{size}.png", format="PNG", optimize=True)
    print(f"[plasma-assets] logos → {logos}")

    if args.preview_gif:
        gif_path = out / "preview.gif"
        step = max(1, len(pngs) // min(len(pngs), 40))
        pw = min(420, width)
        ph = int(pw * height / width)
        frames_img = []
        for png in pngs[::step]:
            im = Image.open(png).resize((pw, ph), Image.Resampling.LANCZOS)
            frames_img.append(im.convert("P", palette=Image.Palette.ADAPTIVE, colors=240))
        frames_img[0].save(
            gif_path,
            save_all=True,
            append_images=frames_img[1:],
            duration=int(1000 / max(fps, 1)),
            loop=0,
            optimize=True,
        )
        Image.open(pngs[len(pngs) // 3]).save(out / "preview_frame.png")
        print(f"[plasma-assets] preview → {gif_path} (+ preview_frame.png)")

    if args.install or args.as_default:
        PREBUILTS.mkdir(parents=True, exist_ok=True)
        dest = PREBUILTS / "bootanimation_plasma.zip"
        shutil.copy2(zip_path, dest)
        print(f"[plasma-assets] installed {dest}")
        if args.as_default:
            shutil.copy2(zip_path, PREBUILTS / "bootanimation.zip")
            print(f"[plasma-assets] set default {PREBUILTS / 'bootanimation.zip'}")

    credit = out / "CREDIT_XtGGRt.txt"
    credit.write_text(
        "Auroras by nimitz 2017 (@stormoid)\n"
        "https://www.shadertoy.com/view/XtGGRt\n"
        "License: CC BY-NC-SA 3.0 Unported (upstream Shadertoy / author terms)\n"
        "Local frag: vendor/auroraos/bootanimation/shaders/XtGGRt_auroras.frag\n",
        encoding="utf-8",
    )

    print("[plasma-assets] done (XtGGRt)")
    return 0


def build_argparser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--out", type=Path, default=DEFAULT_OUT)
    p.add_argument("--width", type=int, default=CERRO_W)
    p.add_argument("--height", type=int, default=CERRO_H)
    p.add_argument("--fps", type=int, default=30)
    p.add_argument("--frames", type=int, default=90, help="loop length (default 3s @ 30fps)")
    p.add_argument("--start-time", type=float, default=8.0, help="iTime start (nice look around 8s)")
    p.add_argument("--supersample", type=int, default=1)
    p.add_argument("--text", default="AuroraAOSP")
    p.add_argument("--subtitle", default="Voltage · cerro")
    p.add_argument("--no-glow", action="store_true")
    p.add_argument("--logo-sizes", type=int, nargs="+", default=[512, 1024])
    p.add_argument("--preview", action="store_true")
    p.add_argument("--preview-gif", action="store_true")
    p.add_argument("--install", action="store_true")
    p.add_argument("--as-default", action="store_true")
    return p


def main(argv: list[str] | None = None) -> int:
    args = build_argparser().parse_args(argv)
    if args.preview:
        args.width = 540
        args.height = 1200
        args.frames = 36
        args.fps = 24
        args.supersample = 1
        args.preview_gif = True
        args.logo_sizes = [256, 512]
    if args.text == "":
        args.text = None
    if args.frames < 2:
        print("--frames must be >= 2", file=sys.stderr)
        return 2
    return generate(args)


if __name__ == "__main__":
    raise SystemExit(main())
