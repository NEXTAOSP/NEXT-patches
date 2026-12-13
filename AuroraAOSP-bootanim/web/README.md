# AuroraAOSP 开机动画生成器（WebGL）

离线渲染 1116×2480 @30fps 的开机动画帧，再打成 `bootanimation.zip`。

- `shader.glsl` — 极光 + 山脊 + 词标（极光核心衍生自 nimitz《Auroras》，CC BY-NC-SA 3.0）
- `index.html` — 全屏 WebGL 画布，Canvas 2D 烘焙词标渐变，按 `uPhase` 逐帧渲染并 POST 回本地服务
- `render.mjs` — 静态服务 + 拉起 headless Chromium + 收帧写盘
- `pack.py` — 打 `desc.txt` / `bootanimation.zip`，可选生成预览 mp4

## 依赖

Chromium（`/usr/bin/chromium`）、Node 18+、Python 3 + Pillow、ffmpeg（预览用）。无需 GPU：SwiftShader 即可，1116×2480 约 3–4 秒/帧。

## 用法

```bash
cd AuroraAOSP-bootanim/web

# 五张关键帧（调效果）
node render.mjs --mode sheet --w 540 --h 1200 --out /tmp/sheet

# 单帧
node render.mjs --mode still --w 1116 --h 2480 --out /tmp/one \
  --name s.jpg --phase 0.33 --wipe 1.6

# 全量
node render.mjs --w 1116 --h 2480 --n0 84 --n1 180 \
  --out ../phone-z60u-aurora --q 0.93

python pack.py --dir ../phone-z60u-aurora --preview
```

## 时间轴

`part0` 0–83 帧（2.8s）：黑场 → 极光自顶端降下 → 山脊显现 → 极光横扫抹出词标。
`part1` 0–179 帧（6s，无缝循环）：极光漂移 + 词标内部渐变流动。
退出时由 `f 0 0 part1 30` 原生 1s 淡出。

## 时间/随机

所有动画项都是 `sin(2π·uPhase)`，part1 首尾严格同相；`part0` 最后一帧的 phase 也是 0，与 part1 首帧完全一致。没有 `Date.now()`/`Math.random()`，重复渲染结果一致。
