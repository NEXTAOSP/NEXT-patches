#!/usr/bin/env python3
"""High-precision Linear-RGB Float32 optical rendering core for NEXTAOSP bootanimation."""
from __future__ import annotations

import math
from typing import Tuple

import cairo
import numpy as np
from PIL import Image, ImageDraw, ImageFont


def hex_to_linear_rgb(hex_color: str) -> np.ndarray:
    s = hex_color.lstrip("#")
    rgb = np.array([int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16)], dtype=np.float32) / 255.0
    return srgb_to_linear(rgb)


def srgb_to_linear(x: np.ndarray) -> np.ndarray:
    return np.where(x <= 0.04045, x / 12.92, np.power(np.clip((x + 0.055) / 1.055, 0.0, 1e6), 2.4)).astype(np.float32)


def linear_to_srgb(x: np.ndarray) -> np.ndarray:
    x = np.clip(x, 0.0, 1.0)
    return np.where(x <= 0.0031308, x * 12.92, 1.055 * np.power(x, 1.0 / 2.4) - 0.055).astype(np.float32)


def cubic_bezier(p1x: float, p1y: float, p2x: float, p2y: float, t: float) -> float:
    """Evaluate 1D cubic bezier easing y(t) where x(u) = t."""
    t = max(0.0, min(1.0, t))
    if t <= 0.0:
        return 0.0
    if t >= 1.0:
        return 1.0
    # Newton-Raphson for u
    u = t
    for _ in range(8):
        inv = 1.0 - u
        x = 3.0 * inv * inv * u * p1x + 3.0 * inv * u * u * p2x + u * u * u
        dx = 3.0 * inv * inv * p1x + 6.0 * inv * u * (p2x - p1x) + 3.0 * u * u * (1.0 - p2x)
        if abs(dx) < 1e-6:
            break
        u = max(0.0, min(1.0, u - (x - t) / dx))
    inv = 1.0 - u
    return 3.0 * inv * inv * u * p1y + 3.0 * inv * u * u * p2y + u * u * u


def ease_out_expo_like(t: float) -> float:
    return cubic_bezier(0.22, 1.0, 0.36, 1.0, t)


def ease_in_out_cubic(t: float) -> float:
    t = max(0.0, min(1.0, t))
    return 4.0 * t * t * t if t < 0.5 else 1.0 - ((-2.0 * t + 2.0) ** 3) / 2.0


def clamp01(x: float) -> float:
    return max(0.0, min(1.0, x))


def remap(t: float, t0: float, t1: float) -> float:
    if t1 <= t0:
        return 1.0 if t >= t1 else 0.0
    return clamp01((t - t0) / (t1 - t0))


def _gaussian_kernel_1d(sigma: float) -> np.ndarray:
    if sigma < 0.25:
        return np.array([1.0], dtype=np.float32)
    radius = max(1, int(math.ceil(sigma * 3.0)))
    x = np.arange(-radius, radius + 1, dtype=np.float32)
    k = np.exp(-0.5 * (x / sigma) ** 2)
    k /= k.sum()
    return k.astype(np.float32)


def _convolve1d_axis(arr: np.ndarray, kernel: np.ndarray, axis: int) -> np.ndarray:
    """Fast 1D zero-padded convolution along axis 0 or 1 for 2D or 3D float32 arrays."""
    r = len(kernel) // 2
    if r == 0:
        return arr.copy()
    if axis == 0:
        pad_width = ((r, r), (0, 0)) if arr.ndim == 2 else ((r, r), (0, 0), (0, 0))
        padded = np.pad(arr, pad_width, mode="constant", constant_values=0.0)
        # Vectorized sliding sum
        out = np.zeros_like(arr, dtype=np.float32)
        h = arr.shape[0]
        for i, w in enumerate(kernel):
            out += w * padded[i : i + h]
        return out
    else:
        pad_width = ((0, 0), (r, r)) if arr.ndim == 2 else ((0, 0), (r, r), (0, 0))
        padded = np.pad(arr, pad_width, mode="constant", constant_values=0.0)
        out = np.zeros_like(arr, dtype=np.float32)
        w_len = arr.shape[1]
        for i, w in enumerate(kernel):
            out += w * padded[:, i : i + w_len]
        return out


def gaussian_blur(arr: np.ndarray, sigma_x: float, sigma_y: float | None = None) -> np.ndarray:
    """High-precision Float32 Gaussian blur (downsamples automatically for large sigmas for speed)."""
    if sigma_y is None:
        sigma_y = sigma_x
    if sigma_x < 0.3 and sigma_y < 0.3:
        return arr.copy()

    # For large sigma, downsample -> blur -> bilinear upsample (visually identical, 10-30x faster)
    max_s = max(sigma_x, sigma_y)
    if max_s > 14.0:
        scale = 4 if max_s > 36.0 else 2
        h, w = arr.shape[:2]
        sh, sw = max(4, h // scale), max(4, w // scale)
        # Area downsample by block reshape or PIL float
        if arr.ndim == 2:
            small = np.array(Image.fromarray(arr, mode="F").resize((sw, sh), Image.Resampling.BILINEAR), dtype=np.float32)
            blurred = gaussian_blur(small, sigma_x / scale, sigma_y / scale)
            return np.array(Image.fromarray(blurred, mode="F").resize((w, h), Image.Resampling.BILINEAR), dtype=np.float32)
        else:
            out = np.empty_like(arr, dtype=np.float32)
            for c in range(arr.shape[2]):
                small = np.array(Image.fromarray(arr[:, :, c], mode="F").resize((sw, sh), Image.Resampling.BILINEAR), dtype=np.float32)
                blurred = gaussian_blur(small, sigma_x / scale, sigma_y / scale)
                out[:, :, c] = np.array(Image.fromarray(blurred, mode="F").resize((w, h), Image.Resampling.BILINEAR), dtype=np.float32)
            return out

    out = arr
    if sigma_x >= 0.3:
        kx = _gaussian_kernel_1d(sigma_x)
        out = _convolve1d_axis(out, kx, axis=1)
    if sigma_y >= 0.3:
        ky = _gaussian_kernel_1d(sigma_y)
        out = _convolve1d_axis(out, ky, axis=0)
    return out


def multi_tier_bloom(
    img_linear: np.ndarray,
    ref_width: float,
    weights: Tuple[float, float, float] = (0.28, 0.16, 0.08),
    radii_ratios: Tuple[float, float, float] = (0.02, 0.08, 0.22),
    outer_tint_rgb: np.ndarray | None = None,
    outer_tint_mix: float = 0.0,
) -> np.ndarray:
    """3-tier Linear RGB optical Bloom."""
    b1 = gaussian_blur(img_linear, max(1.0, ref_width * radii_ratios[0])) * weights[0]
    b2 = gaussian_blur(img_linear, max(2.0, ref_width * radii_ratios[1])) * weights[1]
    b3 = gaussian_blur(img_linear, max(4.0, ref_width * radii_ratios[2])) * weights[2]
    if outer_tint_rgb is not None and outer_tint_mix > 0.0:
        tint = (1.0 - outer_tint_mix) + outer_tint_mix * outer_tint_rgb[None, None, :]
        b3 = b3 * tint
    return b1 + b2 + b3


def progressive_vertical_blur(
    img: np.ndarray,
    y_start: int,
    y_end: int,
    max_sigma_y: float,
    max_sigma_x: float = 0.0,
) -> np.ndarray:
    """Blend 4 blur levels progressively from y_start (sharp) to y_end (heavily diffused)."""
    if y_end <= y_start:
        return img.copy()
    h = img.shape[0]
    b0 = img
    b1 = gaussian_blur(img, max_sigma_x * 0.25, max_sigma_y * 0.22)
    b2 = gaussian_blur(img, max_sigma_x * 0.60, max_sigma_y * 0.55)
    b3 = gaussian_blur(img, max_sigma_x * 1.00, max_sigma_y * 1.00)

    ys = np.arange(h, dtype=np.float32)
    t = np.clip((ys - y_start) / max(1.0, float(y_end - y_start)), 0.0, 1.0)
    # Smooth piecewise weights across 4 levels: 0.0, 0.33, 0.66, 1.0
    s = t * 3.0
    w0 = np.clip(1.0 - s, 0.0, 1.0)
    w1 = np.clip(1.0 - np.abs(s - 1.0), 0.0, 1.0)
    w2 = np.clip(1.0 - np.abs(s - 2.0), 0.0, 1.0)
    w3 = np.clip(s - 2.0, 0.0, 1.0)

    if img.ndim == 3:
        w0, w1, w2, w3 = w0[:, None, None], w1[:, None, None], w2[:, None, None], w3[:, None, None]
    else:
        w0, w1, w2, w3 = w0[:, None], w1[:, None], w2[:, None], w3[:, None]
    return b0 * w0 + b1 * w1 + b2 * w2 + b3 * w3


def cairo_mask_surface(width: int, height: int, ss: int = 2):
    """Create a supersampled grayscale Cairo surface + context."""
    sw, sh = width * ss, height * ss
    surf = cairo.ImageSurface(cairo.FORMAT_A8, sw, sh)
    ctx = cairo.Context(surf)
    ctx.set_antialias(cairo.ANTIALIAS_BEST)
    ctx.scale(ss, ss)
    return surf, ctx, ss


def cairo_mask_to_float(surf: cairo.ImageSurface, width: int, height: int, ss: int = 2) -> np.ndarray:
    """Convert Cairo A8 surface to [0, 1] float32 mask of shape (height, width)."""
    surf.flush()
    stride = surf.get_stride()
    sw, sh = width * ss, height * ss
    buf = np.frombuffer(surf.get_data(), dtype=np.uint8).reshape(sh, stride)[:, :sw]
    if ss == 1:
        return buf.astype(np.float32) / 255.0
    # Box filter downsample by ss
    arr = buf.reshape(height, ss, width, ss).mean(axis=(1, 3)).astype(np.float32) / 255.0
    return arr


def render_tracked_text_mask(
    width: int,
    height: int,
    text: str,
    font_path: str,
    font_size: int,
    cx: float,
    cy: float,
    tracking: float = 0.25,
    align: str = "center",
) -> np.ndarray:
    """Render crisp tracked text as a [0, 1] float32 mask using 2x supersampling."""
    ss = 2
    img = Image.new("L", (width * ss, height * ss), 0)
    draw = ImageDraw.Draw(img)
    font = ImageFont.truetype(font_path, max(8, int(round(font_size * ss))))
    track_px = font_size * ss * tracking

    advances = []
    for ch in text:
        adv = draw.textlength(ch, font=font)
        advances.append(adv)
    total_w = sum(advances) + track_px * max(0, len(text) - 1)
    ascent, descent = font.getmetrics()
    text_h = ascent + descent

    if align == "left":
        x = cx * ss
    else:
        x = cx * ss - total_w * 0.5
    y = cy * ss - text_h * 0.5

    for i, ch in enumerate(text):
        draw.text((x, y), ch, fill=255, font=font)
        x += advances[i] + track_px

    arr = np.asarray(img, dtype=np.float32).reshape(height, ss, width, ss).mean(axis=(1, 3)) / 255.0
    return arr


def finalize_frame_u8(
    linear_rgb: np.ndarray,
    dither_lsb: float = 1.1,
    dither_margin_px: int = 14,
    seed: int = 0,
) -> np.ndarray:
    """Convert Linear RGB float32 -> sRGB uint8 with masked TPDF dithering (keeps #000000 pure)."""
    # Soft highlight roll-off (filmic shoulder above 0.92 to avoid harsh clipping)
    x = np.maximum(linear_rgb, 0.0)
    # Reinhard-like soft knee only for values > 1.0
    x = np.where(x > 0.85, 0.85 + (x - 0.85) / (1.0 + (x - 0.85) * 1.15), x)
    srgb = linear_to_srgb(x) * 255.0

    # Active glow mask: pixels where signal > 0.25/255, dilated by dither_margin_px
    max_ch = srgb.max(axis=2)
    active = (max_ch > 0.20).astype(np.float32)
    if dither_lsb > 0.0 and active.any():
        # Dilate active region smoothly using a fast blur so pure black outside stays strictly 0
        dilated = gaussian_blur(active, max(2.0, dither_margin_px * 0.45)) > 0.015
        rng = np.random.default_rng(seed)
        h, w = srgb.shape[:2]
        # Monochromatic TPDF noise in [-dither_lsb, +dither_lsb]
        n1 = rng.random((h, w), dtype=np.float32)
        n2 = rng.random((h, w), dtype=np.float32)
        tpdf = (n1 - n2) * dither_lsb
        # Only dither where dilated AND srgb > 0.15 so true black stays 0
        mask = dilated & (max_ch > 0.12)
        srgb = srgb + (tpdf * mask)[:, :, None]

    # Strict pure black preservation outside active mask
    srgb = np.where((max_ch <= 0.12)[:, :, None], 0.0, srgb)
    return np.clip(np.rint(srgb), 0, 255).astype(np.uint8)
