#!/usr/bin/env python3
"""Redesigned NEXTAOSP bootanimation schemes — Chiaroscuro Optics (v1, v2, v3)."""
from __future__ import annotations

import math
from typing import Dict, Tuple

import numpy as np

from render_core import (
    cairo_mask_surface,
    cairo_mask_to_float,
    clamp01,
    ease_in_out_cubic,
    ease_out_expo_like,
    finalize_frame_u8,
    gaussian_blur,
    hex_to_linear_rgb,
    multi_tier_bloom,
    progressive_vertical_blur,
    remap,
    render_tracked_text_mask,
)


def _n_bounds(w: int, h: int, cfg: Dict, scheme: str) -> Tuple[float, float, float, float, float]:
    s = float(min(w, h))
    nw = s * float(cfg[f"n_width_ratio_{scheme}"])
    nh = nw * float(cfg[f"n_aspect_{scheme}"])
    sw = nw * float(cfg.get(f"stroke_ratio_{scheme}", 0.132))
    cx = w * 0.5
    cy = h * float(cfg.get("center_y_ratio", 0.475))
    return cx - nw * 0.5, cy - nh * 0.5, nw, nh, sw


def _sculpted_n_masks(
    w: int,
    h: int,
    x0: float,
    y0: float,
    nw: float,
    nh: float,
    sw: float,
    pillar_prog: float = 1.0,
    diag_prog: float = 1.0,
    split_y: float | None = None,
) -> Tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Architectural N monogram with optically compensated diagonal & clean miter joints."""
    x1 = x0 + nw
    y1 = y0 + nh
    ym = split_y if split_y is not None else (y0 + nh * 0.52)
    # Optical compensation so the diagonal matches vertical stroke visual weight
    sw_diag = sw * 1.12

    def make_pillar(px: float) -> np.ndarray:
        surf, ctx, ss = cairo_mask_surface(w, h, ss=2)
        if pillar_prog > 0.001:
            up_h = (ym - y0) * pillar_prog
            dn_h = (y1 - ym) * pillar_prog
            ctx.rectangle(px, ym - up_h, sw, up_h + dn_h)
            ctx.fill()
        return cairo_mask_to_float(surf, w, h, ss)

    left_m = make_pillar(x0)
    right_m = make_pillar(x1 - sw)

    surf, ctx, ss = cairo_mask_surface(w, h, ss=2)
    if diag_prog > 0.001:
        p = clamp01(diag_prog)
        ctx.save()
        ctx.rectangle(x0 - 2.0, y0, nw + 4.0, nh * p)
        ctx.clip()
        ctx.move_to(x0, y0)
        ctx.line_to(x0 + sw_diag, y0)
        ctx.line_to(x1, y1)
        ctx.line_to(x1 - sw_diag, y1)
        ctx.close_path()
        ctx.fill()
        ctx.restore()
    diag_m = cairo_mask_to_float(surf, w, h, ss)
    return left_m, right_m, diag_m


def _make_subtext_mask(w: int, h: int, cfg: Dict, x0: float, y0: float, nw: float, nh: float, y_offset_ratio: float = 0.48) -> np.ndarray | None:
    if not cfg.get("enable_subtext", True):
        return None
    mode = cfg.get("subtext_mode", "bottom")
    font_path = cfg.get("subtext_font", "/data/AuroraAOSP/AuroraAOSP-bootanim/fonts/Roboto-Thin.ttf")
    if mode == "side":
        font_size = max(12, int(round(nh * 0.135)))
        return render_tracked_text_mask(w, h, "EXTAOSP", font_path, font_size, x0 + nw + nw * 0.12, y0 + nh * 0.50, tracking=0.26, align="left")
    font_size = max(11, int(round(min(w, h) * 0.020)))
    return render_tracked_text_mask(w, h, "NEXTAOSP", font_path, font_size, w * 0.5, y0 + nh + nh * y_offset_ratio, tracking=0.62, align="center")


# ============================================================================
# SCHEME 1 (REDESIGN): Horizon Obsidian × Confined Prism Refraction
# ============================================================================
def render_v1_frame(
    w: int,
    h: int,
    cfg: Dict,
    part: str,
    t: float,
    seed: int = 0,
    subtext_cache: np.ndarray | None = None,
) -> np.ndarray:
    """Sculpted N hovering over obsidian glass with confined internal Prism chromatic caustic."""
    x0, y0, nw, nh, sw = _n_bounds(w, h, cfg, "v1")
    y_mid = y0 + nh * float(cfg.get("horizon_ratio_v1", 0.52))
    y_mid_i = int(round(y_mid))
    y1 = y0 + nh
    cx = x0 + nw * 0.5
    s = float(min(w, h))

    violet_rgb = hex_to_linear_rgb(cfg.get("prism_accent_hex", "#B8A9F5"))
    cyan_rgb = hex_to_linear_rgb(cfg.get("prism_accent_alt_hex", "#9FC9FF"))
    cool_white = hex_to_linear_rgb("#F4F7FF")
    refl_gain = float(cfg.get("reflection_gain_v1", 0.36))

    # Timeline choreography (restrained, authored motion)
    pillar_p = 1.0
    diag_p = 1.0
    glint_alpha = 1.0
    prism_energy = 1.0
    sweep_phase = -1.0
    global_fade = 1.0
    subtext_alpha = 0.0
    spark = 0.0

    if part == "static":
        subtext_alpha = 0.042
    elif part == "part0":
        # Smooth horizon emergence -> twin monoliths rise -> diagonal shears through prism plane
        glint_alpha = ease_out_expo_like(remap(t, 0.0, 0.24))
        pillar_p = ease_out_expo_like(remap(t, 0.14, 0.62))
        diag_p = ease_out_expo_like(remap(t, 0.42, 0.88))
        spark = math.exp(-(((t - 0.64) / 0.11) ** 2)) * 0.90
        prism_energy = ease_out_expo_like(remap(t, 0.50, 0.78)) * (1.0 + spark * 0.65)
        subtext_alpha = 0.042 * ease_out_expo_like(remap(t, 0.74, 1.0))
    elif part == "part1":
        wave = 0.5 - 0.5 * math.cos(2.0 * math.pi * t)
        prism_energy = 0.90 + 0.22 * wave
        glint_alpha = 0.86 + 0.14 * wave
        sweep_phase = t
        subtext_alpha = 0.036 + 0.010 * wave
    elif part == "part2":
        fade = 1.0 - ease_in_out_cubic(remap(t, 0.35, 1.0))
        global_fade = fade
        glint_alpha = fade
        prism_energy = (1.0 + 0.30 * math.sin(math.pi * remap(t, 0.0, 0.55))) * fade
        subtext_alpha = (0.042 + 0.055 * math.sin(math.pi * remap(t, 0.05, 0.65))) * (1.0 - ease_in_out_cubic(remap(t, 0.50, 1.0)))

    left_m, right_m, diag_m = _sculpted_n_masks(w, h, x0, y0, nw, nh, sw, pillar_p, diag_p, split_y=y_mid)
    n_mask = np.clip(left_m + right_m + diag_m, 0.0, 1.0)

    ys = np.arange(h, dtype=np.float32)[:, None]
    xs = np.arange(w, dtype=np.float32)[None, :]

    # Architectural 2px obsidian separation gap at horizon (no cheap merged blur)
    gap_half = max(0.85, s * 0.0011)
    upper_w = np.clip((y_mid - gap_half - ys) + 0.5, 0.0, 1.0)
    lower_w = np.clip((ys - (y_mid + gap_half)) + 0.5, 0.0, 1.0)

    # Sculptural luminance gradient on upper monolith (brightest near horizon plane, velvety silver toward top)
    above_u = np.clip((y_mid - ys) / max(1.0, (y_mid - y0)), 0.0, 1.0)
    sculpt_grad = 0.66 + 0.34 * np.exp(-((above_u / 0.72) ** 1.35))
    # Subtle micro-sheen along top-left to bottom-right diagonal plane
    diag_lift = 1.0 + 0.08 * diag_m

    # Slow dark-current sweep during part1
    sweep_boost = np.zeros((h, w), dtype=np.float32)
    if sweep_phase >= 0.0:
        u = (xs - x0) / max(1.0, nw)
        d = np.sin(math.pi * (u * 0.62 - sweep_phase))
        sweep_boost = (0.18 * np.exp(-((d / 0.20) ** 2)) * n_mask).astype(np.float32)

    upper_body = (n_mask * upper_w * (sculpt_grad * diag_lift + sweep_boost))[:, :, None] * cool_white[None, None, :]

    # Obsidian glass reflection below the 2px gap
    dist_below = np.maximum(0.0, (ys - (y_mid + gap_half)) / max(1.0, (y1 - y_mid)))
    refl_decay = np.exp(-dist_below * 2.55) * np.clip(1.0 - np.maximum(0.0, dist_below - 0.80) / 0.28, 0.0, 1.0)
    lower_raw = (n_mask * lower_w * refl_gain * refl_decay * (1.0 + sweep_boost * 0.7))[:, :, None] * cool_white[None, None, :]
    lower_refl = progressive_vertical_blur(
        lower_raw,
        y_start=y_mid_i,
        y_end=min(h - 1, int(round(y1 + nh * 0.08))),
        max_sigma_y=max(3.2, nw * 0.045),
        max_sigma_x=max(1.2, nw * 0.016),
    )
    lower_refl *= lower_w[:, :, None]

    # Confined Prism Refraction: strictly lives ON the horizon cut of the N strokes (NO cheesy laser sticking outside!)
    seam_y = np.exp(-0.5 * ((ys - y_mid) / max(1.1, s * 0.0015)) ** 2)
    # Confine horizontally to N's actual stroke footprint (slightly feathered)
    stroke_footprint = gaussian_blur(n_mask, max(2.0, nw * 0.022), max(1.2, nw * 0.010))
    # Focal intensity peaks at diagonal crossing (cx)
    focal = 0.25 + 0.95 * np.exp(-0.5 * ((xs - cx) / max(10.0, sw * 1.55)) ** 2)

    prism_mask = seam_y * stroke_footprint * focal * prism_energy * glint_alpha
    # Directional spectral split (violet left, ice-cyan right) + downward caustic bleed into reflection
    disp = max(1, int(round(s * 0.0022)))
    m_left = np.roll(prism_mask, -disp, axis=1)
    m_right = np.roll(prism_mask, disp, axis=1)
    prism_caustic = (
        m_left[:, :, None] * violet_rgb[None, None, :] * 0.85
        + m_right[:, :, None] * cyan_rgb[None, None, :] * 0.78
        + (prism_mask * 0.45)[:, :, None] * cool_white[None, None, :]
    )
    # Soft downward spectral reflection pool immediately beneath diagonal crossing
    caustic_pool_y = np.where(ys >= y_mid, np.exp(-((np.maximum(0.0, ys - y_mid)) / max(6.0, nh * 0.14)) ** 1.4), 0.0).astype(np.float32)
    caustic_pool_x = np.exp(-0.5 * ((xs - cx) / max(12.0, nw * 0.24)) ** 2).astype(np.float32)
    caustic_pool = (caustic_pool_y * caustic_pool_x * lower_w * 0.14 * prism_energy * glint_alpha)[:, :, None] * (0.65 * violet_rgb + 0.35 * cyan_rgb)[None, None, :]

    # Restrained optical Bloom (sculptural, not foggy)
    bloom = multi_tier_bloom(
        upper_body * 0.38 + prism_caustic * (0.95 + spark * 0.45),
        ref_width=nw,
        weights=(0.20, 0.10, 0.045),
        radii_ratios=(0.018, 0.068, 0.18),
    )

    linear = (upper_body + lower_refl + prism_caustic + caustic_pool + bloom) * global_fade

    if subtext_alpha > 1e-4:
        st = subtext_cache if subtext_cache is not None else _make_subtext_mask(w, h, cfg, x0, y0, nw, nh, y_offset_ratio=0.45)
        if st is not None:
            linear += (st * subtext_alpha)[:, :, None] * cool_white[None, None, :]

    return finalize_frame_u8(
        linear,
        dither_lsb=float(cfg.get("dither_amplitude_lsb", 1.15)),
        dither_margin_px=int(cfg.get("dither_margin_px", 14)),
        seed=seed,
    )


# ============================================================================
# SCHEME 2 (REDESIGN): Chiaroscuro Aperture — True 3D Darkroom Light Door
# ============================================================================
def render_v2_frame(
    w: int,
    h: int,
    cfg: Dict,
    part: str,
    t: float,
    seed: int = 0,
    subtext_cache: np.ndarray | None = None,
) -> np.ndarray:
    """Cinematic darkroom light door: inverse-square lit diagonal plane + progressive penumbra floor cone."""
    x0, y0, nw, nh, _ = _n_bounds(w, h, cfg, "v2")
    s = float(min(w, h))
    mono_white = hex_to_linear_rgb("#F7F8FA")

    open_p = 1.0
    slit_alpha = 1.0
    frame_alpha = 1.0
    glow_breath = 1.0
    floor_scale = 1.0
    push_scale = 1.0
    mist_alpha = 0.0
    global_fade = 1.0
    subtext_alpha = 0.0

    if part == "static":
        subtext_alpha = 0.036
    elif part == "part0":
        slit_alpha = ease_out_expo_like(remap(t, 0.0, 0.24))
        open_p = ease_out_expo_like(remap(t, 0.20, 0.85))
        frame_alpha = ease_out_expo_like(remap(t, 0.36, 0.92))
        subtext_alpha = 0.036 * ease_out_expo_like(remap(t, 0.78, 1.0))
    elif part == "part1":
        wave = 0.5 - 0.5 * math.cos(2.0 * math.pi * t)
        glow_breath = 0.93 + 0.13 * wave
        floor_scale = 0.985 + 0.030 * wave
        subtext_alpha = 0.032 + 0.008 * wave
    elif part == "part2":
        push_p = ease_in_out_cubic(remap(t, 0.0, 0.85))
        open_p = 1.0 + 0.14 * push_p
        push_scale = 1.0 + 0.065 * push_p
        mist_alpha = 0.26 * math.sin(math.pi * remap(t, 0.06, 0.74))
        global_fade = 1.0 - ease_in_out_cubic(remap(t, 0.44, 1.0))
        subtext_alpha = 0.036 * (1.0 - ease_in_out_cubic(remap(t, 0.0, 0.40)))

    cx, cy = w * 0.5, y0 + nh * 0.5
    nw_s = nw * push_scale
    nh_s = nh * push_scale
    x0_s = cx - nw_s * 0.5
    x1_s = cx + nw_s * 0.5
    y0_s = cy - nh_s * 0.5
    y1_s = cy + nh_s * 0.5

    ys = np.arange(h, dtype=np.float32)[:, None]
    xs = np.arange(w, dtype=np.float32)[None, :]

    # 1) Blazing vertical doorway slit (left stem of N) — crisp optical aperture, NOT a thick flat bar
    slit_w = max(2.2, nw_s * (0.010 + 0.048 * min(1.0, open_p)))
    surf_l, ctx_l, ss = cairo_mask_surface(w, h, ss=2)
    ctx_l.rectangle(x0_s, y0_s, slit_w, nh_s)
    ctx_l.fill()
    left_slit = cairo_mask_to_float(surf_l, w, h, ss)
    # Soft vertical light falloff (strongest in middle-upper aperture)
    vy = np.clip((ys - y0_s) / max(1.0, nh_s), 0.0, 1.0)
    slit_v = np.clip(1.06 - 0.18 * (vy ** 1.4), 0.82, 1.06)
    left_layer = left_slit * slit_v * 1.15 * slit_alpha * glow_breath

    # 2) Swinging 3D perspective door leaf / light corridor forming the diagonal of N
    # Physically shaded by inverse-square falloff from the left light aperture!
    lead_x = x0_s + (x1_s - x0_s) * min(1.10, open_p)
    diag_top_w = max(3.0, nw_s * 0.115 * min(1.0, open_p * 1.15))
    diag_bot_w = max(2.5, nw_s * 0.095 * min(1.0, open_p))
    persp_y = nh_s * 0.035 * (1.0 - min(1.0, open_p))

    surf_d, ctx_d, ss = cairo_mask_surface(w, h, ss=2)
    if open_p > 0.01:
        ctx_d.move_to(x0_s + slit_w * 0.4, y0_s)
        ctx_d.line_to(x0_s + slit_w * 0.4 + diag_top_w, y0_s)
        ctx_d.line_to(lead_x, y1_s - persp_y)
        ctx_d.line_to(max(x0_s + slit_w * 0.5, lead_x - diag_bot_w), y1_s)
        ctx_d.close_path()
        ctx_d.fill()
    diag_mask = cairo_mask_to_float(surf_d, w, h, ss)

    # Inverse-square light falloff across the angled door plane (bright top-left -> velvet charcoal bottom-right)
    u_d = np.clip((xs - x0_s) / max(1.0, nw_s), 0.0, 1.3)
    v_d = np.clip((ys - y0_s) / max(1.0, nh_s), 0.0, 1.3)
    dist_hinge = 0.62 * u_d + 0.38 * v_d
    inv_sq = 1.0 / (1.0 + 2.2 * (dist_hinge ** 1.65))
    diag_layer = diag_mask * (0.20 + 0.84 * inv_sq) * min(1.0, open_p * 1.2) * glow_breath

    # Crisp specular leading edge along the outer diagonal rim (gives razor-sharp architectural definition)
    surf_e, ctx_e, ss = cairo_mask_surface(w, h, ss=2)
    if open_p > 0.05:
        ctx_e.set_line_width(max(1.2, s * 0.0014))
        ctx_e.move_to(x0_s + slit_w * 0.4 + diag_top_w, y0_s)
        ctx_e.line_to(lead_x, y1_s - persp_y)
        ctx_e.stroke()
    edge_mask = cairo_mask_to_float(surf_e, w, h, ss)
    diag_layer = np.maximum(diag_layer, edge_mask * (0.35 + 0.55 * inv_sq) * glow_breath)

    # 3) Right ultra-fine specular doorframe catching bounce light (clean vertical hairline, no stray tick)
    frame_w = max(1.3, s * 0.0016)
    surf_r, ctx_r, ss = cairo_mask_surface(w, h, ss=2)
    ctx_r.rectangle(x1_s - frame_w, y0_s, frame_w, nh_s)
    ctx_r.fill()
    right_frame = cairo_mask_to_float(surf_r, w, h, ss)
    # Illuminated strongest at bottom-right where light reaches the sill, fading gracefully upward
    right_bounce = 0.10 + 0.72 * (np.clip(vy, 0.0, 1.0) ** 1.35)
    right_layer = right_frame * right_bounce * frame_alpha * glow_breath

    # 4) Physically progressive penumbra floor light pool (sharp near sill, wide velvety penumbra downward)
    floor_depth = nh_s * 0.92 * floor_scale * min(1.0, open_p)
    floor_spread = nw_s * 0.62 * floor_scale * min(1.0, open_p)
    surf_f, ctx_f, ss = cairo_mask_surface(w, h, ss=2)
    if floor_depth > 2.0:
        ctx_f.move_to(x0_s, y1_s)
        ctx_f.line_to(lead_x, y1_s)
        ctx_f.line_to(lead_x + floor_spread, y1_s + floor_depth)
        ctx_f.line_to(x0_s + nw_s * 0.24, y1_s + floor_depth)
        ctx_f.close_path()
        ctx_f.fill()
    floor_raw = cairo_mask_to_float(surf_f, w, h, ss)
    fy = np.clip((ys - y1_s) / max(1.0, floor_depth), 0.0, 1.0)
    fx = np.clip((xs - x0_s) / max(1.0, (nw_s + floor_spread)), 0.0, 1.0)
    # Physical inverse-square floor falloff (smoothly hits 0 well before polygon bottom)
    floor_atten = (1.0 / (1.0 + 18.0 * (fy ** 2.1))) * ((1.0 - fy) ** 2.2) * (1.0 - 0.32 * fx) * 0.34
    floor_penumbra = progressive_vertical_blur(
        floor_raw * floor_atten,
        y_start=int(round(y1_s)),
        y_end=min(h - 1, int(round(y1_s + floor_depth * 0.85))),
        max_sigma_y=max(9.0, nw_s * 0.11),
        max_sigma_x=max(9.0, nw_s * 0.11),
    )
    floor_clip = np.clip((ys - (y1_s - 1.0)) / 2.5, 0.0, 1.0)
    floor_layer = floor_penumbra * floor_clip * glow_breath

    base_luma = np.clip(left_layer + diag_layer * 0.92 + right_layer, 0.0, 1.4) + floor_layer
    base_rgb = base_luma[:, :, None] * mono_white[None, None, :]

    # Restrained atmospheric bloom concentrated on the luminous left slit
    bloom_src = (left_layer * 0.85 + diag_layer * 0.24)[:, :, None] * mono_white[None, None, :]
    bloom = multi_tier_bloom(
        bloom_src,
        ref_width=nw_s,
        weights=(0.24, 0.12, 0.055),
        radii_ratios=(0.020, 0.080, 0.22),
    )

    linear = base_rgb + bloom
    if mist_alpha > 1e-4:
        linear += gaussian_blur(base_rgb, max(12.0, nw_s * 0.18)) * mist_alpha
    linear *= global_fade

    if subtext_alpha > 1e-4:
        st = subtext_cache if subtext_cache is not None else _make_subtext_mask(w, h, cfg, x0, y0, nw, nh, y_offset_ratio=0.78)
        if st is not None:
            linear += (st * subtext_alpha)[:, :, None] * mono_white[None, None, :]

    return finalize_frame_u8(
        linear,
        dither_lsb=float(cfg.get("dither_amplitude_lsb", 1.15)),
        dither_margin_px=int(cfg.get("dither_margin_px", 14)),
        seed=seed,
    )


# ============================================================================
# SCHEME 3 (REDESIGN): Solstice Dawn — Volumetric Limb-Darkening + Invisible Waterline
# ============================================================================
def render_v3_frame(
    w: int,
    h: int,
    cfg: Dict,
    part: str,
    t: float,
    seed: int = 0,
    subtext_cache: np.ndarray | None = None,
) -> np.ndarray:
    """HarmonyOS-grade volumetric dawn optics: hot horizon core, limb darkening upward, silky water reflection."""
    x0, y0, nw, nh, sw = _n_bounds(w, h, cfg, "v3")
    y_water = y0 + nh * float(cfg.get("waterline_ratio_v3", 0.54))
    y_water_i = int(round(y_water))
    y1 = y0 + nh
    cx = x0 + nw * 0.5
    s = float(min(w, h))

    pure_white = hex_to_linear_rgb("#FFFFFF")
    outer_tint = hex_to_linear_rgb(cfg.get("v3_outer_tint_hex", "#D6EEFF"))
    tint_mix = float(cfg.get("v3_outer_tint_mix", 0.06))
    refl_gain = float(cfg.get("reflection_gain_v3", 0.32))

    ys = np.arange(h, dtype=np.float32)[:, None]
    xs = np.arange(w, dtype=np.float32)[None, :]

    left_m, right_m, diag_m = _sculpted_n_masks(w, h, x0, y0, nw, nh, sw, 1.0, 1.0, split_y=y_water)
    n_mask = np.clip(left_m + right_m + diag_m, 0.0, 1.0)

    reveal_mask = np.ones((h, w), dtype=np.float32)
    dawn_point = 0.0
    bloom_gain = 1.0
    bloom_radius_scale = 1.0
    refl_mod = 1.0
    collapse_line = 0.0
    collapse_width = nw
    body_gain = 1.0
    subtext_alpha = 0.0

    if part == "static":
        subtext_alpha = 0.040
    elif part == "part0":
        dawn_in = ease_out_expo_like(remap(t, 0.0, 0.26))
        dawn_out = 1.0 - ease_in_out_cubic(remap(t, 0.25, 0.68))
        dawn_point = dawn_in * dawn_out * 1.15
        rad_p = ease_out_expo_like(remap(t, 0.18, 0.85))
        max_r = math.hypot(nw * 0.88, nh * 0.88)
        dist = np.sqrt(((xs - cx) / 1.06) ** 2 + ((ys - y_water) / 0.94) ** 2)
        edge = max(14.0, nw * 0.24)
        reveal_mask = np.clip((rad_p * max_r - dist) / edge + 0.5, 0.0, 1.0).astype(np.float32)
        bloom_gain = 0.50 + 0.50 * ease_out_expo_like(remap(t, 0.34, 0.96))
        subtext_alpha = 0.040 * ease_out_expo_like(remap(t, 0.72, 1.0))
    elif part == "part1":
        wave = 0.5 - 0.5 * math.cos(2.0 * math.pi * t)
        bloom_gain = 0.86 + 0.26 * wave
        bloom_radius_scale = 0.94 + 0.12 * wave
        refl_mod = 0.88 + 0.20 * wave
        subtext_alpha = 0.036 + 0.010 * wave
    elif part == "part2":
        conv = ease_in_out_cubic(remap(t, 0.0, 0.58))
        half_band = max(1.2, (nh * 0.65) * (1.0 - conv))
        reveal_mask = np.exp(-0.5 * (np.maximum(0.0, np.abs(ys - y_water) - half_band * 0.45) / max(1.5, half_band * 0.55)) ** 2).astype(np.float32)
        body_gain = 1.0 - ease_in_out_cubic(remap(t, 0.45, 0.78))
        line_env = math.sin(math.pi * remap(t, 0.32, 0.96))
        collapse_line = (line_env ** 1.4) * 1.15
        collapse_width = nw * (1.12 - 1.05 * ease_in_out_cubic(remap(t, 0.56, 1.0)))
        subtext_alpha = 0.040 * (1.0 - ease_in_out_cubic(remap(t, 0.0, 0.40)))

    # Invisible waterline optical split (smooth 3px optical feather, NO drawn line)
    upper_w = np.clip((y_water - ys) / 3.0 + 0.5, 0.0, 1.0)
    lower_w = 1.0 - upper_w

    # Volumetric limb-darkening above waterline: blazing white core right at dawn line,
    # rolling off smoothly to luminous pearl-silver toward the upper tips!
    above_u = np.clip((y_water - ys) / max(1.0, (y_water - y0)), 0.0, 1.0)
    dawn_intensity = 0.52 + 0.78 * np.exp(-((above_u / 0.58) ** 1.25))
    upper_body = (n_mask * reveal_mask * upper_w * dawn_intensity * body_gain)[:, :, None] * pure_white[None, None, :]

    # Calm obsidian water reflection: immediate luminance drop + anisotropic horizontal shimmer blur
    below_u = np.maximum(0.0, (ys - y_water) / max(1.0, (y1 - y_water)))
    refl_decay = np.exp(-below_u * 2.55) * np.clip(1.0 - np.maximum(0.0, below_u - 0.80) / 0.28, 0.0, 1.0)
    lower_raw = (n_mask * reveal_mask * lower_w * refl_gain * refl_mod * refl_decay * body_gain)[:, :, None] * pure_white[None, None, :]
    lower_refl = progressive_vertical_blur(
        lower_raw,
        y_start=y_water_i,
        y_end=min(h - 1, int(round(y1 + nh * 0.12))),
        max_sigma_y=max(4.5, nw * 0.062),
        max_sigma_x=max(4.0, nw * 0.052),
    )
    lower_refl *= lower_w[:, :, None]

    # Atmospheric dawn horizon haze concentrated softly along the invisible waterline
    haze_y = np.exp(-0.5 * ((ys - y_water) / max(8.0, nh * 0.085)) ** 2)
    haze_x = np.exp(-0.5 * ((xs - cx) / max(24.0, nw * 0.62)) ** 2)
    horizon_haze = (haze_y * haze_x * 0.095 * bloom_gain * body_gain)[:, :, None] * ((1.0 - tint_mix * 2.0) * pure_white + (tint_mix * 2.0) * outer_tint)[None, None, :]

    # Velvety 3-tier optical Bloom driven most strongly by the hot dawn core near the waterline
    bloom_src = upper_body * (0.45 + 0.75 * np.exp(-((above_u / 0.38) ** 2)))[:, :, None]
    bloom = multi_tier_bloom(
        bloom_src,
        ref_width=nw * bloom_radius_scale,
        weights=(0.28 * bloom_gain, 0.16 * bloom_gain, 0.085 * bloom_gain),
        radii_ratios=(0.020, 0.085, 0.240),
        outer_tint_rgb=outer_tint,
        outer_tint_mix=tint_mix,
    )

    linear = upper_body + lower_refl + bloom + horizon_haze

    if dawn_point > 1e-4:
        r_sig = max(8.0, nw * 0.16)
        pt = np.exp(-0.5 * (((xs - cx) / (r_sig * 1.45)) ** 2 + ((ys - y_water) / (r_sig * 0.50)) ** 2))
        linear += (pt * dawn_point)[:, :, None] * ((1.0 - tint_mix * 2.0) * pure_white + (tint_mix * 2.0) * outer_tint)[None, None, :]

    if collapse_line > 1e-4 and collapse_width > 2.0:
        ly = np.exp(-0.5 * ((ys - y_water) / max(1.0, s * 0.0014)) ** 2)
        lx = np.clip(1.0 - np.abs(xs - cx) / max(1.0, collapse_width * 0.5), 0.0, 1.0) ** 1.2
        line_luma = ly * lx * collapse_line
        linear += line_luma[:, :, None] * pure_white[None, None, :]
        linear += multi_tier_bloom(
            line_luma[:, :, None] * pure_white[None, None, :],
            ref_width=nw * 0.65,
            weights=(0.24, 0.12, 0.05),
            radii_ratios=(0.02, 0.07, 0.18),
            outer_tint_rgb=outer_tint,
            outer_tint_mix=tint_mix,
        )

    if subtext_alpha > 1e-4:
        st = subtext_cache if subtext_cache is not None else _make_subtext_mask(w, h, cfg, x0, y0, nw, nh, y_offset_ratio=0.45)
        if st is not None:
            linear += (st * subtext_alpha)[:, :, None] * pure_white[None, None, :]

    return finalize_frame_u8(
        linear,
        dither_lsb=float(cfg.get("dither_amplitude_lsb", 1.15)),
        dither_margin_px=int(cfg.get("dither_margin_px", 14)),
        seed=seed,
    )


SCHEMES = {
    "v1": ("Horizon Obsidian × Prism", render_v1_frame),
    "v2": ("Chiaroscuro Light Door", render_v2_frame),
    "v3": ("Solstice Dawn × Waterline", render_v3_frame),
}
