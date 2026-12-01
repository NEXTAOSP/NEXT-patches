#!/usr/bin/env bash
# Clone 基座到 apps/<name>/upstream 并重放本地补丁。幂等：upstream 已存在且补丁已打则跳过。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APPS_DIR="$ROOT/aurora-apps/apps"

# shellcheck source=scripts/proxy-env.sh
[[ -f "$ROOT/scripts/proxy-env.sh" ]] && source "$ROOT/scripts/proxy-env.sh"

declare -A REPOS=(
  [clock]="https://github.com/FossifyOrg/Clock.git"
  [calculator]="https://github.com/sosauce/Vanilla.git"
  [calendar]="https://github.com/Etar-Group/Etar-Calendar.git"
  [weather]="https://github.com/breezy-weather/breezy-weather.git"
  [gallery]="https://github.com/FossifyOrg/Gallery.git"
  [files]="https://github.com/zhanghai/MaterialFiles.git"
  [music]="https://github.com/PixelPlayerHQ/PixelPlayerOSS.git"
)

name="${1:-}"
[[ -z "$name" ]] && { echo "用法: $0 <clock|calculator|calendar|weather|gallery|files|music>"; exit 1; }

upstream="$APPS_DIR/$name/upstream"
patches="$APPS_DIR/$name/patches"

if [[ -z "${REPOS[$name]:-}" ]]; then
  echo "[setup] $name 没有 clone 地址（dialer/contacts/messaging 走 source/ 树，见 BASE.md）" >&2
  exit 1
fi

if [[ ! -d "$upstream/.git" ]]; then
  echo "[setup] clone $name -> $upstream"
  mkdir -p "$APPS_DIR/$name"
  git clone --depth=1 "${REPOS[$name]}" "$upstream"
fi
# submodule 无论 clone 与否都要确保拉齐（如 Gramophone 的 media3 复合构建）
if [[ -f "$upstream/.gitmodules" ]]; then
  echo "[setup] 初始化 submodules: $name"
  (cd "$upstream" && git submodule update --init --recursive --depth=1)
fi
# Windows 仓库 gradlew 可能无执行位
chmod +x "$upstream/gradlew" 2>/dev/null || true

if [[ -d "$patches" ]]; then
  cd "$upstream"
  for p in "$patches"/*.patch; do
    [[ -e "$p" ]] || continue
    if git apply --check "$p" 2>/dev/null; then
      git apply "$p"
      echo "[setup] 已应用 $(basename "$p")"
    elif git apply --reverse --check "$p" 2>/dev/null; then
      echo "[setup] $(basename "$p") 已应用过，跳过"
    else
      echo "[setup] 错误: $p 无法应用（上游漂移？）" >&2
      exit 1
    fi
  done
fi

# 统一图标：二进制资产不走 diff 补丁，直接从 icons/out/<name>/ 拷贝
ICON_DIR="$ROOT/aurora-apps/icons/out/$name"
APP_RES="$upstream/app/src/main/res"
if [[ -d "$ICON_DIR" && -d "$APP_RES" ]]; then
  python3 - "$ICON_DIR" "$APP_RES" <<'PYEOF'
import sys
from pathlib import Path
from PIL import Image
icon_dir, res = Path(sys.argv[1]), Path(sys.argv[2])

legacy = {"mdpi":48, "hdpi":72, "xhdpi":96, "xxhdpi":144, "xxxhdpi":192}          # 48dp 基准
adaptive = {"mdpi":108, "hdpi":162, "xhdpi":216, "xxhdpi":324, "xxxhdpi":432}     # 108dp 基准

# 名称映射：按应用 res 里实际存在的 ic_launcher*.webp 逐个覆盖（不同应用图标文件名不同）
NAME_MAP = {
    "ic_launcher.webp":            ("round.png",      legacy),
    "ic_launcher_round.webp":      ("round.png",      legacy),
    "ic_launcher_xmas.webp":       ("round.png",      legacy),   # debug 别名/季节变体
    "ic_launcher_foreground.webp": ("foreground.png", adaptive),
    "ic_launcher_background.webp": ("background.png", adaptive),
    # png 体系（OpenCalc 等）
    "ic_launcher.png":             ("round.png",      legacy),
    "ic_launcher_round.png":       ("round.png",      legacy),
    "ic_launcher_foreground.png":  ("foreground.png", adaptive),
    "ic_launcher_background.png":  ("background.png", adaptive),
}

count = 0
for dpi, d in ((k, res / f"mipmap-{k}") for k in legacy):
    d.mkdir(exist_ok=True)
    for fname, (src_name, sizes) in NAME_MAP.items():
        target = d / fname
        if not target.exists():
            continue  # 该应用不用这种文件就不生成
        src = icon_dir / src_name
        if not src.exists():
            continue
        img = Image.open(src).convert("RGBA")
        img.resize((sizes[dpi], sizes[dpi]), Image.LANCZOS).save(target, "WEBP", quality=90)
        count += 1
print(f"[setup] 图标已部署 icons/out -> res（{count} 个文件）")
PYEOF
fi

echo "[setup] 完成: $name （upstream 在 $upstream）"
