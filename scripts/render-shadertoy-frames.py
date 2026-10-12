#!/usr/bin/env python3
"""Render a Shadertoy-style mainImage() .frag to PNG frames (ModernGL).

Adapted from keenancrane/ShaderDump (lightweight CLI → image sequence).
"""

from __future__ import annotations

import argparse
import os
import sys
from pathlib import Path

import moderngl
import numpy as np
from PIL import Image

VERTEX = """
#version 330
in vec2 in_vert;
void main() {
    gl_Position = vec4(in_vert, 0.0, 1.0);
}
"""

BLIT_VS = """
#version 330
in vec2 in_vert;
out vec2 uv;
void main() {
    uv = in_vert * 0.5 + 0.5;
    gl_Position = vec4(in_vert, 0.0, 1.0);
}
"""

BLIT_FS = """
#version 330
uniform sampler2D source;
in vec2 uv;
out vec4 fragColor;
void main() {
    fragColor = texture(source, uv);
}
"""

QUAD = np.array(
    [-1, -1, 1, -1, -1, 1, -1, 1, 1, -1, 1, 1],
    dtype="f4",
)


def wrap_shadertoy(user_code: str) -> str:
    return f"""
#version 330

out vec4 fragColor;
uniform vec3 iResolution;
uniform float iTime;
uniform float iTimeDelta;
uniform int iFrame;
uniform vec4 iMouse;
uniform vec4 iDate;

{user_code}

void main() {{
    mainImage(fragColor, gl_FragCoord.xy);
}}
"""


def create_context():
    # Prefer EGL for headless; fall back to default (window system).
    try:
        return moderngl.create_standalone_context(backend="egl")
    except Exception:
        return moderngl.create_standalone_context()


def render_frames(
    shader_path: Path,
    output_pattern: str,
    width: int,
    height: int,
    fps: int,
    start_time: float,
    end_time: float,
    supersample: int,
    mouse: tuple[float, float, float, float],
) -> int:
    user_code = shader_path.read_text(encoding="utf-8")
    if "void mainImage" not in user_code:
        print("ERROR: shader must define void mainImage(out vec4, in vec2)", file=sys.stderr)
        return 2

    ss = max(1, supersample)
    rw, rh = width * ss, height * ss
    ctx = create_context()

    try:
        prog = ctx.program(vertex_shader=VERTEX, fragment_shader=wrap_shadertoy(user_code))
    except Exception as e:
        print(f"ERROR: shader compile failed:\n{e}", file=sys.stderr)
        return 3

    vbo = ctx.buffer(QUAD)
    vao = ctx.simple_vertex_array(prog, vbo, "in_vert")

    blit_prog = ctx.program(vertex_shader=BLIT_VS, fragment_shader=BLIT_FS)
    blit_prog["source"].value = 0
    blit_vao = ctx.simple_vertex_array(blit_prog, vbo, "in_vert")

    high_tex = ctx.texture((rw, rh), 4)
    high_tex.filter = (moderngl.LINEAR, moderngl.LINEAR)
    high_fbo = ctx.framebuffer(color_attachments=[high_tex])

    out_tex = ctx.texture((width, height), 4)
    out_fbo = ctx.framebuffer(color_attachments=[out_tex])

    num_frames = max(1, int(round((end_time - start_time) * fps)))
    out_dir = os.path.dirname(os.path.abspath(output_pattern))
    if out_dir:
        os.makedirs(out_dir, exist_ok=True)

    print(
        f"[shadertoy-render] {shader_path.name} → {num_frames} frames "
        f"{width}x{height} ss={ss} t=[{start_time},{end_time}) @ {fps}fps"
    )

    def set_uniform(name: str, value) -> None:
        if name in prog:
            prog[name].value = value

    for frame in range(num_frames):
        t = start_time + frame / float(fps)
        set_uniform("iResolution", (float(rw), float(rh), 1.0))
        set_uniform("iTime", float(t))
        set_uniform("iTimeDelta", 1.0 / float(fps))
        set_uniform("iFrame", int(frame))
        set_uniform("iMouse", mouse)
        set_uniform("iDate", (2026.0, 10.0, 4.0, float(t)))

        high_fbo.use()
        ctx.viewport = (0, 0, rw, rh)
        ctx.clear(0.0, 0.0, 0.0, 1.0)
        vao.render()

        if ss > 1:
            out_fbo.use()
            ctx.viewport = (0, 0, width, height)
            high_tex.use(location=0)
            blit_vao.render()
            data = out_fbo.read(components=3, alignment=1)
            size = (width, height)
        else:
            data = high_fbo.read(components=3, alignment=1)
            size = (rw, rh)

        img = Image.frombytes("RGB", size, data).transpose(Image.FLIP_TOP_BOTTOM)
        out_path = output_pattern % frame
        img.save(out_path, format="PNG", optimize=True)
        if (frame + 1) % max(1, num_frames // 10) == 0 or frame == num_frames - 1:
            print(f"  frame {frame + 1}/{num_frames} → {out_path}")

    ctx.release()
    print("[shadertoy-render] done")
    return 0


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("-i", "--input", required=True, type=Path)
    p.add_argument("-o", "--output", default="./out%05d.png")
    p.add_argument("--fps", type=int, default=30)
    p.add_argument("-t0", "--start-time", type=float, default=0.0)
    p.add_argument("-t1", "--end-time", type=float, default=3.0)
    p.add_argument("-W", "--width", type=int, default=1116)
    p.add_argument("-H", "--height", type=int, default=2480)
    p.add_argument("--supersample", type=int, default=1)
    p.add_argument(
        "--mouse",
        type=float,
        nargs=4,
        default=(0.0, 0.0, 0.0, 0.0),
        metavar=("X", "Y", "Z", "W"),
        help="iMouse; z<1 uses shader default look (XtGGRt: -0.1,0.1)",
    )
    args = p.parse_args(argv)
    if args.end_time <= args.start_time:
        print("ERROR: end-time must be > start-time", file=sys.stderr)
        return 2
    if "%d" not in args.output and "%0" not in args.output:
        # allow %05d style
        if "%" not in args.output:
            print("ERROR: output pattern must contain %d / %05d", file=sys.stderr)
            return 2
    return render_frames(
        args.input,
        args.output,
        args.width,
        args.height,
        args.fps,
        args.start_time,
        args.end_time,
        args.supersample,
        tuple(args.mouse),
    )


if __name__ == "__main__":
    raise SystemExit(main())
