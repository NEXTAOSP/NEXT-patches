#!/usr/bin/env python3
"""Generate museum-grade vector SVG + PNG system logos for NEXTAOSP (Chiaroscuro Optics)."""
from __future__ import annotations

import subprocess
from pathlib import Path

OUT_DIR = Path(__file__).resolve().parent / "logos"


def _svg_v1_icon() -> str:
    """V1: Architectural Horizon Obsidian N with confined Prism spectral seam."""
    return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
  <defs>
    <linearGradient id="v1Upper" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#D4DCEB"/>
      <stop offset="62%" stop-color="#EEF2FA"/>
      <stop offset="100%" stop-color="#FFFFFF"/>
    </linearGradient>
    <linearGradient id="v1Refl" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#D8E0F5" stop-opacity="0.40"/>
      <stop offset="55%" stop-color="#B8A9F5" stop-opacity="0.11"/>
      <stop offset="100%" stop-color="#000000" stop-opacity="0.0"/>
    </linearGradient>
    <linearGradient id="v1Prism" x1="0" y1="0" x2="1" y2="0">
      <stop offset="0%" stop-color="#B8A9F5" stop-opacity="0.22"/>
      <stop offset="38%" stop-color="#B8A9F5" stop-opacity="0.92"/>
      <stop offset="50%" stop-color="#F6F3FF" stop-opacity="1.0"/>
      <stop offset="62%" stop-color="#9FC9FF" stop-opacity="0.92"/>
      <stop offset="100%" stop-color="#9FC9FF" stop-opacity="0.22"/>
    </linearGradient>
    <filter id="v1ReflBlur" x="-15%" y="-15%" width="130%" height="130%">
      <feGaussianBlur stdDeviation="4.5"/>
    </filter>
    <filter id="v1CausticGlow" x="-30%" y="-120%" width="160%" height="340%">
      <feGaussianBlur stdDeviation="5.5" result="b"/>
      <feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge>
    </filter>
    <clipPath id="v1Up"><rect x="0" y="0" width="512" height="257"/></clipPath>
    <clipPath id="v1Dn"><rect x="0" y="263" width="512" height="249"/></clipPath>
    <clipPath id="v1Footprint">
      <rect x="148" y="254" width="30" height="12"/>
      <rect x="334" y="254" width="30" height="12"/>
      <polygon points="234,254 278,254 282,266 238,266"/>
    </clipPath>
    <g id="monogramN">
      <rect x="148" y="122" width="30" height="268"/>
      <rect x="334" y="122" width="30" height="268"/>
      <polygon points="148,122 182,122 364,390 330,390"/>
    </g>
  </defs>
  <rect width="512" height="512" fill="#000000"/>
  <!-- Obsidian glass reflection below 6px optical gap -->
  <g clip-path="url(#v1Dn)">
    <use href="#monogramN" fill="url(#v1Refl)" filter="url(#v1ReflBlur)"/>
  </g>
  <!-- Sculpted upper monolith -->
  <g clip-path="url(#v1Up)">
    <use href="#monogramN" fill="url(#v1Upper)"/>
  </g>
  <!-- Confined Prism refraction strictly on stroke footprints -->
  <g clip-path="url(#v1Footprint)">
    <rect x="144" y="257" width="224" height="5" fill="url(#v1Prism)" filter="url(#v1CausticGlow)"/>
  </g>
</svg>
"""


def _svg_v2_icon() -> str:
    """V2: Chiaroscuro Light Door N — luminous vertical slit + inverse-square lit diagonal + hairline jamb."""
    return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
  <defs>
    <linearGradient id="v2Door" x1="0" y1="0" x2="0.88" y2="1">
      <stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.98"/>
      <stop offset="32%" stop-color="#C8CCD4" stop-opacity="0.72"/>
      <stop offset="72%" stop-color="#6A707C" stop-opacity="0.38"/>
      <stop offset="100%" stop-color="#4A4F5A" stop-opacity="0.26"/>
    </linearGradient>
    <linearGradient id="v2RightJamb" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.10"/>
      <stop offset="65%" stop-color="#FFFFFF" stop-opacity="0.48"/>
      <stop offset="100%" stop-color="#FFFFFF" stop-opacity="0.82"/>
    </linearGradient>
    <linearGradient id="v2Floor" x1="0.1" y1="0" x2="0.45" y2="1">
      <stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.30"/>
      <stop offset="38%" stop-color="#FFFFFF" stop-opacity="0.09"/>
      <stop offset="100%" stop-color="#FFFFFF" stop-opacity="0.0"/>
    </linearGradient>
    <filter id="v2FloorBlur" x="-25%" y="-25%" width="150%" height="150%">
      <feGaussianBlur stdDeviation="11"/>
    </filter>
    <filter id="v2SlitGlow" x="-120%" y="-15%" width="340%" height="130%">
      <feGaussianBlur stdDeviation="8" result="b"/>
      <feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge>
    </filter>
  </defs>
  <rect width="512" height="512" fill="#000000"/>
  <!-- Soft penumbra floor light pool -->
  <polygon points="154,368 358,368 446,482 198,482" fill="url(#v2Floor)" filter="url(#v2FloorBlur)"/>
  <!-- Ultra-fine specular right doorframe -->
  <rect x="355.5" y="106" width="2.8" height="262" fill="url(#v2RightJamb)"/>
  <!-- Inverse-square lit perspective diagonal plane -->
  <polygon points="160,106 186,106 358,368 334,368" fill="url(#v2Door)"/>
  <!-- Specular leading edge -->
  <line x1="186" y1="106" x2="358" y2="368" stroke="#FFFFFF" stroke-opacity="0.45" stroke-width="1.5"/>
  <!-- Blazing vertical aperture slit -->
  <rect x="154" y="106" width="13" height="262" fill="#FFFFFF" filter="url(#v2SlitGlow)"/>
</svg>
"""


def _svg_v3_icon() -> str:
    """V3: Solstice Dawn N — volumetric limb-darkening upper body + silky invisible waterline reflection."""
    return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
  <defs>
    <linearGradient id="v3Upper" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#BFC8D8"/>
      <stop offset="55%" stop-color="#ECF1F8"/>
      <stop offset="100%" stop-color="#FFFFFF"/>
    </linearGradient>
    <linearGradient id="v3Water" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.34"/>
      <stop offset="52%" stop-color="#D6EEFF" stop-opacity="0.09"/>
      <stop offset="100%" stop-color="#000000" stop-opacity="0.0"/>
    </linearGradient>
    <radialGradient id="v3Haze" cx="50%" cy="54%" r="38%">
      <stop offset="0%" stop-color="#EAF6FF" stop-opacity="0.22"/>
      <stop offset="55%" stop-color="#D6EEFF" stop-opacity="0.06"/>
      <stop offset="100%" stop-color="#000000" stop-opacity="0.0"/>
    </radialGradient>
    <filter id="v3Halo" x="-60%" y="-60%" width="220%" height="220%">
      <feGaussianBlur stdDeviation="20"/>
    </filter>
    <filter id="v3ReflBlur" x="-20%" y="-20%" width="140%" height="140%">
      <feGaussianBlur stdDeviation="7"/>
    </filter>
    <clipPath id="v3Up"><rect x="0" y="0" width="512" height="270"/></clipPath>
    <clipPath id="v3Dn"><rect x="0" y="270" width="512" height="242"/></clipPath>
    <g id="monogramNBold">
      <rect x="142" y="120" width="35" height="272"/>
      <rect x="335" y="120" width="35" height="272"/>
      <polygon points="142,120 182,120 370,392 330,392"/>
    </g>
  </defs>
  <rect width="512" height="512" fill="#000000"/>
  <!-- Atmospheric dawn haze -->
  <ellipse cx="256" cy="270" rx="185" ry="72" fill="url(#v3Haze)"/>
  <!-- Unclipped soft optical halo -->
  <g filter="url(#v3Halo)" opacity="0.62">
    <g clip-path="url(#v3Up)">
      <use href="#monogramNBold" fill="#E6F4FF"/>
    </g>
  </g>
  <!-- Soft water-surface reflection -->
  <g clip-path="url(#v3Dn)">
    <use href="#monogramNBold" fill="url(#v3Water)" filter="url(#v3ReflBlur)"/>
  </g>
  <!-- Volumetric limb-darkened upper N -->
  <g clip-path="url(#v3Up)">
    <use href="#monogramNBold" fill="url(#v3Upper)"/>
  </g>
</svg>
"""


def _svg_wordmark(scheme: str) -> str:
    """Clean horizontal lockup pairing the chosen monogram with ultra-light NEXTAOSP wordmark."""
    if scheme == "v1":
        mark = """
  <defs>
    <linearGradient id="wmU" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#D4DCEB"/><stop offset="100%" stop-color="#FFFFFF"/></linearGradient>
    <linearGradient id="wmR" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#D8E0F5" stop-opacity="0.38"/><stop offset="100%" stop-color="#000000" stop-opacity="0"/></linearGradient>
    <linearGradient id="wmP" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#B8A9F5" stop-opacity="0.3"/><stop offset="50%" stop-color="#F6F3FF"/><stop offset="100%" stop-color="#9FC9FF" stop-opacity="0.3"/></linearGradient>
    <filter id="wmB"><feGaussianBlur stdDeviation="2.8"/></filter>
    <clipPath id="wmUp"><rect x="0" y="0" width="320" height="160"/></clipPath>
    <clipPath id="wmDn"><rect x="0" y="164" width="320" height="156"/></clipPath>
    <g id="wmN"><rect x="92" y="80" width="18" height="160"/><rect x="204" y="80" width="18" height="160"/><polygon points="92,80 112,80 222,240 202,240"/></g>
  </defs>
  <g clip-path="url(#wmDn)"><use href="#wmN" fill="url(#wmR)" filter="url(#wmB)"/></g>
  <g clip-path="url(#wmUp)"><use href="#wmN" fill="url(#wmU)"/></g>
  <rect x="92" y="160" width="130" height="2.8" fill="url(#wmP)" opacity="0.9"/>
"""
    elif scheme == "v2":
        mark = """
  <defs>
    <linearGradient id="wmD" x1="0" y1="0" x2="0.9" y2="1"><stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.96"/><stop offset="100%" stop-color="#4A4F5A" stop-opacity="0.30"/></linearGradient>
    <linearGradient id="wmF" x1="0" y1="0" x2="0.4" y2="1"><stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.28"/><stop offset="100%" stop-color="#FFFFFF" stop-opacity="0"/></linearGradient>
    <filter id="wmFB"><feGaussianBlur stdDeviation="5.5"/></filter>
  </defs>
  <polygon points="96,236 220,236 266,296 122,296" fill="url(#wmF)" filter="url(#wmFB)"/>
  <rect x="218" y="82" width="2" height="154" fill="#FFFFFF" fill-opacity="0.58"/>
  <polygon points="100,82 116,82 220,236 205,236" fill="url(#wmD)"/>
  <rect x="96" y="82" width="8" height="154" fill="#FFFFFF"/>
"""
    else:
        mark = """
  <defs>
    <linearGradient id="wm3U" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#BFC8D8"/><stop offset="100%" stop-color="#FFFFFF"/></linearGradient>
    <linearGradient id="wm3R" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.34"/><stop offset="100%" stop-color="#000000" stop-opacity="0"/></linearGradient>
    <filter id="wm3H" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="11"/></filter>
    <filter id="wm3B"><feGaussianBlur stdDeviation="4"/></filter>
    <clipPath id="wm3Up"><rect x="0" y="0" width="320" height="166"/></clipPath>
    <clipPath id="wm3Dn"><rect x="0" y="166" width="320" height="154"/></clipPath>
    <g id="wm3N"><rect x="90" y="80" width="21" height="160"/><rect x="205" y="80" width="21" height="160"/><polygon points="90,80 114,80 226,240 202,240"/></g>
  </defs>
  <g filter="url(#wm3H)" opacity="0.55"><g clip-path="url(#wm3Up)"><use href="#wm3N" fill="#E6F4FF"/></g></g>
  <g clip-path="url(#wm3Dn)"><use href="#wm3N" fill="url(#wm3R)" filter="url(#wm3B)"/></g>
  <g clip-path="url(#wm3Up)"><use href="#wm3N" fill="url(#wm3U)"/></g>
"""
    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1200 320" width="1200" height="320">
  <rect width="1200" height="320" fill="#000000"/>
  {mark}
  <text x="296" y="182" fill="#ECEFF5" font-family="Fira Sans, Liberation Sans, sans-serif" font-weight="300" font-size="68" letter-spacing="30">NEXTAOSP</text>
</svg>
"""


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    files = {
        "nextaosp_logo_v1_horizon.svg": _svg_v1_icon(),
        "nextaosp_logo_v2_lightdoor.svg": _svg_v2_icon(),
        "nextaosp_logo_v3_eclipse.svg": _svg_v3_icon(),
        "nextaosp_wordmark_v1.svg": _svg_wordmark("v1"),
        "nextaosp_wordmark_v2.svg": _svg_wordmark("v2"),
        "nextaosp_wordmark_v3.svg": _svg_wordmark("v3"),
    }
    for name, content in files.items():
        svg_path = OUT_DIR / name
        svg_path.write_text(content, encoding="utf-8")
        png_path = svg_path.with_suffix(".png")
        subprocess.run(["rsvg-convert", "-o", str(png_path), str(svg_path)], check=True)
        print(f"[logo] {svg_path.name} + {png_path.name}")


if __name__ == "__main__":
    main()
