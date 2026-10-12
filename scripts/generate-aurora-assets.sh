#!/usr/bin/env bash
# AuroraAOSP aurora assets from Shadertoy XtGGRt (nimitz Auroras).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PY_SCRIPT="$ROOT/scripts/generate-aurora-assets.py"
VENV="$ROOT/.venv-plasma-assets"
VENV_PY="$VENV/bin/python"

setup_venv() {
  if [[ ! -x "$VENV_PY" ]]; then
    python3 -m venv "$VENV"
  fi
  # Prefer repo proxy-env when present
  if [[ -f "$ROOT/scripts/proxy-env.sh" ]]; then
    # shellcheck disable=SC1091
    source "$ROOT/scripts/proxy-env.sh" || true
  fi
  "$VENV/bin/pip" install -U pip
  "$VENV/bin/pip" install 'moderngl>=5.8' glcontext numpy pillow
  "$VENV_PY" -c "import moderngl; print('[setup] moderngl', moderngl.__version__)"
}

MODE="${1:-}"
case "$MODE" in
  setup)
    setup_venv
    exit 0
    ;;
  preview|"")
    shift || true
    [[ -x "$VENV_PY" ]] || setup_venv
    exec "$VENV_PY" "$PY_SCRIPT" --preview "$@"
    ;;
  full)
    shift
    [[ -x "$VENV_PY" ]] || setup_venv
    exec "$VENV_PY" "$PY_SCRIPT" \
      --width 1116 --height 2480 --frames 90 --fps 30 \
      --supersample 1 --preview-gif --install "$@"
    ;;
  default)
    shift
    [[ -x "$VENV_PY" ]] || setup_venv
    exec "$VENV_PY" "$PY_SCRIPT" \
      --width 1116 --height 2480 --frames 90 --fps 30 \
      --supersample 1 --install --as-default "$@"
    ;;
  gpe)
    # Graphical-Python-Effects "linear 2 with fade.py" (YouTube: Aurora) — MIT
    shift || true
    [[ -x "$VENV_PY" ]] || setup_venv
    OUT="$ROOT/vendor/auroraos/bootanimation/generated"
    mkdir -p "$OUT/gpe"
    "$VENV_PY" "$ROOT/scripts/render-gpe-aurora-frames.py" \
      -o "$OUT/gpe/%05d.png" \
      -W "${GPE_W:-540}" -H "${GPE_H:-1200}" \
      --frames "${GPE_FRAMES:-48}" --fps "${GPE_FPS:-24}" \
      --fade-alpha "${GPE_FADE:-10}" --line-width "${GPE_LINE:-4}" \
      --warmup "${GPE_WARMUP:-120}" --vertical "$@"
    "$VENV_PY" - <<PY
from PIL import Image
from pathlib import Path
root = Path("$OUT")
gpe = sorted((root / "gpe").glob("*.png"))
Image.open(gpe[len(gpe)//3]).save(root / "gpe_preview_frame.png")
w0, h0 = Image.open(gpe[0]).size
pw, ph = 360, int(360 * h0 / w0)
frames = []
for p in gpe:
    im = Image.open(p).resize((pw, ph), Image.Resampling.LANCZOS)
    frames.append(im.convert("P", palette=Image.Palette.ADAPTIVE, colors=240))
frames[0].save(root / "gpe_preview.gif", save_all=True, append_images=frames[1:], duration=1000 // 24, loop=0, optimize=True)
print("[gpe] preview →", root / "gpe_preview_frame.png", root / "gpe_preview.gif")
PY
    exit 0
    ;;
  -h|--help|help)
    cat <<'EOF'
Usage: bash scripts/generate-aurora-assets.sh [setup|preview|full|default|gpe] [args...]

  setup     Create .venv-plasma-assets + install moderngl/glcontext/numpy/pillow
  preview   540x1200 XtGGRt preview + GIF + preview_frame.png (default)
  full      cerro 1116x2480 → prebuilts/bootanimation_plasma.zip
  default   Same as full + overwrite prebuilts/bootanimation.zip
  gpe       Try Graphical-Python-Effects Aurora (linear 2 with fade) → gpe_preview.*

XtGGRt: vendor/auroraos/bootanimation/shaders/XtGGRt_auroras.frag
        https://www.shadertoy.com/view/XtGGRt  (nimitz, CC BY-NC-SA 3.0)
GPE:    https://github.com/PycraftDeveloper/Graphical-Python-Effects (MIT)
        src/linear 2 with fade.py

Judge quality from *_preview_frame.png (GIF is softer).
EOF
    exit 0
    ;;
  *)
    [[ -x "$VENV_PY" ]] || setup_venv
    exec "$VENV_PY" "$PY_SCRIPT" "$@"
    ;;
esac
