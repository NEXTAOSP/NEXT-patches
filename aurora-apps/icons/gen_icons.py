#!/usr/bin/env python3
"""Aurora 基础应用统一图标生成 — Material 3 tonal 风格。

风格：Material You tonal 配色 —— 浅色同色相容器渐变底 + 深色同色相 glyph
（即 M3 primaryContainer / onPrimaryContainer 的关系），不再是白 glyph + 高饱和渐变。

输入: glyphs/<name>.svg (白色 glyph, 512 viewBox, 居中 60% 安全区；生成时统一染色)
输出: out/<name>/foreground.png (432px adaptive 前景)
      out/<name>/background.png (432px adaptive 背景)
      out/<name>/round.png     (192px legacy 圆形合成)
      out/preview.png
依赖: Pillow + rsvg-convert。
"""
import colorsys
import subprocess
from pathlib import Path

from PIL import Image, ImageDraw

HERE = Path(__file__).parent
GLYPHS = HERE / "glyphs"
OUT = HERE / "out"

ADAPTIVE = 432   # 108dp @ xxxhdpi
LEGACY = 192

# name -> (容器渐变顶, 容器渐变底, glyph 色)  —— M3 primaryContainer/onPrimaryContainer 取色
APPS = {
    "dialer":     ("#D9E2FF", "#B9C6F8", "#0D47A0"),
    "contacts":   ("#A5F0E7", "#7EDDD2", "#00504A"),
    "messages":   ("#B4F2A6", "#93E383", "#0A5300"),
    "clock":      ("#E1E2FF", "#C3C5F9", "#1F2496"),
    "calculator": ("#E9DDFF", "#D3C1F7", "#4A1D96"),
    "music":      ("#FFD8EC", "#F7B6DA", "#7A0E58"),
    "calendar":   ("#FFDCC5", "#F8BE97", "#6F3E00"),
    "gallery":    ("#FFDFA2", "#F6C470", "#5D4200"),
    "weather":    ("#C7E7FF", "#9FCFF5", "#004B70"),
    "files":      ("#E0E2EC", "#C3C6D4", "#44474F"),
}


def hex2rgb(h: str) -> tuple[int, int, int]:
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def gradient(size: int, top: tuple, bottom: tuple) -> Image.Image:
    img = Image.new("RGB", (size, size))
    px = img.load()
    for y in range(size):
        t = y / (size - 1)
        row = tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        for x in range(size):
            px[x, y] = row
    return img


def recolor(img: Image.Image, rgb: tuple) -> Image.Image:
    """白 glyph -> 目标色（保留 alpha）。"""
    out = Image.new("RGBA", img.size)
    px_in, px_out = img.load(), out.load()
    for y in range(img.size[1]):
        for x in range(img.size[0]):
            r, g, b, a = px_in[x, y]
            px_out[x, y] = (*rgb, a)
    return out


def glyph_png(name: str, size: int, rgb: tuple, tag: str) -> Image.Image:
    out = OUT / name / f"fg_{tag}_{size}.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        ["rsvg-convert", "-w", str(size), "-h", str(size),
         "-o", str(out), str(GLYPHS / f"{name}.svg")],
        check=True,
    )
    return recolor(Image.open(out).convert("RGBA"), rgb)


def main() -> None:
    OUT.mkdir(exist_ok=True)
    previews = []
    for name, (top_hex, bot_hex, fg_hex) in APPS.items():
        d = OUT / name
        d.mkdir(exist_ok=True)

        bg_top = hex2rgb(top_hex)
        bg_bot = hex2rgb(bot_hex)
        fg_rgb = hex2rgb(fg_hex)

        gradient(ADAPTIVE, bg_top, bg_bot).save(d / "background.png")
        glyph_png(name, ADAPTIVE, fg_rgb, "m3").save(d / "foreground.png")

        # legacy 圆形合成
        round_img = Image.new("RGBA", (LEGACY, LEGACY), (0, 0, 0, 0))
        round_img.paste(gradient(LEGACY, bg_top, bg_bot), (0, 0))
        g = glyph_png(name, LEGACY, fg_rgb, "m3")
        round_img.paste(g, (0, 0), g)
        mask = Image.new("L", (LEGACY, LEGACY), 0)
        ImageDraw.Draw(mask).ellipse((0, 0, LEGACY, LEGACY), fill=255)
        round_img.putalpha(mask)
        round_img.save(d / "round.png")

        previews.append((name, gradient(LEGACY, bg_top, bg_bot), g))
        print(f"[gen] {name} fg={fg_rgb} bg={bg_top}->{bg_bot}")

    pad = 16
    strip = Image.new("RGBA", (LEGACY * len(previews) + pad * (len(previews) + 1),
                               LEGACY + 2 * pad), (28, 28, 34, 255))
    for i, (_, bg, fg) in enumerate(previews):
        x = pad + i * (LEGACY + pad)
        strip.paste(bg, (x, pad))
        strip.paste(fg, (x, pad), fg)
    strip.save(OUT / "preview.png")
    print(f"[gen] preview -> {OUT / 'preview.png'}")


if __name__ == "__main__":
    main()
